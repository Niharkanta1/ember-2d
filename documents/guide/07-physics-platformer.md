# 07 — Physics platformers, post-processing and materials

This chapter builds a physics platformer (ADR-024; F-032 to F-036; tasks I-800 to I-870). It covers:
- the platformer hero inside a Box2D world, keeping the kit's feel;
- physics props: crates, seesaws, rope bridges, lamps on chains, water, breakable boards, doors;
- post-processing: bloom, colour grading, vignette, light shafts;
- sprite materials: wind, dissolve, scrolling textures, water with reflections.

The example is **demo-physics-platformer**, three levels made with all of the above: Sunset Woods, Flooded Mine and
Night Storm.

> Status: draft for the developer's review at the Phase 6 gate. Not approved yet.

## 1. What goes where
| Part | Module | Main types |
|---|---|---|
| The motor seam | `kit-platformer` | `PlatformerMotor`, `CollisionMotor`, `PlatformerSystem(world, motor, input, events)` |
| The hero on Box2D | `kit-platformer-box2d` (bridge module) | `Box2dMotor`, `RopeGrab`, `RopeGrabSystem`, `PlatformerBox2dKit` |
| Physics props | `ember-box2d` | body API on `Box2dSystem` and `RigidBody`, joint components, `Box2dChains`, `Buoyancy`, `Breakable`, `Grabbable` |
| Post-processing | `ember-core` (`ember.render.post`) | `renderer.post()`, `Bloom`, `ColorGrade`, `Vignette`, `GodRays`, `ChromaticAberration`, `FilmGrain`, `ShaderEffect` |
| Sprite materials | `ember-core` (`ember.render`) | `Sprite.materialId`, `Sprite.params`, `renderer.materialLibrary()`, `WaterReflection` |

A game that only wants the kinematic platformer keeps using `kit-platformer` alone, with no Box2D natives.

## 2. The hero on Box2D
Add the bridge module and the Box2D natives (the generator's platformer template already has the natives):
```groovy
// core/build.gradle
api project(':ember-box2d')
api project(':kits:kit-platformer-box2d')
```
Register the components next to the others: `PlatformerKit`, `PlatformerBox2dKit` (`RopeGrab`) and `Box2dKit`.

**The hero prefab** swaps `Collider` and `Actor` for a `RigidBody`. The entity's position stays at the feet; the body's
centre is half its height above them:
```json
"RigidBody": { "width": 0.875, "height": 1.375, "offset": [0, 0.6875], "category": 2, "fixedRotation": true },
"PlatformerBody": {},
"RopeGrab": { "handY": 1.2 }
```

**Systems, in this order** (all in the fixed step):
```java
Box2dSystem physics = new Box2dSystem(world, context.events(), context.time(), 0f, -20f);
physics.addTileGrid(map.collision());
Box2dMotor motor = new Box2dMotor(physics);
world.addSystem(new RopeGrabSystem(world, motor, input));               // ropes: before the kit
world.addSystem(new PlatformerSystem(world, motor, input, context.events()));
world.addSystem(physics);                                              // the step, after every velocity is set
// exit(): physics.dispose();
```

**What the motor does to the body**, before Box2D makes it:
- fixed rotation and no friction;
- cut corners (`RigidBody.chamfer`), so the hero slides over seams and small steps;
- gravity scale 0: the kit applies its own gravity, so `jumpSpeed`, `gravity` and the rest mean the same as with the
  kinematic motor;
- a density that gives it `PlatformerBody.mass`.

Each step, the kit's velocity becomes the body's: along the ground's surface on slopes, plus the velocity of what the
hero stands on (lifts, seesaws, rolling logs).

**New `PlatformerBody` settings** (only the Box2D motor reads them):

| Field | Default | Meaning |
|---|---|---|
| `mass` | 1 | pushing and being pushed |
| `maxPushMass` | 6 | heavier bodies block the hero; lighter ones slow it by the mass ratio (twice as heavy: half speed) |
| `maxGroundAngle` | 50 | steeper contacts are walls |
| `snapDistance` | 0.25 | how far the hero steps down onto ground below (small steps, crests) |

**Differences from the kinematic motor:**
- Ground and walls come from the last step's contacts, so `Landed` arrives one fixed step later. Jumps are not
  affected (coyote time and the jump buffer cover it). Spike S-06 measured jump height and run speed within 2 % of the
  kinematic motor.
- For knockback, set `PlatformerBody.vx`/`vy`. Impulses on the hero's body are replaced by the kit's velocity on the
  next step.
- Ladders work as before, with a sensor `RigidBody` and a `Ladder` component.

**Mixing motors:** a level can keep enemies on the kinematic motor. The demo's pigs walk on the same tile grid through
a `Collision` world, while the hero and the props are in Box2D.

**Ropes:**
- `RopeGrab` lets the hero grab a `Grabbable` body (a rope link) by holding up in the air.
- Left and right pump the swing, up to `maxSwingSpeed`. Jump lets go with a boost; down lets go.
- While hanging, `Box2dMotor.hang` hands the body to Box2D (world gravity). The kit gets the swing's velocity back
  when the hero lets go.

## 3. Physics props
**The body API** (on `Box2dSystem` and `RigidBody`, no Box2D types):
- `physics.contacts(entity, contactList)`: each contact's other entity, normal, point, the other body's velocity at the
  point, its mass, and whether it is dynamic or one-way.
- `physics.queryBox(x0, y0, x1, y1, mask, out)` and `physics.raycast(x0, y0, x1, y1, mask, hit)`.
- `RigidBody`: `setVelocity`, `applyImpulse`, `setGravityScale`, `setKinematic`, `mass()`.

**One-way platforms:**
- `RigidBody.oneWay` makes a body solid only from above; one-way tiles from Tiled become one-way fixtures.
- `physics.dropThrough(entity, ticks)` lets one body through; down + jump does it for the hero.

**Joints** are components on the entity that owns them. `other` is another entity, or null for the world. Anchors are
in the owner's local coordinates, so prefabs work wherever they are placed:
```json
"RevoluteJoint": { "limit": true, "lower": -18, "upper": 18 }
```
That is the demo's seesaw: a plank hinged to the world at its centre.

| Component | For |
|---|---|
| `RevoluteJoint` | seesaws, hinges, wheels, chain links |
| `DistanceJoint` | rods and springs (`frequency`) |
| `RopeJoint` | a maximum length |
| `PrismaticJoint` | pistons, lifts, sliding doors (`setMotorSpeed` at run time) |
| `WeldJoint` | glue; with `breakForce`, breakable |
| `WheelJoint` | carts |

Any joint with a `breakForce` breaks and publishes `JointBroken`.

**Ropes, chains and bridges:**
```java
// a sagging bridge from a world point to a post entity, 12 planks, 6 % longer than the gap
Box2dChains.rope(world, prefabs, World.NONE, 54.5f, 4.5f, post, 69.2f, 4.9f, 12, "props/bridge", 1.06f);
```
- Each segment owns the revolute joint to the one before it.
- The far end gets one to the last segment, so it must not have a `RevoluteJoint` of its own.
- Segments of one rope do not collide with each other.

**Water:**
- Put `Buoyancy` on a sensor box body.
- Dynamic bodies float by their submerged area (density 0.5 in water of density 1 floats half under), are slowed by
  drag and pushed by `flowX`/`flowY`.
- `EnteredWater` and `LeftWater` fire for every dynamic body. The demo's hero listens to them to swim: lighter
  gravity, and jump strokes upwards.

**Breakables:**
- `Breakable { threshold, shardPrefab, shards }` destroys a body hit harder than `threshold` and spawns shards moving
  with it. Call `physics.setPrefabs(prefabs)` once for the shards.
- `BodyBroken` follows.
- The demo's boards break at 30: a heavy crate dropped on them hits at about 60; the hero landing is at most 25.

**F3** draws every fixture, the joints (orange), one-way arrows and water (cyan).

## 4. Post-processing
```java
PostProcessing post = context.renderer().post();
Bloom bloom = post.add(new Bloom());
bloom.threshold = 0.72f;
post.add(new ColorGrade()).temperature = 0.45f;   // warm dusk
post.add(new Vignette()).intensity = 0.35f;
// exit(): post.clear();
```
- **Stages:** effects run over the lit world image, before the UI.
  - `PostStage.WORLD` (the default for most) works at the virtual resolution, so pixel art stays pixelated.
  - `SCREEN` works after scaling to the window.
- **Cost:** an empty chain, or one with every effect off, costs nothing.
  - Grading effects next to each other (`ColorGrade`, `Vignette`, `ChromaticAberration`, `FilmGrain`) run as one pass.
  - `Bloom` is 2 + 2 × `iterations` small passes.
- **Fading:** every effect has `enabled` and `amount` (0 to 1+), for tweens. The storm sets
  `ChromaticAberration.amount` to 1 when the hero is hurt and lets it fade.
- **`GodRays.follow(world, entity)`** keeps the shafts on a light; they fade as the source leaves the view.
- **From data:** `post.addFromJson(array)` reads the built-ins, as the demo's sidecars do:
  `[{"type": "Bloom", "threshold": 0.72}]`.
- **Custom effects:** extend `ShaderEffect` with a fragment shader (GLSL ES 1.00, `u_texture`, `v_texCoords`) and
  set its uniforms in `uniforms(shader, context)`.
- **Leftovers:** when the last scene on the stack exits, the engine clears what it left in the chain (with a warning
  in dev runs).

F3 shows `Post: n passes, x ms`; the dev tools' **Post** panel switches and tunes each effect.

## 5. Sprite materials
```json
"Sprite": { "regionId": "tex.props_grass", "origin": [8, 0], "materialId": "material.wind",
            "params": { "u_phase": 0.3 } }
```
| Material | Main values | Notes |
|---|---|---|
| `material.wind` | `u_strength`, `u_speed`, `u_phase` | the top of the sprite sways; done on the CPU, so a field of grass still batches |
| `material.dissolve` | `u_progress` 0 to 1, `u_edgeColor`, `u_edgeWidth` | the demo's pigs burn away when defeated |
| `material.scroll` | `u_speedX`, `u_speedY`, `u_wave` | needs a texture that repeats (its own image, Repeat wrap) |
| `material.water` | `u_tint`, `u_waveAmp`, `u_reflectivity` | with a `WaterReflection`, mirrors what is above |

**Batching:** sprites with the same material and no values of their own draw together. A sprite with its own
`params` (other than wind's), or a flash, costs a batch flush.

**Tile layers:** the Tiled layer property `material` draws the whole layer with a material.

**Reflections:** a render pass redraws the layers before the water layer, mirrored about the water line. Reflections
show no lighting and no material effects.
```java
WaterReflection reflection = new WaterReflection(renderer, sprites, "water", waterTop, 0.5f);
renderer.addPass(reflection);
// exit(): renderer.removePass(reflection); reflection.dispose();
```

**Your own materials** are assets:
- shader files (`.frag`/`.vert`, type `shader`);
- a material JSON (type `material`):
  ```json
  { "version": 1, "fragment": "shader.glow.frag", "uniforms": { "u_strength": 0.5 }, "textures": { "u_noise": "tex.noise" } }
  ```
- The material vertex shader gives fragment shaders `v_worldPos`, plus the usual `v_texCoords` and `v_color`.
- Saving a shader in a dev run reloads it. A shader that stops compiling keeps the last good one.

## 6. The demo
Run it with `./gradlew :demos:demo-physics-platformer:desktop:run` (Bench is on the main menu).

**Sunset Woods:**
- crates to push and a ledge that needs one;
- a seesaw, a rope bridge over spikes, a rope swing, a one-way canopy;
- fireflies with bloom, grass in the wind, a warm grade.

**Flooded Mine:**
- the hero's lantern, and lamps swinging on chains, casting shadows;
- a pool where light crates float and the hero swims, and a scrolling waterfall;
- a heavy crate to drop on boards;
- light shafts from a crack;
- a door held open only while something weighs down its plate.

**Night Storm:**
- rain and lightning (the ambient light and the grade flash);
- spiked balls rolling down a ramp, boards over a gap, a lift, a cold grade.

**How a level is made:**
- **The map** (`maps/level<N>.tmx`) places prefabs.
- **The sidecar** (`maps/level<N>.json`, asset `look.level<N>`) sets:
  - the ambient light and sun;
  - the post chain;
  - the weather (`none`, `drips`, `storm`);
  - the hero's lantern;
  - whether lamps cast shadows.
- **A few objects describe what the scene builds** (`LevelProps`):
  - `RopeAnchor` (`to`, `segments`, `slack`, `segment`, `length`) becomes a rope, chain or bridge;
  - `Water` (`width`, `height`) becomes a pool with its body, sprite and reflection.
- **The maps and prefabs come from scripts** in `assets-src/demo-physics-platformer/` (start-over generators; Tiled
  is the editor after that).

**Settings** add **Effects** (0 off, 1 low, 2 high; phones default to low) and **Lights** on/off.

**Measuring options** (desktop `-D`, Android intent extras `--es`):
- `demo.level` and `demo.at` (start a level, at a column);
- `demo.fps` (logs frame times under `fps`);
- `demo.post` (forces the effects quality);
- `bench.physics` (the bench).

**Side-view shadows:**
- Lighting draws shadows on the flat image. A sun, or a lamp outdoors, throws shadows across the sky backdrop that
  match nothing visible.
- So the demo lights its outdoor levels without shadows and keeps lamp shadows underground, where a wall catches them.

## 7. Performance and Android
| Where | Result |
|---|---|
| S-06 physics bench, desktop | 200 bodies and the hero: 0.47–0.70 ms per physics step with lighting |
| Night Storm, desktop (RTX 4070) | about 178 fps, worst frame under 9 ms after loading |
| Every level, API 23 emulator, debug and release, effects low and high | the emulator's frame cap (about 56.6 fps); engine work 2.8–4.6 ms per frame; post-processing 7 passes in under 0.5 ms |

- No shader or GL errors on GLES 2 in debug or release (R8). Every post and material shader is tested for GLSL ES
  reserved words.
- A real phone has not been measured yet.

## 8. Checklist
- [ ] `kit-platformer-box2d` and `ember-box2d` in the core module; Box2D natives in both launchers.
- [ ] The hero prefab: `RigidBody` (offset to the body's centre) instead of `Collider` and `Actor`.
- [ ] `RopeGrabSystem`, `PlatformerSystem` with a `Box2dMotor`, then `Box2dSystem`; `physics.dispose()` in `exit()`.
- [ ] `physics.setPrefabs(prefabs)` if anything breaks into shards.
- [ ] Props as prefabs with joint components; ropes with `Box2dChains.rope`.
- [ ] Post effects added in `enter()`, `post.clear()` in `exit()`; an effects setting for phones.
- [ ] Materials by ID on sprites or tile layers; a `WaterReflection` pass removed and disposed in `exit()`.
- [ ] Shadows only where something behind can catch them.
- [ ] F3 and the Post and Lighting panels on your target hardware.
