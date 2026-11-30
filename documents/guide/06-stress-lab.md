# Measuring performance: the Stress Lab

> Draft (F-037, I-970), written 2026-11-30 from the delivered demo; waiting for the developer's review.

The Stress Lab (`demos/demo-stress-lab`) answers one question with numbers you can reproduce: **how much can Ember2D
put on one screen and still hold 60 fps?** It has seven scenes, a measuring HUD and a ramp that finds the boundary
for you.

## Running it

```
./gradlew :demos:demo-stress-lab:desktop:run          # dev build: fine for looking, not for numbers
./gradlew :demos:demo-stress-lab:desktop:releaseJar   # measure this one
java -jar demos/demo-stress-lab/desktop/build/release-jar/desktop-0.1.0-SNAPSHOT-release.jar
```

On Android, install the release APK (`:demos:demo-stress-lab:android:assembleRelease`) and use the on-screen buttons.

| Scene | Load | Options (keys 1 to 5) |
|---|---|---|
| Crate Drop | Box2D crates and spiked balls pouring into a walled arena | balls, sleeping |
| Crate Drop, lit | the same at dusk: four shadowed lamps, every body an occluder, bloom, grade, vignette | balls, sleeping |
| Sprite Swarm | animated runners (five Pixel Adventure characters) bouncing around | Y-sort, spin and scale, five textures, material, raw libGDX |
| Bullet Storm | enemies firing spirals, rings, aimed fans and waves at a weaving ship | ship collision |
| Particle Storm | pooled particle bursts all over the screen | dust as well |
| Everything at once | crates, swarm, bullets and particles together, lit, with post-processing | the parts' options |
| ECS throughput | entities with three logic systems, nothing drawn | - |

**Controls:** Up and Down (or + and -) add and remove objects, **R** (Ramp) finds the boundary, **V** toggles vsync,
**G** (GL) shows texture binds and shader switches, Esc (Back) returns to the menu. **Results** in the menu lists
every boundary recorded on the device and copies them as a Markdown table.

## Reading the HUD

- **fps, avg, 1 % low, worst:** over the last second. The **1 % low** (the 99th percentile frame time) is the number
  players feel: an average of 10 ms with a 1 % low of 40 ms stutters.
- **fixed, update, render:** the CPU time of the scene's systems per frame, from `World.phaseNanos(Phase)`. Fixed
  adds up all fixed steps of the frame. The F3 overlay shows the same line, and the renderer's passes.
- **draws:** draw calls of the world batch (`Renderer.renderCallsLastFrame()`). Each texture or blend change flushes
  the batch.
- **heap**, then each scene's own numbers (awake bodies, enemies, hits and grazes, ...).

The desktop build runs uncapped (vsync off) to show headroom; press V to see the real 60 Hz experience. Keep the GL
profiler (G) off while measuring: it checks for GL errors after every GL call, which slows the frame it measures,
badly on Android.

## The ramp

Press **R**. After 3 seconds of warm-up the scene adds a step of objects, holds the count for 1.25 seconds, and judges
the last second: within budget means an average of at most 16.7 ms **and** a 1 % low of at most 20 ms. Within
budget, that count becomes the boundary and the next step is added (5 % of the count, or more at small counts). Over
budget three times in a row, it stops. On a device that is already over budget at the start count, it steps down by
a quarter until a count is within budget, then climbs.

Each result is saved (Results screen) and logged as a CSV line under the category `results`, with the device: GPU,
GL version, OS, Java, cores and screen size.

Measuring runs can skip the menu: `-Dstress.scene=swarm -Dstress.ramp=1 -Dstress.exit=1`, plus `stress.count` (start
count) and `stress.options` (for example `5` for the raw libGDX baseline). On Android the same names work as intent
extras: `adb shell am start -n dev.ember2d.demo.stress/.android.AndroidLauncher --es stress.scene swarm --es stress.ramp 1`.

## Measured boundaries

Release build, 2026-11-30, NVIDIA GeForce RTX 4070, Windows 11, Java 21, 1280 x 720, vsync off. Repeat runs differ by
up to about 10 %.

| Scene | Boundary at 60 fps |
|---|---|
| Crate Drop | 2,550 bodies |
| Crate Drop, lit | 2,400 bodies |
| Sprite Swarm | 123,891 animated sprites (72,436 with Y-sort) |
| Sprite Swarm, raw libGDX | 961,596 sprites |
| Bullet Storm | 263,100 bullets |
| Particle Storm | 9,457 effects |
| Everything at once, lit | 27,316 objects |
| ECS throughput | 385,000 entities |

Android phone numbers are still to be measured; the API 23 emulator runs every scene but is too slow that day to hold
60 fps even for an empty scene. The full table, with frame times, draw calls and what limits each scene, is in
`specs/F-037-DEMO-STRESS-LAB.md`.

## What the numbers teach

- **Group by texture.** Crates and balls drawn in alternating order cost one draw call per sprite (163 calls for 300
  bodies); giving each texture its own `z` brings it to 2. Use atlases, or sort by z per texture.
- **Particles cost a draw call per effect** today, because additive effects reset the blend function. Thousands of
  effects are fine on desktop; on phones keep effect counts low until effects are batched (a planned improvement).
- **Physics scenes are bound by Box2D's step**, not by the engine: at the boundary, the frames that carry a step take
  about 18 ms. Let bodies sleep, and keep piles small on phones.
- **The engine's sprite path costs about eight times a bare `SpriteBatch` loop** (animation, components, sorting).
  At over 120,000 animated sprites that is rarely the limit, but it is the place to profile first.
- **Y-sort costs**: it roughly halves the swarm. Use it on the layers that need it, not on everything.
