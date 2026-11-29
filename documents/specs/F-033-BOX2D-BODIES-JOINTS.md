# F-033 — Box2D body API, joints, one-way fixtures, water and breakables

- Status: Draft, expanded to template depth (2026-11-29); waiting for the developer's approval
- Phase: 6 (pulled in by the physics platformer demo, F-036)
- Module / package: `ember-box2d` (`dev.ember2d.box2d`)
- Depends on: F-006B (Box2D module), F-003 (ECS), F-019 (events)
- Tasks: I-810, I-830

## Goal
The physics props a platformer needs, described as components and data: seesaws, rope bridges, swinging lamps, pistons,
water that floats crates, and boards that break. Plus a body API that game code and the Box2D motor (F-032) can use
without touching Box2D types (ADR-013).

## Scope
**Body API (I-810)** on `Box2dSystem`:
- **Velocity:** `velocity(entity, out)`, `setVelocity(entity, vx, vy)`.
- **Forces:** `applyImpulse(entity, ix, iy)`, `applyForce(entity, fx, fy)`.
- **Contacts:** `contacts(entity, ContactList out)`, the current contacts of an entity's body. Each has the other
  entity, the normal (pointing away from the other body), the contact point, the other body's velocity at that point,
  and whether either fixture is a sensor.
- **Queries:** `queryBox(x0, y0, x1, y1, category mask, IntArray out)` and `raycast(x0, y0, x1, y1, mask, RayHit out)`.
- **Per-body settings:** `setGravityScale(entity, g)` and `setKinematic(entity, boolean)` (climbing, cutscenes).

**One-way fixtures:**
- `RigidBody.oneWay`: solid only from above. A body below, or one moving up through it, passes (`preSolve` disables the
  contact).
- `Box2dSystem.dropThrough(entity, ticks)` lets one body fall through.
- One-way tiles from Tiled (`oneWay` tiles) become one-way fixtures (today they are skipped).

**Joints (I-830)** as components on the entity that owns them:

| Component | Use | Main fields |
|---|---|---|
| `RevoluteJoint` | seesaws, wheels, swinging lamps, doors | `other` (entity ref, or none = the world), `anchor`, `limits`, `motorSpeed`, `maxMotorTorque` |
| `DistanceJoint` | springs, hanging weights | `other`, `anchorA`, `anchorB`, `length`, `frequency`, `damping` |
| `RopeJoint` | a maximum distance (soft tethers) | `other`, `anchorA`, `anchorB`, `maxLength` |
| `PrismaticJoint` | pistons, elevators, sliding doors | `other`, `axis`, `limits`, `motorSpeed`, `maxMotorForce` |
| `WeldJoint` | glue two bodies, breakable | `other`, `anchor`, `breakForce` |
| `WheelJoint` | carts | `other`, `anchor`, `axis`, `frequency`, `motorSpeed` |

- **Chains:** `Box2dChains.rope(world, prefabs, from, to, segments, segmentPrefab)` builds a rope or chain (bridge,
  swing) from segment prefabs linked by revolute joints. Hanging lamps and rope bridges are one call.
- **`Grabbable`** marks rope segments the platformer hero can grab (F-032).
- **Breaking:** joints with a `breakForce` break when the reaction force exceeds it and publish `JointBroken`.

**Water (`Buoyancy`):**
- A sensor body with `Buoyancy { density, linearDrag, angularDrag, flowX, flowY }`.
- Bodies inside it float by their submerged area (polygon clipping of each fixture against the water box), are slowed
  by drag, and drift with the flow.
- Publishes `EnteredWater` and `LeftWater` (for splashes and the hero's swim state).

**Breakables:** `Breakable { threshold, shardPrefab, shards }`. A contact impulse above the threshold destroys the body,
spawns shards with its velocity, and publishes `BodyBroken`.

**Debug draw:** joints, one-way arrows and water boxes in `Box2dDebugSystem`.

## Non-goals
- Box2D soft bodies, particles (LiquidFun) or fluid simulation (water is buoyancy only).
- Joint editing tools (joints come from prefabs, Tiled properties or code).
- Gear and pulley joints (candidates later).

## User-facing behaviour
- A seesaw prefab is a plank with a `RevoluteJoint` to the world: it tips under a crate.
- A rope bridge is `Box2dChains.rope` between two posts: it sags, swings, and holds the hero.
- A lamp on a chain swings when hit, and its `Light` (F-031) swings with it, casting moving shadows.
- Crates float in water and bob. The hero swims (F-032 reads `EnteredWater`).
- A board breaks when a heavy crate lands on it.

## API sketch
```java
package dev.ember2d.box2d;

public final class Box2dSystem {   // additions
    public Vector2 velocity(int entity, Vector2 out);
    public void setVelocity(int entity, float vx, float vy);
    public void applyImpulse(int entity, float ix, float iy);
    public void applyForce(int entity, float fx, float fy);
    public void setGravityScale(int entity, float scale);
    public void setKinematic(int entity, boolean kinematic);
    public int contacts(int entity, ContactList out);
    public void queryBox(float x0, float y0, float x1, float y1, int mask, IntArray out);
    public boolean raycast(float x0, float y0, float x1, float y1, int mask, RayHit out);
    public void dropThrough(int entity, int ticks);
}
@PublicApi public final class ContactList {   // reusable, no allocation per frame
    public int size();
    public int other(int i);
    public float normalX(int i), normalY(int i), pointX(int i), pointY(int i);
    public float otherVelocityX(int i), otherVelocityY(int i);
    public boolean sensor(int i);
}
// RigidBody gains: public boolean oneWay;
@PublicApi public final class RevoluteJoint { public EntityRef other; public final Vector2 anchor = new Vector2();
    public boolean limit; public float lower, upper; public boolean motor; public float motorSpeed, maxMotorTorque;
    public float breakForce; }   // likewise DistanceJoint, RopeJoint, PrismaticJoint, WeldJoint, WheelJoint
@PublicApi public final class Buoyancy { public float density = 1f, linearDrag = 2f, angularDrag = 1f, flowX, flowY; }
@PublicApi public final class Breakable { public float threshold = 8f; public String shardPrefab; public int shards = 4; }
@PublicApi public final class Grabbable { }
@PublicApi public final class Box2dChains {
    public static int[] rope(World world, PrefabLibrary prefabs, int from, int to, int segments, String segmentPrefab);
}
public record JointBroken(int entity) { }
public record BodyBroken(int entity, float x, float y) { }
public record EnteredWater(int entity, int water) { }
public record LeftWater(int entity, int water) { }
```

## Data model
- **Joints are components on the entity that owns them,** with `other` an entity reference. Prefabs and Tiled object
  properties set them (`RevoluteJoint.anchor`).
- **Joint creation:** when both bodies exist, deferred a step if needed. A joint is destroyed with either body, or by
  removing the component.
- **Chains:** each segment owns the joint to the previous one.

## Dependencies
`ember-core` (ECS, events, data for `EntityRef`), libGDX Box2D (already in the register). Nothing new.

## Lifecycle/resource ownership
- **Joints** are owned by `Box2dSystem`: created and destroyed with their components and bodies, and destroyed before
  their bodies.
- **Buoyancy** keeps per-water overlap sets, cleared when bodies leave or are destroyed.
- **Breaking** happens after the step (Box2D forbids destroying bodies inside callbacks): queued, then applied.

## Error handling
- A joint whose `other` does not exist (yet): retried for 10 steps, then one warning naming both entities, and the
  component is ignored.
- A joint between a body and itself: `IllegalArgumentException` in dev mode, a warning in release.
- `Breakable` without a shard prefab: the body is just destroyed.

## Performance considerations
- **Buoyancy** costs one polygon clip per fixture in water per step. 50 bodies in water is the bench target in S-06.
- **Contact lists** reuse arrays.
- **Chains:** a rope of 20 segments is 20 bodies; the S-06 budget is 200 bodies on the emulator.

## Worked example
```java
// a seesaw: a plank on a pivot
int plank = prefabs.spawn(world, "props/plank", 10f, 2f);
RevoluteJoint pivot = world.add(plank, new RevoluteJoint());   // other = none: the world
pivot.anchor.set(10f, 2f);
pivot.limit = true;
pivot.lower = -25f;
pivot.upper = 25f;

// a rope bridge between two posts, and a lamp on a chain
int[] bridge = Box2dChains.rope(world, prefabs, postA, postB, 12, "props/bridge_plank");
int[] chain = Box2dChains.rope(world, prefabs, ceiling, lamp, 6, "props/chain_link");
world.add(lamp, new Light()).radius = 5f;   // F-031: the light swings with it
```

## Acceptance criteria
1. Every joint type works from a prefab and from code, with limits and motors, and breaks at its `breakForce`.
2. One-way fixtures and one-way tiles work for any dynamic body; `dropThrough` works.
3. Floating: a crate of density 0.5 floats half-submerged; drag slows it; flow pushes it; the water events fire.
4. Breakables shatter at their threshold and spawn shards with the body's velocity.
5. Contact lists and queries report what Box2D sees, with no allocation per frame.
6. Debug draw shows joints, one-way fixtures and water.
7. Runs on the API 23 emulator, debug and release (R8 keeps the joint components through the registry).

## Tests
- **Headless Box2D:**
  - each joint's behaviour (pendulum period within 5 %, a prismatic limit, a motor speed, a weld break);
  - a one-way pass from below and a drop-through;
  - a floating equilibrium depth;
  - a break threshold;
  - a rope's segment count and ends;
  - contact normals and velocities;
  - queries.
- **ArchUnit:** Box2D types do not appear in the public API (as today).

## Risks/open questions
1. **Stability of long chains** (jitter): fewer, heavier segments and more solver iterations for chains; S-06 tunes it.
2. **Buoyancy on rotated polygons:** the clipping is exact for boxes and approximate for circles (polygonised).
