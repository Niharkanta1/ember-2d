# S-05 — Lighting: shadow technique and normal-buffer cost

- Time box: 2 days (used: about half a day)
- Phase: 6
- Related spec/ADR: F-031, ADR-023
- Spike code: kept in the RPG demo (moved from the branch `spike/s-05-lighting` on 2026-11-29 at the developer's request): `demos/demo-rpg/core/.../spike/SpikeLights.java` and `BenchScene.java`, started in desktop dev runs with `-Dspike.bench=1` (`SpikeBench`). The engine's own bench is `bench/LightingBenchScene.java` (`-Dbench.lighting=1`).
- Date: 2026-11-29

## Question
1. Are CPU-extruded, alpha-mask shadows with penumbra fins fast enough at 1080p and 320×180? The target was 32 shadowed lights and 5,000 occluder segments, on desktop and the API 23 emulator. Or does Ember2D need GPU polar shadow maps?
2. What does a normal-buffer pass cost, and can `SpriteRenderSystem` redraw a layer range with normal regions?

## Approach
A throwaway bench scene in the RPG demo, started with `-Dspike.bench=1` and `spike.*` properties (lights, shadowed, boxes, sprites, normals, scale, scissor, hd). It contains:
- a checker floor;
- random box occluders over twice the view (1,250 boxes = 5,000 segments);
- moving coloured lights, a quarter of them spotlights, and a given number shadowed.

The prototype follows F-031's design:
- a lightmap frame buffer cleared to the ambient light, composited `MULTIPLY_2X` in a render layer;
- all unshadowed lights in one `Mesh` draw with a light shader (GLSL ES 1.00);
- per shadowed light:
  1. alpha = 1 in its bounds;
  2. back edges extruded into shadow quads, and a fin at each silhouette vertex, multiplied into alpha;
  3. the light added with `(GL_DST_ALPHA, GL_ONE)`;
- a uniform grid over the static boxes.

**Timing:** `glFinish` before and after the lightmap pass (`sync`), so the pass time includes the GPU; the rendering is uncapped on desktop. The CPU extrusion time is measured separately.

**Desktop:** NVIDIA RTX 4070, OpenGL 4.6.
**Emulator:** API 23 x86_64. Its OpenGL ES 2.0 is translated to the host's RTX 4070, so it is display-capped at 60 fps.

## Finding
- **Answer 1: yes.** CPU-extruded alpha-mask shadows are fast enough; GPU polar shadow maps are not needed at these scales. This holds on one condition, the per-light scissor (below).
- **Answer 2:** cheap, and feasible with one change to `SpriteRenderSystem`.

**Evidence, desktop (RTX 4070).** "Edges tested" counts occluder edges checked against shadowed lights per frame; "build" is the lightmap pass including the GPU.

| Scene | Lightmap build | of which CPU extrusion | Frame |
|---|---|---|---|
| HD 1920×1080, unlit | 0 | 0 | 0.19 ms |
| HD, 64 lights, 0 shadowed | 0.26 ms (1 draw) | 0 | 0.47 ms |
| HD, 64 lights, 8 shadowed | 0.75 ms | 0.07 ms | 0.96 ms |
| HD, 64 lights, 32 shadowed (10k edges tested) | 1.84 ms, **0.87 ms with scissor** | 0.26 ms | 2.05 → 1.09 ms |
| HD, same, lightmap at ½ | 0.87 ms (no scissor) | 0.25 ms | 1.09 ms |
| HD, 256 lights, 32 shadowed | 2.30 ms (no scissor) | 0.27 ms | 2.5 ms |
| HD stress: 64 shadowed, 20k segments (75k edges tested) | 10.7 ms, **3.0 ms with scissor** | 2.1 ms | 10.9 → 3.3 ms |
| HD stress with scissor, lightmap at ½ | 2.7 ms | 2.1 ms | 3.0 ms |
| Pixel 320×180, 64 lights, 32 shadowed, scissor | 0.69 ms | 0.24 ms | 0.91 ms |
| HD, 2,000 sprites, 32 shadowed, scissor | 0.88 ms | 0.26 ms | 1.27 ms |
| Same plus a normal-buffer pass (every sprite drawn again into a 1080p buffer) | normal pass **0.12 ms** | — | 1.40 ms |

**Evidence, API 23 emulator** (64 lights, 32 shadowed, 5,000 segments, scissor). Shaders compiled and ran as GLSL ES 1.00 on an OpenGL ES 2.0 context, with no GL errors.

| Scene | Lightmap build | CPU extrusion | Frame |
|---|---|---|---|
| HD, sync | 10.4 ms | 1.8 ms | 17.5 ms (57 fps, display cap) |
| HD, no sync | 5.2 ms | 1.8 ms | 17.5 ms (57 fps) |
| Pixel 320×180, sync | 7.4 ms | 1.8 ms | 17.5 ms (57 fps) |

**Images:**
- Each light is blocked only by its own shadows.
- Boxes keep their lit faces (`BEHIND`, shadows start at back edges).
- Spotlight cones are correct, and the penumbra fins soften the outer side of each shadow.
- No banding was visible in the `MULTIPLY_2X` gradients at 1080p; this was looked at, not measured.

**Surprises:**
1. **Overdraw, not CPU, was the cost.** Shadow quads extruded far past the light and only clipped by the screen filled huge areas: 8.3 of the 10.7 ms in the stress case. A scissor rectangle around each shadowed light, plus extruding only 1.5 × the radius, cut the GPU part about 9× in the stress case.
2. **The emulator's cost per draw call is high.** Each shadowed light took three draws, plus state changes, and that dominated its 5 ms. The CPU extrusion on the emulator's Android runtime is about 7× slower than on the desktop JVM: 1.8 ms for 10,000 edges.
3. **For normal maps, `SpriteRenderSystem` sorts in the render phase, after passes run.** A normal pass that runs earlier would have to sort again. Moving bucketing and sorting into an early pass lets both the normal pass and the world pass share one sort.

## Consequences
Changes to F-031, made with this report:
- **Per-light scissor is required.** Each shadowed light's draws are scissored to its bounds in lightmap pixels, and shadows are extruded to 1.5 × the radius.
- **Step 1 becomes a scissored clear of the alpha channel** (`glColorMask(false, false, false, true)`, then `glClear`), which saves one draw per shadowed light. Each shadowed light then costs 2 draws.
- **Budgets:** the default `maxShadowedLights` stays at 32. **Android budgets will be set from a real phone**, because the emulator's numbers reflect the host GPU and the translation layer. This needs a device; it is part of I-740's acceptance.
- **Later, only if measurements on a phone ask for it:** cache shadow geometry for static lights over static occluders, and do the extrusion in a vertex shader. Not in the first version.
- **Normal maps (I-730):** `SpriteRenderSystem` sorts once in an early pass, shared by the normal-buffer pass and the world pass. The measured cost of the second draw is small (0.12 ms for 2,000 sprites at 1080p on desktop).
- **8-bit precision:** dithering stays an option in the light shader; no banding was seen.
- **No ADR change:** ADR-023's technique stands. GPU polar shadow maps are not needed.
