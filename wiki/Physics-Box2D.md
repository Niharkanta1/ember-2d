# Physics with Box2D

Module `ember-box2d`, package `dev.ember2d.box2d` (`RigidBody`, `BodyType`, `BodyShape`, `Box2dSystem`, `Box2dDebugSystem`, `ContactBegan`, `ContactEnded`, `Box2dKit`). Spec F-006B, ADR-005. It is optional rigid-body physics with the classic libGDX Box2D extension, inside the ECS and the fixed step.

![The platformer demo's Crates scene](images/platformer-crates.png)

## 1. Box2D or Collision?
| Use | For |
| --- | --- |
| [Collision](Collision) (kinematic) | characters, enemies, bullets, triggers: precise control, no simulation |
| Box2D | things that should behave physically: stacks, piles, rolling, bouncing, tumbling props |

The two are separate. A Box2D body doesn't block a kinematic actor. To connect them, give the actor a Box2D **sensor**.

For a platformer hero that lives in the Box2D world (pushing crates, riding seesaws, swinging on ropes), use the Box2D
motor from `kit-platformer-box2d` ([kit-platformer](Kit-Platformer), [the demo](Guide-Physics-Platformer)).

## 2. Setup
| File | Add |
| --- | --- |
| `core/build.gradle` | `api project(':ember-box2d')` |
| `desktop/build.gradle` | `runtimeOnly variantOf(libs.gdx.box2d.platform) { classifier('natives-desktop') }` |
| `android/build.gradle` (natives loop) | `gdxNatives variantOf(libs.gdx.box2d.platform) { classifier("natives-${abi}") }` |
| `android/proguard-rules.pro` | `-keep class com.badlogic.gdx.physics.box2d.** { *; }` |
| `ComponentSetup` | `Box2dKit.register(registry);` |

```java
// enter()
Box2dSystem physics = new Box2dSystem(world, context.events(), context.time(), 0f, -20f);
physics.addTileGrid(map.collision());    // solid tiles become static boxes (one-way tiles are skipped)
world.addSystem(physics);                 // FIXED
world.addSystem(new Box2dDebugSystem(world, physics, context.debug()));   // F3
// exit()
physics.dispose();
```
**Units:** one Box2D metre is one world unit (one tile at 16 pixels per unit). No conversion.

## 3. Bodies
```json
"RigidBody": { "type": "DYNAMIC", "shape": "BOX", "width": 1.25, "height": 1.25, "friction": 0.6 }
```
**Fields** (read when the body is made, on the next fixed step):

| Field | Default | Meaning |
| --- | --- | --- |
| `type` | `DYNAMIC` | `STATIC`, `KINEMATIC`, `DYNAMIC` |
| `shape` | `BOX` | `BOX` or `CIRCLE` |
| `width`, `height` | 1, 1 | box size |
| `radius` | 0.5 | circle radius |
| `offset` | (0, 0) | shape centre relative to the position |
| `density`, `friction`, `restitution` | 1, 0.4, 0 | material |
| `sensor` | false | overlaps only |
| `fixedRotation`, `bullet` | false | never rotate; continuous collision |
| `gravityScale`, `linearDamping`, `angularDamping` | 1, 0, 0 | |
| `category`, `mask`, `group` | 1, 0xFFFF, 0 | filtering |
| `velocityX`, `velocityY`, `angularVelocity` | 0 | the start velocity |

**Methods:**
- `applyImpulse(x, y)`, `applyForce(x, y)`, `applyTorque(t)`;
- `setVelocity(x, y)`, `velocity(out)`, `angularVelocity()`, `setAngularVelocity(deg)`;
- `teleport(x, y, degrees)`;
- `isAwake()`, `hasBody()`.

**Syncing:** dynamic and kinematic bodies are written back into `Transform` (position, rotation in degrees) after every step, with interpolation.

**Rotating sprites:** put the sprite's `origin` at the image centre.

**Removing:** destroying the entity or removing `RigidBody` destroys the body. `dispose()` destroys them all.

## 4. Events
| Event | When |
| --- | --- |
| `ContactBegan(a, b)` / `ContactEnded(a, b)` | two solid bodies start or stop touching (`involves(e)`, `other(e)`) |
| `TriggerEntered(trigger, actor)` / `TriggerExited` | a sensor body overlaps another body; the same events as kinematic triggers |

- **Delivery:** events are queued during the step and delivered after it.
- **Removed entities:** events naming an entity that is already gone are dropped.
- **Tiles:** tile bodies send no events.

## 5. The Crates scene
Platformer demo, main menu → **Crates**:
- stacks of 7, 5 and 5 crates on a Tiled floor;
- tap or click to drop more (up to 80);
- **Reset** (R or Y) and **Back**.

It was checked on desktop and in the minified release APK on the Android emulator.

## 6. Lighting
Bodies cast shadows in [lighting](Lighting-and-Atmosphere) with one system:
```java
world.addSystem(new OccludersFromRigidBodies(world, ~0, 1));   // Box2D categories that cast, occluder layers
Occluders.fromTileGrid(lighting.occluders(), map.collision(), 1);   // the static tile floor, as for physics.addTileGrid
```
- **Shapes:** each body gets a matching `LightOccluder` (box or circle, centred like the fixture) that turns with it.
- **Static bodies** are indexed once.
- **Sensors** cast nothing.
- **The Crates scene** is lit this way, with a Lights item in its menu.

## 7. The body API (F-033)
No Box2D types are needed:
```java
ContactList contacts = new ContactList();          // reuse it
int n = physics.contacts(entity, contacts);        // after the last step
for (int i = 0; i < n; i++) {
    int other = contacts.other(i);                 // World.NONE for tiles
    float ny = contacts.normalY(i);                // points towards the queried body: standing gives (0, 1)
    float vx = contacts.otherVelocityX(i);         // the other body's velocity at the contact point
    boolean pushable = contacts.otherDynamic(i);   // also otherMass(i), otherOneWay(i)
}
IntArray found = new IntArray();
physics.queryBox(x0, y0, x1, y1, ~0, found);       // entities whose fixtures overlap the box (by category mask)
RayHit hit = new RayHit();
if (physics.raycast(x, y, x, y - 3f, ~0, hit)) { /* hit.entity, hit.x, hit.y, hit.normalX, hit.distance; hit.tile */ }
```
- **`RigidBody` methods:** `setVelocity`, `applyImpulse`, `applyForce`, `setGravityScale`, `setKinematic` (and back),
  `mass()`.
- **`RigidBody.chamfer`** cuts a box's corners, so it slides over seams instead of catching.
- **`physics.steps()`** counts steps (contacts change only when it does); `jointCount()` counts joints.

## 8. One-way platforms
- **`RigidBody.oneWay = true`:** the body is solid only from above, and it turns with the body.
- **Passing through:** a body below it, or moving up through it, passes. A contact that starts as passing stays off
  until the bodies separate.
- **Tiles:** one-way tiles from Tiled become one-way fixtures.
- **Dropping through:** `physics.dropThrough(entity, ticks)` lets one body through.

## 9. Joints
Joints are components on the entity that owns them (it needs a `RigidBody`).
- **`other`** is another entity, or null to pin the owner to the world.
- **Anchors** are in the owner's local coordinates.
- **When:** the joint is made once both bodies exist, and goes with either of them or with the component.
```json
"RevoluteJoint": { "limit": true, "lower": -18, "upper": 18 }
```
| Component | Use | Main fields |
|---|---|---|
| `RevoluteJoint` | hinges, seesaws, wheels, chain links | `limit`, `lower`, `upper` (degrees), `motor`, `motorSpeed`, `maxMotorTorque`; `angle()`, `setMotorSpeed()` |
| `DistanceJoint` | rods and springs | `otherAnchor`, `length` (0 = current), `frequency`, `damping` |
| `RopeJoint` | a maximum length | `otherAnchor`, `maxLength` |
| `PrismaticJoint` | pistons, lifts, sliding doors | `axis`, `limit`, `lower`, `upper`, `motor`, `motorSpeed`, `maxMotorForce`; `translation()`, `setMotorSpeed()` |
| `WeldJoint` | glue | `frequency`, `damping` |
| `WheelJoint` | carts (the owner is the wheel, `other` the chassis) | `axis`, `frequency`, `damping`, `motor`, `motorSpeed` |

All have `collideConnected` and `breakForce`. A joint pulled harder than its `breakForce` breaks and publishes
`JointBroken(entity, joint)`; `isMade()`, `isBroken()` and `isFailed()` tell its state.

## 10. Ropes, chains and bridges
```java
// a lamp on a chain from a ceiling point; a sagging bridge between a world point and a post
Box2dChains.rope(world, prefabs, World.NONE, 18.5f, 16.5f, lamp, 19.1f, 11.5f, 5, "props/chain", 1f);
Box2dChains.rope(world, prefabs, World.NONE, 54.5f, 4.5f, post, 69.2f, 4.9f, 12, "props/bridge", 1.06f);
```
- **Segments:** each segment prefab needs a box `RigidBody`; its width is set to the segment's length.
- **Joints:** each segment is hinged to the one before. The far end gets a `RevoluteJoint` to the last segment, so it
  must not have one of its own.
- **Slack** above 1 makes the rope sag; segments of one rope don't collide with each other.
- **Grabbable:** mark segments `Grabbable` for the platformer hero to grab ([kit-platformer](Kit-Platformer)).

## 11. Water
```json
"Buoyancy": { "density": 1.2, "linearDrag": 2.5, "flowX": 0 }
```
- **The water body:** put `Buoyancy` on an entity with a sensor box `RigidBody` (not rotated).
- **Floating:** dynamic bodies inside float by their submerged area; a crate of density 0.5 in water of density 1
  floats half under. Drag slows them, and `flowX`/`flowY` carry them.
- **Events:** `EnteredWater(entity, water)` and `LeftWater` fire when a body's first fixture enters and its last
  leaves.
- **Bodies with gravity scale 0** (a hero on the Box2D motor) are not pushed; use the events.

## 12. Breakables
```json
"Breakable": { "threshold": 30, "shardPrefab": "props/shard", "shards": 6 }
```
- **Breaking:** a contact impulse above `threshold` destroys the body after the step and publishes
  `BodyBroken(entity, x, y, vx, vy)`.
- **Shards:** it spawns `shards` of the prefab moving with it, if you called `physics.setPrefabs(prefabs)`.
- **Choosing the threshold:** for example a heavy crate dropped onto a board (about 60) but not a hero landing on it
  (25 at most).

**F3** draws joints in orange, an arrow through one-way fixtures, and water in cyan.

## 13. Not included
- polygons and chain shapes (bodies are boxes and circles);
- gear and pulley joints;
- soft bodies and fluids (water is buoyancy only);
- Box2D v3.

## 14. Common mistakes
| Symptom | Cause | Fix |
| --- | --- | --- |
| `UnsatisfiedLinkError` at start | Box2D natives missing for the platform | add the `gdx-box2d-platform` natives (section 2) |
| Release build crashes on the first contact | R8 renamed Box2D's callbacks | the keep rule in `proguard-rules.pro` |
| Bodies keep existing after a scene change | no `dispose()` | `physics.dispose()` in `exit()` |
| Changing `RigidBody.width` does nothing | fields are read once | remove and add the component, or use the methods |
| Gaps in stacks, or crates floating | the shape matches the image, not the visible art | measure the art's opaque pixels |
| Crates rotate around a corner | sprite origin at bottom-left | `origin` at the image centre |
| A joint is never made | its `other` entity has no body, or is the owner itself | give it a `RigidBody`; a warning names both after 10 steps |
| A breakable never breaks, or breaks when stepped on | the threshold is far from the impulses involved | log `BodyBroken`, tune `threshold` against the heaviest hit that should not break it |
| Shards never appear | no prefab library | `physics.setPrefabs(prefabs)` |
