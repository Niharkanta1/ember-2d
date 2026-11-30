# F-037 — Demo: Stress Lab (performance scenes)

- Status: Implemented, awaiting review (approved by the developer 2026-11-30, with scenes 5, 6 and 7 and the
  engine phase timing; measured results and change notes at the end)
- Phase: demos (ADR-018)
- Module: `demos/demo-stress-lab` (created with `./gradlew newGame`, F-027)
- Depends on: F-006B and F-033 (Box2D), F-031 (lighting), F-034 (post-processing), F-035 (materials), F-007
  (animation), F-024 (bullets), F-004 (renderer), F-014 (debug overlay)
- Tasks: I-900 to I-970

## Goal
Show, with numbers anyone can reproduce, how far Ember2D goes before it drops below 60 fps:
- a scene each for physics, animated sprites and bullets, each pushed from hundreds to thousands of objects on one
  screen;
- the measurements a production engine is judged by: frame-time percentiles, CPU cost per part of the frame, draw
  calls and memory;
- reported for desktop and Android.

## Scope
**One demo, a menu of scenes, one measuring HUD.**

**The HUD** (on top of every scene, unlit, drawn by the UI):
- the object count;
- FPS;
- frame time: average, 1 % low (the 99th percentile frame time) and worst, over the last two seconds;
- CPU time per part: fixed step (physics or bullets), update, render, post and lighting passes;
- draw calls (batch flushes) and sprites drawn;
- Java heap in use and its growth per second;
- the device: GPU name, OpenGL version, OS, Java version, CPU cores, screen size.

**Two modes per scene:**
- **Interactive:** add or remove objects (keys, buttons, touch).
- **Ramp:** the scene adds objects at a steady rate until frame time stays above budget (16.7 ms average, or a 1 %
  low above 20 ms) for 3 seconds. Then it records the **boundary**: the largest count that held 60 fps. It shows a
  results card and writes one CSV line.

**Honest measuring rules** (shown on the results card and in the guide):
- **Builds:** release builds; the dev tools and debug overlay are off.
- **Frame cap:** desktop runs with vsync off and an uncapped frame rate, to show headroom. A "vsync" toggle shows the
  real 60 Hz experience.
- **Timing:** 3 s of warm-up before measuring; 10 s measuring windows.
- **Repeats:** the same seed every run, so runs are comparable.
- **Device:** written into every result line.

**Scenes:**

| # | Scene | What it shows | Options |
|---|---|---|---|
| 1 | **Crate Drop** (plain) | Box2D boxes and balls rain into a walled arena and pile up | spawn rate, boxes or balls or both, sleeping on or off |
| 2 | **Crate Drop: lit** | the same scene at dusk | lighting with 4 shadowed lamps and the crates as occluders (F-031); bloom, grade and vignette (F-034) |
| 3 | **Sprite Swarm** | animated sprites (Pixel Adventure characters running) bouncing around the screen | Y-sort on or off (sorting cost); rotate and scale; one texture or several (batching); a material on every sprite (shader cost); **raw libGDX** (the same sprites with a bare `SpriteBatch` and no ECS, to show the engine's own overhead) |
| 4 | **Bullet Storm** | enemies firing spirals, rings, aimed fans and waves continuously at a player ship with a hitbox and graze ring | enemy count, fire rate, patterns, player collision on or off |

**Also included** (chosen by the developer, 2026-11-30):

| # | Scene | Why |
|---|---|---|
| 5 | **Particle Storm**: many pooled particle effects (fire, smoke, sparks) | particles are a common frame-rate killer, and Ember2D wraps libGDX's particle system (F-014) |
| 6 | **Everything**: crates, a swarm, bullets and particles together, lit, with post-processing | the realistic case: a game does several of these at once |
| 7 | **ECS throughput**: 10,000 to 100,000 entities with three logic systems and nothing drawn | separates engine logic cost from rendering cost; uses the existing ECS benchmark's systems |

**Results:**
- **A Results screen** lists every recorded boundary on this device.
- **"Copy results"** puts a Markdown table on the clipboard.
- **CSV:** each result is appended to `stress-results.csv` in the save folder.
- **The guide** gets a table of measured boundaries per device: desktop, the API 23 emulator, and the developer's
  phone when measured.

**Platforms:** desktop and Android (touch buttons for add, remove, ramp and back).

**Art:** Pixel Adventure characters, crates and fruit (CC0, as the other demos). Bullets and the ship are drawn by
the demo.

## Non-goals
- **Comparisons with other engines.** A bare libGDX baseline (scene 3) shows Ember2D's own overhead without making
  claims about engines we cannot run the same way.
- **GPU profiling** beyond frame time and draw calls (no GPU timers on OpenGL ES 2.0).
- **Network or loading benchmarks.**

## User-facing behaviour
- Start the demo, choose **Crate Drop**, press **Ramp**: crates pour in until the frame rate gives way. A card says,
  for example, "1,840 bodies held 60 fps on <device>".
- In **Sprite Swarm**, switch on **Y-sort** and watch the 1 % low move; switch to **raw libGDX** to see how much the
  engine adds.
- In **Bullet Storm**, the ship weaves through the patterns. The HUD shows bullets, the bullet step time and draw
  calls.

## API sketch
No engine API changes are planned. The demo's own code:
- **`StressLabGame`** (bootstrap) and **`MenuScene`**.
- **`StressScene`**, a base class for the four scenes: `count()`, `add(n)`, `remove(n)` and the options.
- **`StressHud`:** the overlay, built from engine stats.
- **`FrameStats`:** a ring buffer of frame times; average, percentiles and worst, with no allocation.
- **`RampController`** and **`ResultLog`** (CSV and the Markdown table).

Engine stats it reads, all existing:
- `Time`;
- `GdxRenderer.renderCallsLastFrame()`, `passMillisLastFrame()`, `postMillisLastFrame()`;
- `LightingStats`, `Box2dSystem.bodyCount()`, `BulletWorld.count()`;
- `Gdx.app.getJavaHeap()`, `Gdx.graphics.getGLVersion()`.

**Small engine addition** (approved): `World` records the time each phase took in the last frame
(`phaseNanos(Phase)`). One `System.nanoTime()` pair per phase, no allocation; the F3 overlay shows it too.

## Data model
- **Scene settings** (spawn rates, budgets, option defaults) in `stress.json`.
- **Results** in `stress-results.csv` (save folder), one line per measurement:
  `date, scene, options, boundary count, fps, avg ms, 1% low ms, worst ms, draw calls, heap MB, device`.

## Dependencies
Engine modules and kits already in use: `ember-core`, `ember-box2d`, `kit-bullets`, `kit-common` (UI helpers),
lighting, post-processing and materials. Nothing new from outside.

## Lifecycle/resource ownership
- **Each scene owns its world**, physics, lighting, post chain and pools, and disposes them on exit.
- **The results log** is written through the save store (no file access outside `ember.save`).

## Error handling
- A missing settings file falls back to defaults.
- CSV write failures are shown on the results card and logged, never crashing the demo.

## Performance considerations
This demo is the measurement, so its own cost must not distort it:
- **The HUD** redraws its text twice a second, not every frame.
- **Frame statistics** use preallocated arrays.
- **Spawning** reuses pooled entities or prefabs where the engine allows it.
- **The release build** is used for numbers; dev builds show a "dev build: numbers not representative" badge.

**Targets to confirm by measurement** (minimums at 60 fps; the ramp finds the real boundary):

| Scene | Desktop (reference PC) | API 23 emulator |
|---|---|---|
| Crate Drop | 2,000 bodies | 500 bodies |
| Crate Drop, lit | 1,000 bodies | 250 bodies |
| Sprite Swarm | 20,000 animated sprites | 3,000 |
| Bullet Storm | 10,000 bullets | 3,000 (the F-024 target) |

If a scene misses its target, the measurement is still reported, and the bottleneck (from the CPU breakdown) goes into
the results as a finding, not hidden.

## Worked example
Not applicable (a demo). The guide chapter shows how to run a ramp on desktop and Android and how to read the HUD.

## Acceptance criteria
1. The seven scenes run on desktop and Android, debug and release.
2. Each scene's ramp finds and records a boundary, with the result line written and shown.
3. The HUD's numbers match an independent check: frame times against the F3 overlay, counts against the scene.
4. Measured boundaries for desktop and the API 23 emulator are written into this spec and the guide. Any scene below
   its target names its bottleneck.
5. No allocation per frame in the demo's own HUD and statistics after warm-up (a test).
6. The raw libGDX baseline in Sprite Swarm draws the same sprites, so the engine's overhead is a fair comparison.

## Tests
- **Unit:** `FrameStats` percentiles on known sequences; the ramp's stop rule; CSV and Markdown formatting.
- **No allocation:** `FrameStats` and the HUD update.
- **Smoke:** each scene runs headless for 300 fixed steps with 1,000 objects without errors.
- **Manual and measured:** ramps on desktop and the emulator, results committed in the spec and guide.

## Risks/open questions
1. **Desktop numbers depend on the reference PC** (RTX 4070); the emulator is not a phone, so phone numbers come
   from the developer.
2. **Box2D's own solver dominates large piles;** the boundary there measures Box2D more than Ember2D. The HUD's
   physics time makes that visible.

## Measured results (I-970, 2026-11-30)
Release builds, the ramp as implemented (change note 3), the GL profiler off, one run each. **Boundary** = the
largest count whose last second of frames was within budget (average at most 16.7 ms and 1 % low at most 20 ms),
measured at a steady count; resolution one ramp step (5 % of the count, or more at small counts). Repeat runs on the
same PC differed by up to about 10 %.

**Desktop:** NVIDIA GeForce RTX 4070, GL 4.6, Windows 11, Java 21.0.4, 8 cores, 1280 x 720 window, vsync off.

| Scene | Options | Boundary at 60 fps | Target | Avg / 1 % low ms | World draw calls | Limited by |
|---|---|---|---|---|---|---|
| Crate Drop | balls, sleeping | **2,550 bodies** | 2,000 | 7.64 / 18.05 | 4 | the Box2D step (frames that carry a step take about 18 ms) |
| Crate Drop, lit | balls, sleeping | **2,400 bodies** | 1,000 | 13.54 / 18.23 | 16 | Box2D, then 2,400 shadow occluders |
| Sprite Swarm | - | **123,891 sprites** | 20,000 | 15.93 / 17.46 | 125 | CPU: animation, movement, sprite collection and sorting |
| Sprite Swarm | Y-sort | **72,436 sprites** | - | 16.08 / 17.17 | 74 | the Y-sort |
| Sprite Swarm | raw libGDX baseline | **961,596 sprites** | - | 16.54 / 18.66 | 963 | the batch (vertex upload) |
| Bullet Storm | ship collision | **263,100 bullets** | 10,000 | 14.15 / 17.17 | 267 | the bullet step and drawing |
| Particle Storm | - | **9,457 effects** (up to about 113,000 particles) | - | 10.23 / 18.91 | 9,197 | draw calls: one per effect (finding 2) |
| Everything, lit | balls, sleeping, ship collision | **27,316 objects** | - | 14.13 / 17.47 | 2,249 | the particles' draw calls, and the lit crates |
| ECS throughput | - | **385,000 entities** | - | 7.38 / 17.20 | 1 | the three systems' iteration (nothing drawn) |

Every target is met at least five times over. An earlier run with the GL profiler on (change note 2) gave 6,442
effects and 830,663 raw sprites: the profiler alone cost about a third of the particle boundary.

**API 23 emulator:** no boundary (change note 11).

**Findings:**
1. **Engine bug, fixed:** pooled particle effects were drawn 16 times too big after their first reuse.
   `Particles.spawn` called libGDX's `reset()`, which restores pixel size because the pool copies the prototype's
   world-unit scale onto every freed effect. Now `reset(false)`, with a regression test
   (`ParticlesTest.aReusedEffectKeepsItsWorldUnitSize`). Every demo with particles (the shooter's sparks) had it.
2. **Particles cost one draw call per effect:** additive effects set and reset the blend function per effect, which
   flushes the batch. Batching effects by blend mode (libGDX `ParticleEmitter.setCleansUpBlendFunction(false)` and one
   reset per layer) is the obvious follow-up; it would move Particle Storm and Everything most.
3. **The engine's sprite path costs about 8 times the bare batch** (124,000 against 962,000 sprites). Still six
   times the target, but the largest overhead measured; sorting and per-entity component lookups are the suspects for
   a profiling follow-up. Y-sort halves it again.
4. **Alternating textures break batching:** crates and balls in one z drew 163 calls for 300 bodies; one z per texture
   needs 2. Games should use atlases or group by z (a guide note).
5. **Box2D's step dominates Crate Drop**, as risk 2 expected: the uncapped 1 % low is the frames that carry a step.

## Change notes (implementation, 2026-11-30)
What differs from the sections above, and why:
1. **Results storage:** results are kept in the global save data (key `stress.results`, CSV lines), logged as CSV
   under the category `results`, listed on the Results screen and copied as a Markdown table. No separate
   `stress-results.csv` file: the save store is the only file access the engine allows (Lifecycle), and the log gives
   the same lines on desktop and in logcat.
2. **Draw calls** come from the world batch through a new public `Renderer.renderCallsLastFrame()` (it existed on the
   internal `GdxRenderer`, which demos may not use). It counts sprites, layer content and particles, not the UI or
   full-screen passes. libGDX's `GLProfiler` (texture binds, shader switches) is opt-in (G, or the GL button) and
   never on while ramping: it calls `glGetError` after every GL call, which distorts frame times, badly on Android.
3. **Ramp rule:** a staircase instead of a steady rate. It adds a step (the part's rate for 1.25 s, or 5 % of the
   count if more), holds 1.25 s so the last second of frames all ran at that count, then judges the budget. Three
   judgements over budget in a row end it. If the start count is already over budget (a slow device), it steps down
   by a quarter per judgement first. Reason: with a steady rate the 1-second window lags the count, and the boundary
   came out about 6 % too high in a test. Windows are 1 s, not 10 s; the boundary's resolution is one step.
4. **The HUD** shows fps, average, 1 % low and worst over 1 s, fixed, update and render phase times (the new
   `World.phaseNanos`), draw calls, heap, per-part numbers and options, refreshed four times a second. It does not
   show per-pass times or heap growth (the F3 overlay has the passes), nor "sprites drawn". The demo's dev builds
   show the "not representative" badge.
5. **No `stress.json`:** spawn rates and steps are constants in the parts; measuring runs take system properties
   (`stress.scene`, `stress.count`, `stress.options`, `stress.ramp`, `stress.exit`; intent extras on Android).
6. **Options as built:** Crate Drop: balls, sleeping (off = resting bodies get a tiny impulse; Box2D has no
   per-world switch in the engine). Sprite Swarm: Y-sort, spin and scale, five textures, a material (dissolve), raw
   libGDX. Bullet Storm: ship collision; More and Less add enemies (about 150 bullets alive each), patterns and fire
   rates are fixed. Particle Storm: dust as well. Everything combines the options of its parts (first five).
7. **Particle Storm counts effects** (each burst of `fx/hit.p` has up to 12 particles); it uses the shooter's effects.
8. **ECS throughput** uses its own three systems (move, bounce, pulse) on Transform, Drift and Pulse, not the ECS
   benchmark's classes (they live in the benchmark module).
9. **Engine changes beyond the approved phase timing:** the particle reuse fix (finding 1) and
   `Renderer.renderCallsLastFrame()` (note 2). Both small; listed for review.
10. **Smoke tests** run Crate Drop (1,000 bodies, real Box2D), the swarm's drift (1,000) and the ECS load (10,000)
    headless. Bullet Storm and Particle Storm need assets and GL, so they are covered by the runs on desktop and the
    emulator instead. The allocation test covers `FrameStats`; the HUD's text building reuses its buffers but has no
    test (it needs a GL context).
11. **API 23 emulator:** every scene runs in the release build (started, no crash, screenshots), but the emulator held
    only about 37 fps on 2026-11-30 even for the physics demo (56.6 fps when F-036 was measured), so no scene can hold
    60 fps there and no boundary exists to report. Phone numbers are needed from the developer (risk 1). Android also
    needed an R8 keep rule for Box2D's native callbacks.
