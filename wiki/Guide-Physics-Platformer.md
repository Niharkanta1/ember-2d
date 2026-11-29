# Guide: Physics Platformer

`demos/demo-physics-platformer` (F-036) is a platformer where the hero lives in a Box2D world:
- it pushes crates, rides seesaws and lifts, crosses rope bridges, swings on ropes and swims;
- the levels are lit, post-processed and use sprite materials.

It uses:
- `kit-platformer` with the Box2D motor from `kit-platformer-box2d`;
- `ember-box2d`'s joints, water and breakables;
- lighting, post-processing and materials.

```
./gradlew :demos:demo-physics-platformer:desktop:run
./gradlew :demos:demo-physics-platformer:android:installDebug
```

![Sunset Woods: the rope bridge over a spike pit](images/physics-woods-bridge.png)

## 1. The levels
| Level | Look | Physics |
|---|---|---|
| Sunset Woods | dusk light, a warm grade, bloom on fireflies, grass swaying in the wind | crates (one heavy) to push onto a ledge, a seesaw, a rope bridge over spikes, a rope swing, a one-way canopy |
| Flooded Mine | dark; the hero's lantern; lamps swinging on chains, casting shadows; light shafts from a crack; a scrolling waterfall; water that mirrors the cave | a pool where light crates float and the hero swims, a heavy crate to drop on boards, a door held open by weight on its plate |
| Night Storm | rain and lightning, a cold grade, a vignette, a colour split when hurt | spiked balls rolling down a ramp, boards over a gap, a lift, lamps on chains |

![Flooded Mine: swimming by floating crates under a lamp](images/physics-mine-pool.png)
![Night Storm: rain under a lamp](images/physics-storm.png)

**Rules:**
- Pigs keep the kinematic motor. Stomping them, or dropping a crate on them, dissolves them (`material.dissolve`).
- Each level's goal needs its golden fruit.
- Apples count as score.

## 2. Controls
- **Move:** arrows or WASD.
- **Jump:** Space or Z.
- **Grab a rope:** hold up in the air. Left and right swing it, jump lets go with a boost, down drops.
- **Swim:** jump strokes upwards in water.
- **Drop through a one-way plank:** down + jump.
- **Gamepads and touch:** as in the [platformer demo](Guide-Platformer).

## 3. How a level is built
- **The map** `maps/level<N>.tmx` places prefab objects.
- **The sidecar** `maps/level<N>.json` (asset `look.level<N>`) sets the look:
  ```json
  { "ambient": [0.55, 0.38, 0.45], "sun": { "color": [1.0, 0.62, 0.35], "intensity": 0.9, "angle": 200 },
    "post": [ { "type": "Bloom", "threshold": 0.72 }, { "type": "ColorGrade", "temperature": 0.45 } ],
    "weather": "none", "heroLight": false, "lampShadows": false }
  ```
  The `post` list goes straight to `PostProcessing.addFromJson`. `weather` is `none`, `drips` or `storm`.
- **Two demo components describe things the scene builds** (`LevelProps`):
  - **`RopeAnchor`** (`to`, `segments`, `slack`, `segment`, `length`) becomes a rope, chain or bridge from
    `Box2dChains.rope`. A chain lamp is a `props/lamp` with an anchor above it whose `to` points at the lamp.
  - **`Water`** (`width`, `height`) becomes a sensor body for the prefab's `Buoyancy`, a water sprite
    (`material.water`) and a `WaterReflection`.
- **Everything else is a prefab:**
  - `props/crate`, `props/seesaw` (a plank with a `RevoluteJoint`), `props/board` (`Breakable`);
  - `props/door` (`PrismaticJoint`) with its `props/plate`;
  - `props/lift` (a kinematic body with a `Mover`), `props/spawner`, `props/ramp`;
  - `items/apple`, `items/key`, `deco/grass` (`material.wind`), `deco/waterfall-tall` (`material.scroll`).

The maps, prefabs, art copies and sounds come from scripts in `assets-src/demo-physics-platformer/`. They are
start-over generators; Tiled is the editor after that.

## 4. Systems
```java
world.addSystem(new PropsSystem(world, physics, prefabs, time));   // lift velocities, spawners, plates
world.addSystem(new PatrollerSystem(world, collision));           // pigs: kinematic motor
world.addSystem(new RopeGrabSystem(world, motor, input));
world.addSystem(new PlatformerSystem(world, motor, input, events));
world.addSystem(physics);                                         // the Box2D step
world.addSystem(new CollisionSystem(world, collision));
world.addSystem(level);                                           // rules: hazards, fruit, checkpoints, goal, swimming
```
The pigs and the hero share the tile grid: `collision.addTileGrid(...)` and `physics.addTileGrid(...)` with the same
map.

## 5. Settings and Android
- **Settings** add **Effects** (0 off, 1 low, 2 high; phones default to low) and **Lights** on/off.
- **Measuring runs:** `demo.level`, `demo.at` (a column), `demo.fps` (logs frame times) and `demo.post`.
  - Desktop: `-D` options.
  - Android: intent extras, for example
    `adb shell am start -n dev.ember2d.demo.physics/.android.AndroidLauncher --es demo.level 2 --es demo.fps 1`.
- **On the API 23 emulator**, every level holds the frame cap (about 56.6 fps) in debug and release with effects low
  and high; engine work is 2.8–4.6 ms per frame.
- A real phone has not been measured yet.

## 6. The physics bench
**Bench** on the main menu, or `-Dbench.physics=1`, is spike S-06's measurement kept as a scene:
- 200 crates and spiked balls in a walled arena;
- the playable hero;
- two lamps.

It logs the physics cost every two seconds (0.47–0.70 ms per step on desktop).

## 7. Notes
- **Shadows in side view:** lighting draws shadows on the flat image, so a sun or an outdoor lamp throws shadows
  across the sky backdrop. The demo turns them off outdoors and keeps lamp shadows in the mine, where the wall behind
  catches them.
- **Map-end walls:** the invisible walls at both ends of each map are Box2D bodies of their own category, left out of
  the occluders so they cast nothing.

See also: [kit-platformer](Kit-Platformer), [Physics with Box2D](Physics-Box2D), [Post-Processing](Post-Processing),
[Sprite Materials](Sprite-Materials), [Lighting and Atmosphere](Lighting-and-Atmosphere).
