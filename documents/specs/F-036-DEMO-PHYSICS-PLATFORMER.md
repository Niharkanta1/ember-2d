# F-036 — Demo: physics platformer

- Status: Ready (approved by the developer 2026-11-29)
- Phase: demos (ADR-018)
- Module: `demos/demo-physics-platformer` (created with `./gradlew newGame`, F-027)
- Depends on: F-032 (Box2D motor), F-033 (joints, water, breakables), F-031 (lighting), F-034 (post-processing),
  F-035 (sprite materials), F-014 (particles), F-015 (platformer kit), F-029's audio patterns (positional sound)
- Tasks: I-860, I-870

## Goal
A short, polished physics platformer that shows Ember2D can make a good-looking HD-lit game, and proves F-031 to F-035
together on desktop and Android. It is also the measure for spike S-06: if the hero feels right here, the motor is done.

## Scope
**Three levels**, each a Tiled map with a scene sidecar (lighting, post chain, weather):

| Level | Mood | Physics | Looks |
|---|---|---|---|
| 1. Sunset Woods | warm dusk | crates to push and stack, a seesaw, a rope bridge, rolling logs, a one-way canopy | low sun with long tile shadows, wind-swayed grass and leaves (`material.wind`), bloom on fireflies, a warm grade, parallax |
| 2. Flooded Mine | dark, lantern-lit | water that floats crates and the hero (swim state), breakable boards, a rope swing, a piston elevator | the hero's lantern with shadows, swinging chain lamps, god rays through cracks, water ripples and reflections (`material.water`), dripping particles |
| 3. Night Storm | cold, windy | rolling barrels down slopes, a breakable bridge, a weighted lever door (prismatic joint), knockback from falling debris | rain and lightning (an environment flash), swinging lamps casting moving shadows, a cold grade with a vignette, chromatic aberration on hits |

**Hero:** run, jump (coyote time, buffer, variable height), wall jump, push, grab ropes, swim, climb ladders; health
with knockback; checkpoint respawn.

**Enemies:** two kinds from the art pack, on `CollisionMotor` (showing that mixed motors work); they can be crushed by
crates (a contact impulse above a threshold).

**Collectibles:** fruit (score) and a key per level; the level ends at a flag.

**Menus:** title, level select, pause, settings (volume, post-processing quality: off / low / high, lights on/off) and
input rebinding (from the shared kits).

**Audio:** music per level; positional sound for crates, water, lamps and rain (F-031-era audio patterns).

**Android:** touch controls (the existing on-screen pad), a quality preset by default (post-processing low).

**Art:**
- the developer's Pixel Adventure pack in `assets/platformer-pixel-adventure` (open question 1);
- normal maps for terrain and crates generated with the asset tools or drawn;
- licences recorded in the demo's `CREDITS.md`, as for Gold in Shadows.

## Non-goals
- More than three levels, bosses, a save system beyond the unlocked level and best score.
- A level editor (Tiled is the editor).

## User-facing behaviour
- Start the demo, pick Sunset Woods.
- Push a crate onto the seesaw to launch it, cross the swaying rope bridge, and reach the flag at dusk with the sun
  low.
- In the mine, the lantern lights the way, crates float, and a board breaks under a dropped crate.
- In the storm, lightning lights the whole level for a moment and barrels roll down at the hero.

## API sketch
No engine API. The demo's own code:
- **`PhysicsPlatformerGame`** (bootstrap);
- **`LevelScene`** (map, physics, motor, lighting, post chain and weather from the sidecar);
- **`LevelSidecar`** (JSON: ambient, sun, post effects, weather, music);
- **`HeroController`:** swim and rope states on top of the kit;
- **`Hazards`:** crush and debris;
- **`StormSystem`:** lightning flashes on the lighting environment;
- **menus** from the shared UI kit.

## Data model
- Levels: `maps/level1.tmx` and so on, plus `maps/level1.json` (the sidecar).
- Prefabs: hero, crate (small and heavy), barrel, plank, seesaw, bridge plank, chain link, lamp, water, board.
- Tiled properties carry joint anchors and `Buoyancy`/`Breakable` fields (F-033's data model).

## Dependencies
- The engine: `ember-core`, `ember-box2d`, `ember-desktop`, `ember-android`, `ember-devtools` (dev only).
- Kits: `kit-platformer`, `kit-platformer-box2d`, the shared kits (UI, input, audio).
- Nothing new from outside.

## Lifecycle/resource ownership
- Each level scene owns its physics world, lighting, post chain and passes, and disposes them on exit.
- Assets load per level group (F-008).

## Error handling
- As the engine: a missing sidecar uses defaults (no lights, no post) with a dev-mode warning.
- A broken map fails loading with the file and line (F-009).

## Performance considerations
**Budgets:**
- desktop: 60 fps at 1080p with post-processing high;
- API 23 emulator: 60 fps at 720p with post-processing low, in the busiest spot of each level (about 150 bodies, 12
  lights, 6 shadowed);
- a real phone is measured by the developer.

The bench numbers from S-06 set the per-level body and light counts.

**Measured 2026-11-29 (I-870):**
- **Desktop (RTX 4070):** Night Storm runs at about 178 fps with post-processing high. The worst frame after the
  first three seconds is 5.7–8.8 ms.
- **API 23 emulator** (host GPU, 1920x1080 window, virtual 320x180 pixel-perfect), a busy spot in each level, 20 s
  runs:
  - every level holds the emulator's frame cap of about 56.6 fps, debug and release, post-processing low and high;
  - the worst frame after start-up is about 20 ms (27 ms once in release);
  - the debug overlay shows the engine's work at 2.8–4.6 ms per frame (worst 6 ms) and post-processing at 7 passes,
    0.24–0.48 ms;
  - visible lights in those spots: 5 of 8 (woods), 3 of 7 with 3 shadowed (mine), 2 of 5 (storm). The levels use
    fewer lights than the budget's 12 and 6 shadowed.
- **Start-up:** each level's first three seconds include one hitch of about 170 ms (loading and shader compilation).
- **No errors:** no shader or GL errors on GLES 2, in debug or release (R8).
- **The physics bench** (S-06's measurement, kept as a scene): 200 bodies cost 0.47–0.70 ms per step on desktop
  with lighting.
- **A real phone** is still to be measured by the developer.

## Worked example
Not applicable (a demo). Its README walks through how Sunset Woods' sidecar, prefabs and Tiled properties build the
level.

## Acceptance criteria
1. All three levels can be completed with keyboard, pad and touch.
2. Each physics feature of F-033 appears at least once and behaves as specified; the hero meets F-032's feel targets.
3. Each built-in post effect and material appears at least once.
4. The budgets above are met; the emulator runs debug and release builds cleanly.
5. Settings switch post-processing quality and lights at run time.
6. `CREDITS.md` lists every asset and its licence.

## Tests
- **Smoke tests:** each level loads headless, and its prefabs and sidecar validate.
- **A scripted run of level 1** (input log) reaches the flag (catches physics regressions).
- **Screenshot checks** of one spot per level (manual review).

## Change notes (I-860, I-870, 2026-11-29)
Implemented with these differences:
1. **Credits** are in `core/assets/ART-CREDITS.txt`, as in the other demos, not in `CREDITS.md`.
2. **No scripted run of level 1.** `LevelSmokeTest` loads each level headless (its objects from the TMX through the
   real prefabs, the real physics, motor and rules) and checks that:
   - everything settles, the hero stands and joints hold;
   - the hero pushes the first crate;
   - the mine's light crates float at the surface;
   - the storm's spawner rolls spiked balls.

   Completing each level by hand (keyboard, pad, touch) is still to be done (acceptance 1).
3. **The key is a golden fruit;** the goal needs it in every level.
4. **Weather is a demo class** (`WeatherSystem`: rain streaks, cave drips, lightning flashes on the ambient light and
   the grade), not engine particles.
5. **No sun shadows, and no lamp shadows outdoors.** Shadows are drawn on the flat image, so a sun or an outdoor lamp
   cast shadows across the sky backdrop that matched no visible light. Only Flooded Mine keeps lamp shadows (the cave
   wall catches them).
   - Engine follow-up: let a layer receive light without shadows.
6. **No normal maps for terrain or crates** (optional in the scope).
7. **The S-06 physics bench is kept as a scene** (main menu Bench, or `-Dbench.physics=1`).
8. **Measuring options:**
   - `demo.level`, `demo.at`, `demo.fps` and `demo.post` (desktop `-D`, Android intent extras);
   - `FrameLog` logs frame times under the category `fps`.

## Risks/open questions
1. **Art:**
   - The Pixel Adventure pack (16 px, ready, already in `assets/`): pixel-art lighting looks good, as the RPG cellar
     shows.
   - HD art: shows "HD games with beautiful lighting" better, but none is available yet.

   Proposal: Pixel Adventure now, an HD scene later if art is found.
2. **A new demo vs extending `demo-platformer`:** the proposal is a new demo, so `demo-platformer` stays the simple,
   kinematic reference.
