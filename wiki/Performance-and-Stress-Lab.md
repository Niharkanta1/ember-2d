# Performance and the Stress Lab

How much can Ember2D put on one screen and still hold 60 fps? This page gives the measured answer, explains how it
was measured, and shows how to measure your own device. Spec F-037; the demo is `demos/demo-stress-lab`.

![Everything at once: a lit arena with crates, a running swarm, a bullet storm and particle bursts](images/stress-everything.png)

> **Status.** Desktop numbers below were measured on 2026-11-30 with release builds. **Android boundaries are not
> measured yet**: every scene runs on the API 23 emulator, but that day the emulator held only about 37 fps even for
> an almost empty scene, so no 60 fps boundary exists there. Phone numbers will be added when a real device is
> measured. Screenshots are from dev builds (hence the "DEV BUILD" line); the numbers are not.

## 1. Results (desktop)

**Machine:** NVIDIA GeForce RTX 4070, OpenGL 4.6, Windows 11, Java 21.0.4, 8 cores, 1280 x 720 window, vsync off.

**Boundary** = the largest object count whose last second of frames stayed within the 60 fps budget: an **average
frame time of at most 16.7 ms and a 1 % low of at most 20 ms**, measured with the count held steady.

| Scene | Options | Holds 60 fps up to | Target | Avg / 1 % low (ms) | World draw calls | What limits it |
| --- | --- | --- | --- | --- | --- | --- |
| Crate Drop | balls, sleeping | **2,550 Box2D bodies** | 2,000 | 7.64 / 18.05 | 4 | the Box2D step |
| Crate Drop, lit | balls, sleeping | **2,400 bodies** | 1,000 | 13.54 / 18.23 | 16 | Box2D, then 2,400 shadow casters |
| Sprite Swarm | - | **123,891 animated sprites** | 20,000 | 15.93 / 17.46 | 125 | CPU: animation, movement, sprite collection and sorting |
| Sprite Swarm | Y-sort | **72,436 sprites** | - | 16.08 / 17.17 | 74 | the Y-sort |
| Sprite Swarm | raw libGDX baseline | **961,596 sprites** | - | 16.54 / 18.66 | 963 | the batch (vertex upload) |
| Bullet Storm | ship collision | **263,100 bullets** | 10,000 | 14.15 / 17.17 | 267 | the bullet step and drawing |
| Particle Storm | - | **9,457 effects** (up to about 113,000 particles) | - | 10.23 / 18.91 | 9,197 | draw calls: one per effect |
| Everything at once, lit | balls, sleeping, ship collision | **27,316 objects** | - | 14.13 / 17.47 | 2,249 | the particles' draw calls, then the lit crates |
| ECS throughput | - | **385,000 entities** | - | 7.38 / 17.20 | 1 | iterating three logic systems (nothing drawn) |

Every target from the spec is beaten at least five times over.

**How reliable are these numbers?**
- One run per scene. Repeat runs on the same PC differed by up to about **10 %**.
- The boundary's resolution is one ramp step, 5 % of the count.
- An earlier run with libGDX's `GLProfiler` switched on gave lower numbers (6,442 effects instead of 9,457, for
  example). The profiler checks for GL errors after every GL call, so it is off for all numbers on this page.
- Desktop runs uncapped (vsync off) to show headroom. With vsync on, the game simply stops at your display's rate.

## 2. The scenes

| | |
| --- | --- |
| ![Crate Drop with 1,500 bodies](images/stress-crate-drop.png) | **Crate Drop.** Box2D crates and spiked balls pour into a walled arena and pile up. Options: balls, sleeping (off keeps every body awake: the worst case). |
| ![Crate Drop at dusk with four lamps](images/stress-crate-drop-lit.png) | **Crate Drop, lit.** The same at dusk: four lamps casting shadows, every body an occluder, bloom, a colour grade and a vignette. |
| ![Sprite Swarm with 1,000 running frogs](images/stress-sprite-swarm.png) | **Sprite Swarm.** Animated runners (five Pixel Adventure characters) bouncing around the view. Options: Y-sort, spin and scale, five textures, a material on every sprite, and the **raw libGDX baseline**: the same sprites moved, animated and drawn from plain arrays with a bare `SpriteBatch`, no ECS. |
| ![Bullet Storm: spirals, rings and waves](images/stress-bullet-storm.png) | **Bullet Storm.** Enemies fire spirals, rings, aimed fans and waves (kit-bullets patterns) without pause at a ship that weaves on its own, with a hitbox and a graze ring. More and Less add and remove enemies. |
| ![Particle Storm with 100 bursts](images/stress-particle-storm.png) | **Particle Storm.** Pooled libGDX particle bursts all over the screen, through the engine's `Particles`. |
| ![Everything at once](images/stress-everything.png) | **Everything at once.** Crates, swarm, bullets and particles together, lit, with post-processing: the realistic case. |

**ECS throughput** draws nothing: entities with a Transform, a velocity and a counter, run by three systems (move,
bounce, pulse). It separates the cost of the ECS from the cost of drawing.

## 3. What the numbers teach

1. **Group sprites by texture.** In the first version of Crate Drop, crates and balls were drawn in alternating order,
   and every texture change flushed the batch: **163 draw calls for 300 bodies**. Giving each texture its own `z`
   brought it to 2. Use atlases, or sort by z per texture
   ([Rendering and Camera](Rendering-and-Camera)).
2. **Particles cost one draw call per effect** today: additive effects set and reset the blend function, which
   flushes the batch. Thousands of effects are fine on a desktop GPU; on phones, keep the effect count low. Batching
   effects by blend mode is a planned improvement ([Particles](Particles)).
3. **Physics scenes are bound by Box2D's step**, not by the engine: at the boundary, the frames that carry a physics
   step take about 18 ms. Let bodies sleep, and keep piles small on phones ([Physics with Box2D](Physics-Box2D)).
4. **The engine's sprite path costs about eight times a bare `SpriteBatch` loop** (124,000 against 962,000 sprites).
   That is the price of components, animation clips, layers and sorting. At over 120,000 animated sprites it is rarely
   the limit, but it is the first place we will profile.
5. **Y-sort costs**: it cuts the swarm from 124,000 to 72,000 sprites. Use it on the layers that need it, not on
   everything.

**Found and fixed by the Stress Lab:** pooled particle effects were drawn **16 times too big** after their first
reuse (the pool restored their pixel size). Every demo with particles had it, including the shooter's hit sparks. The
fix is in the engine with a regression test.

## 4. Measure your own device

```
./gradlew :demos:demo-stress-lab:desktop:releaseJar
java -jar demos/demo-stress-lab/desktop/build/release-jar/desktop-0.1.0-SNAPSHOT-release.jar
```
On Android, build and install `:demos:demo-stress-lab:android:assembleRelease` and use the on-screen buttons.

Pick a scene and press **R** (Ramp). After 3 seconds of warm-up the scene adds a step of objects, holds the count
for 1.25 s, and judges the last second against the budget. Within budget, that count becomes the boundary and the next
step is added. Over budget three times in a row, it stops. On a device that is over budget at the start, it steps
down by a quarter until a count fits, then climbs.

| Key | Button | Does |
| --- | --- | --- |
| Up / Down | + / - | add or remove a step of objects |
| R | Ramp | find the boundary |
| V | VSync | vsync on or off |
| G | GL | texture binds and shader switches (libGDX `GLProfiler`; slows frames, never on while ramping) |
| 1 to 5 | 1 to 5 | the scene's options |
| Esc | Back | back to the menu |

**The HUD** shows the count; fps, average, 1 % low and worst over the last second; the CPU time of the fixed,
update and render phases (`World.phaseNanos`); world draw calls (`Renderer.renderCallsLastFrame()`); the heap; and
each scene's own numbers. The **1 % low** is the number players feel: an average of 10 ms with a 1 % low of 40 ms
stutters.

**Results** in the menu lists every boundary recorded on the device; **Copy as Markdown** puts them on the clipboard.
Each result is also logged as a CSV line under the category `results`, with the device (GPU, GL version, OS, Java,
cores, screen size).

**Automated runs** skip the menu:
```
java -Dstress.scene=swarm -Dstress.ramp=1 -Dstress.exit=1 -jar <release jar>
```
`stress.count` sets the start count and `stress.options` turns options on (for example `5` for the raw libGDX
baseline). Scenes: `crates`, `crates-lit`, `swarm`, `storm`, `particles`, `everything`, `ecs`. On Android the same
names are intent extras:
```
adb shell am start -n dev.ember2d.demo.stress/.android.AndroidLauncher --es stress.scene swarm --es stress.ramp 1
```

**Measuring rules:** use release builds (dev builds show a "not representative" line), keep the game window in the
foreground (a hidden or minimised window can be throttled), and keep the GL profiler off.

## See also
- [Why Ember2D, not plain libGDX](Why-Ember2D-over-libGDX)
- [Logging, Debug Overlay and Dev Tools](Debugging-and-Dev-Tools): the F3 overlay shows the same phase times and the
  renderer's passes
- `documents/specs/F-037-DEMO-STRESS-LAB.md`: the full results, the change notes and the findings
- `documents/guide/06-stress-lab.md`: the guide section
