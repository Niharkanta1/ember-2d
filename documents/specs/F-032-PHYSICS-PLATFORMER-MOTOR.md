# F-032 — Platformer motors: kinematic and Box2D

- Status: Ready (approved by the developer 2026-11-29)
- Phase: 6 (pulled in by the physics platformer demo, F-036)
- Module / package: `kit-platformer` (`dev.ember2d.kit.platformer`: the seam); new module `kit-platformer-box2d` (`dev.ember2d.kit.platformer.box2d`) (ADR-024)
- Depends on: F-015 (platformer kit), F-006B and F-033 (Box2D and its body API)
- Tasks: S-06, I-800, I-820

## Goal
The same platformer hero, with the same feel settings, can run either on Ember2D's precise kinematic collision (today) or
inside the Box2D world. In the Box2D world the hero:
- pushes crates with real mass;
- stands on rotated and moving bodies and rides them;
- runs up slopes;
- is knocked around by physics, without losing the kit's coyote time, jump buffer, variable jumps, wall jumps, dash
  and ladders.

## Scope
**The seam (I-800, `kit-platformer`):**
- **`PlatformerMotor`** (interface): everything `PlatformerSystem` asks of collision today:
  - `moveAndSlide(entity, dx, dy, out MoveResult)`;
  - `touching(entity, Direction)`;
  - `groundEntity(entity)` and `groundVelocity(entity, out Vector2)` (for platform momentum);
  - `dropThrough(entity, ticks)`;
  - `overlapping(entity, out IntArray)` (ladders).
- **`CollisionMotor`:** today's behaviour through `Collision`, unchanged. `new PlatformerSystem(world, collision, input,
  events)` keeps working and uses it.
- **`PlatformerSystem(world, motor, input, events)`:** the new constructor. The system's family requires the motor's
  marker component: `Actor` for `CollisionMotor`, `RigidBody` for `Box2dMotor`.

**The Box2D motor (I-820, `kit-platformer-box2d`):**
- `Box2dMotor(physics)` drives a hero whose entity has `PlatformerBody` plus a `RigidBody` (`DYNAMIC`,
  `fixedRotation`). The motor sets on the body:
  - zero friction on the sides;
  - a slightly rounded bottom (a capsule-like box with chamfered corners), so the hero slides off ledges' corners
    instead of catching on them;
  - gravity scale 0: the kit applies its own gravity, so the feel numbers mean the same in both motors.
- **Moving:** `moveAndSlide` sets the body's velocity to `(dx, dy) / delta` plus the ground's velocity at the contact
  point (riding platforms and seesaws). The physics step then resolves contacts. The result reports the previous
  step's contacts (one tick behind, which the spike checks is not felt).
- **Grounded:** a contact whose normal points up within `maxGroundAngle` (default 50°), on a non-sensor fixture.
  Ground snapping keeps the hero on slopes and down small steps (`snapDistance`, default 4 px) when not jumping.
- **Walls:** contacts whose normal is within 20° of horizontal.
- **One-way platforms:** one-way fixtures (F-033) ignore the hero from below and while dropping through.
- **Pushing:** the hero's mass is `PlatformerBody.mass` (default 1, crates about 0.5 to 3). Heavy crates slow the
  hero by the mass ratio (a crate twice as heavy moves at half speed); bodies heavier than `maxPushMass` block the
  hero, so a 10-tonne block doesn't move.
- **Knockback and explosions:** impulses applied to the hero's body (F-033) add to the kit's velocity for
  `knockbackTicks`.
- **Ladders and ropes:** while climbing, the body stays dynamic (gravity is already off) and moves at the climb
  velocity, so floors still stop it.
  Grabbing a rope (`Grabbable`, F-033) attaches a revolute joint to the rope segment. Jumping or dropping lets go,
  keeping the swing's velocity.

**Kit registration:** `PlatformerBox2dKit.register(registry)` registers nothing new (the components live in
`kit-platformer` and `ember-box2d`); it exists so the generator template has one line to add.

## Non-goals
- A fully simulated (force-driven) character: the kit stays velocity-driven for its feel.
- Network replication or cross-platform deterministic replays.
- Top-down Box2D movement (kit-topdown keeps kinematic collision).

## User-facing behaviour
- Existing platformer games: no change; the regression test replays the platformer demo's inputs.
- **Physics games:**
  - the hero pushes a crate (slower when heavy);
  - stands on a seesaw, which tips;
  - jumps off a falling plank;
  - rides a swinging platform without sliding off;
  - walks up a 30° slope at the same speed as on flat ground;
  - gets thrown by an explosion;
  - grabs a rope and swings.

## API sketch
```java
package dev.ember2d.kit.platformer;

@PublicApi public interface PlatformerMotor {
    Class<?> marker();                                          // Actor.class or RigidBody.class
    MoveResult moveAndSlide(int entity, float dx, float dy, float delta);   // valid until the next call
    default void attach(World world) { }                        // called by PlatformerSystem
    boolean touching(int entity, Direction side);
    int groundEntity(int entity);                               // World.NONE in the air
    Vector2 groundVelocity(int entity, Vector2 out);
    void dropThrough(int entity, int ticks);
    void overlapping(int entity, IntArray out);
    default void beginClimb(int entity) { }
    default void endClimb(int entity) { }
}
@PublicApi public final class CollisionMotor implements PlatformerMotor { public CollisionMotor(Collision collision); }

public final class PlatformerSystem extends EntitySystem {
    public PlatformerSystem(World world, Collision collision, Input input, EventBus events);   // unchanged
    public PlatformerSystem(World world, PlatformerMotor motor, Input input, EventBus events);
}
// PlatformerBody gains (used by Box2dMotor; ignored by CollisionMotor):
public float mass = 1f;            // pushing weight
public float maxPushMass = 6f;     // the heaviest body the hero can push
public float maxGroundAngle = 50f;
public float snapDistance = 0.25f; // world units
```
```java
package dev.ember2d.kit.platformer.box2d;

@PublicApi public final class Box2dMotor implements PlatformerMotor {
    public Box2dMotor(Box2dSystem physics);
}
@PublicApi public final class PlatformerBox2dKit { public static void register(ComponentRegistry registry); }
```

## Data model
- **No new components.** `PlatformerBody` gains four fields (above).
- **Prefabs:** a physics hero is today's hero prefab with `RigidBody` in place of `Actor` and `Collider`:
  ```json
  "RigidBody": { "type": "DYNAMIC", "shape": "BOX", "width": 0.6, "height": 0.9, "fixedRotation": true, "category": 2 }
  ```

## Dependencies
- `kit-platformer-box2d` depends on `kit-platformer` and `ember-box2d`.
- No new third-party library.

## Lifecycle/resource ownership
- The motor holds no GL or native resources.
- The Box2D body belongs to `Box2dSystem` (created when the entity has `RigidBody`, destroyed with the entity).
- The motor keeps per-entity contact caches, cleared when the entity goes.

## Error handling
- A `PlatformerBody` entity without the motor's marker component is not in the family, so it does nothing. In dev mode,
  one warning per entity, naming both components.
- `Box2dMotor` on a non-dynamic or rotating body: one warning, and the motor sets `fixedRotation`.

## Performance considerations
- The hero's motor work is a handful of contact reads per tick.
- The cost is Box2D's own step. S-06 measures 200 dynamic bodies plus the hero on desktop and the API 23 emulator.

## Worked example
```java
Box2dSystem physics = new Box2dSystem(world, events, time, 0f, -20f);   // crates fall; the motor sets the hero's
                                                                         // gravity scale to 0 (the kit applies its own)
physics.addTileGrid(map.collision());
world.addSystem(new PlatformerSystem(world, new Box2dMotor(physics), input, events));   // before the step
world.addSystem(physics);
int hero = prefabs.spawn(world, "hero_physics", 2f, 3f);
```
A level can mix motors: the hero on `Box2dMotor`, patrolling enemies on `CollisionMotor` (two `PlatformerSystem`s).

## Acceptance criteria
1. The platformer demo plays identically through `CollisionMotor`: a replayed input log ends at the same positions,
   tick for tick.
2. With `Box2dMotor`:
   - jump height, run speed, coyote time, jump buffer, wall jump and dash match the kinematic motor within 2 % on flat
     ground (measured by a test level);
   - slopes up to `maxGroundAngle` keep the run speed;
   - the hero rides moving and rotating platforms;
   - a crate twice the hero's mass is pushed at about half speed;
   - a seesaw tips under the hero;
   - one-way platforms work from below and drop-through works;
   - ladders and ropes work.
3. No catching on tile seams or crate corners (S-06's corner test).
4. Runs on the API 23 emulator, debug and release.

## Tests
- **Unit:** the motor seam through `CollisionMotor` (existing tests run through it); `Box2dMotor` ground and wall
  classification from contact normals; ground snapping; push force capping.
- **Headless Box2D** (natives on desktop, as `Box2dSystemTest` does):
  - a jump-height table;
  - slope runs;
  - riding a kinematic platform;
  - pushing crates of two masses;
  - a seesaw;
  - one-way platforms;
  - a corner-catch grid of 1-tile steps.
- **Manual:** the demo levels with keyboard and pad.

## Change notes (I-800 to I-820, 2026-11-29)
Implemented with these differences, from spike S-06 (`spikes/S-06-physics-platformer.md`):
1. **`maxPushForce` became `maxPushMass`:** pushing slows by the mass ratio up to that mass, and heavier bodies block.
   A force cap made light crates feel sticky.
2. **Climbing keeps the body dynamic,** not kinematic: kinematic bodies pass through static floors, so the hero could
   not climb down onto the ground.
3. **`moveAndSlide` returns the `MoveResult`** (valid until the next call) instead of filling one, as `Collision` does.
   Motors get the world through a default `attach(World)`.
4. **Knockback:** set the `PlatformerBody`'s `vx`/`vy`. Impulses on the hero's body are replaced by the kit's velocity
   on the next step, so there is no `knockbackTicks`.
5. **Rope grabbing** comes with the joints in I-830 (`Grabbable`, F-033).
6. **Also in I-810, in `ember-box2d`:**
   - `RigidBody.chamfer` (cut box corners);
   - `ContactList.otherMass`, `otherDynamic` and `otherOneWay`;
   - `Box2dSystem.steps()`.

   The velocity, impulse and force methods already existed on `RigidBody` (F-006B); `setGravityScale`,
   `setKinematic` and `mass` were added there too, not on `Box2dSystem`.

## Risks/open questions
1. **Feel parity with the kinematic motor:** S-06 answers it.
2. **The one-tick-behind contact report:** S-06 checks it is not felt; if it is, the motor predicts with a shape cast.
3. **Ropes and ladders while physics runs:** the hero switching between kinematic and dynamic mid-contact needs care;
   covered by tests.
