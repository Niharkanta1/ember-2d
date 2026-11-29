# F-034 — Post-processing

- Status: Ready (approved by the developer 2026-11-29)
- Phase: 6 (pulled in by the physics platformer demo, F-036)
- Module / package: `ember-core` / `dev.ember2d.render.post`
- Depends on: F-004 (renderer and its world image), F-031 (lighting is composited before post-processing)
- Tasks: I-840

## Goal
Screen effects over the finished, lit world image, configured per scene, with the UI untouched:
- bloom;
- colour grading;
- vignette;
- god rays;
- chromatic aberration;
- film grain.

They should look right on pixel art (applied at the virtual resolution, so they stay pixelated) and on HD, and run on
OpenGL ES 2.0.

## Scope
- **`renderer.post()` returns `PostProcessing`,** an ordered chain of `PostEffect`s. Empty means no cost: no extra frame
  buffer and no extra pass.
- **Where it runs:** after the world pass (lighting already composited), before the UI.
- **Two stages per effect** (`PostStage`):
  - `WORLD`: on the world image at the virtual resolution. Pixel-art friendly; cheap.
  - `SCREEN`: after scaling to the window. Smooth: vignette, film grain, chromatic aberration on HD.
- **The world image:**
  - In the pixel-perfect modes the engine already draws the world into a frame buffer.
  - In `SMOOTH` mode the renderer draws the world into a frame buffer of the world's window area while the chain has
    effects, and straight to the screen when it is empty.
- **Ping-pong frame buffers** (two per stage and size) are made on first use and on resize; RGBA8888.
- **Built-in effects:**

  | Effect | Fields | Notes |
  |---|---|---|
  | `Bloom` | `threshold`, `intensity`, `radius`, `scale` (½ or ¼) | brightness threshold, two blur passes at reduced size, added back |
  | `ColorGrade` | `exposure`, `contrast`, `saturation`, `temperature`, `tint`, `lut` (texture ID, 256×16 strip, optional), `lutIntensity` | maths controls without a LUT; a LUT for authored looks |
  | `Vignette` | `intensity`, `radius`, `softness`, `color` | |
  | `GodRays` | `sourceX`, `sourceY` (world units, or follow a `Light` entity), `density`, `decay`, `weight`, `samples` (≤ 48), `threshold` | radial blur of bright pixels from the source; off-screen sources fade out |
  | `ChromaticAberration` | `amount` | split towards the edges |
  | `FilmGrain` | `amount`, `size` | animated on real time |

- **Fading:** every effect has `enabled` and an `amount` multiplier, so it can be faded (a hit flash of chromatic
  aberration, a darker grade underground) with the engine's tweens.
- **Custom effects:** implement `PostEffect` (a fragment shader over the input texture), or extend `ShaderEffect`
  (give a fragment shader and set uniforms).
- **Diagnostics:** the effects run and their time on the F3 passes line; a Post panel in the dev tools (toggle and
  tune).

## Non-goals
- Depth-based effects (depth of field, SSAO): there is no depth buffer in 2D.
- Temporal anti-aliasing, motion blur.
- Per-layer post-processing (a later candidate on the same chain).

## User-facing behaviour
- A scene adds `Bloom` and its lanterns glow; the UI does not.
- Pixel-art bloom stays pixelated (the `WORLD` stage at the virtual resolution).
- Turning every effect off restores the exact image and frame cost of no post-processing.

## API sketch
```java
package dev.ember2d.render.post;

@PublicApi public enum PostStage { WORLD, SCREEN }
@PublicApi public interface PostEffect extends Disposable {
    PostStage stage();
    boolean active();                                           // enabled and amount > 0
    void apply(PostContext context, Texture input, FrameBuffer output);
    default String name() { return getClass().getSimpleName(); }
}
@PublicApi public interface PostContext {                       // valid during apply
    Batch batch(); OrthographicCamera worldCamera(); int width(); int height(); float time();
    FrameBuffer scratch(int index, float scale);                // pooled scratch buffers for multi-pass effects
}
@PublicApi public abstract class ShaderEffect implements PostEffect {   // one full-screen shader pass
    protected ShaderEffect(PostStage stage, String fragmentSource);
    protected abstract void uniforms(ShaderProgram shader, PostContext context);
}
@PublicApi public final class PostProcessing {
    public <T extends PostEffect> T add(T effect);              // in order
    public void remove(PostEffect effect);
    public void clear();                                         // also disposes the effects
    public boolean enabled = true;
}
public final class Bloom extends ... { public float threshold = 0.75f, intensity = 1f, radius = 1f, scale = 0.25f;
    public boolean enabled = true; public float amount = 1f; }
// ColorGrade, Vignette, GodRays, ChromaticAberration, FilmGrain: fields as in the table
public interface Renderer { PostProcessing post(); }             // addition
```

## Data model
Effects are plain objects with public fields (tweenable). An optional `post` section in a scene sidecar JSON can
describe a chain (`{"type": "Bloom", "threshold": 0.8}`), parsed by `PostProcessing.fromJson`.

## Dependencies
`ember.render` (renderer, frame buffers), `ember.core` (time, tweens through public fields). No new third-party library.

## Lifecycle/resource ownership
- The chain's frame buffers are owned by the renderer and disposed with it. Shaders are owned by their effects
  (`clear()` disposes them).
- A scene should clear the chain in `exit()`; the engine clears it on scene change in dev mode with a warning.
- **Android context loss:** frame buffers are rebuilt by libGDX; nothing is cached across frames except bloom's scratch
  buffers, which are redrawn every frame.

## Error handling
- A custom shader that does not compile: dev mode throws with the effect's name and log; release logs once and disables
  the effect.
- An unknown LUT ID: `ColorGrade` runs without the LUT and warns once.

## Performance considerations
- **Each active effect is a full-screen pass** (bloom: about 4 small passes). At the `WORLD` stage on a 320×180 image
  the cost is tiny; at `SCREEN` on 1080p it is fill-rate bound.
- **Effects merged into one shader:** `ColorGrade`, `Vignette`, `ChromaticAberration` and `FilmGrain` at the same stage
  run in one combined pass ("uber" pass) when adjacent, so a typical chain is two or three passes.
- **The bench** (F-031's lighting bench) gains post modes, measured on desktop and the API 23 emulator.

## Worked example
```java
PostProcessing post = context.renderer().post();
Bloom bloom = post.add(new Bloom());
bloom.threshold = 0.7f;
post.add(new GodRays()).followLight(world, lampEntity);
ColorGrade grade = post.add(new ColorGrade());
grade.temperature = 0.2f;   // warm dusk
grade.saturation = 1.1f;
post.add(new Vignette()).intensity = 0.35f;
// exit(): post.clear();
```

## Acceptance criteria
1. With no effects, rendering is pixel-identical and no frame buffer is created (`SMOOTH` too).
2. Each built-in effect matches a reference screenshot within a tolerance; the `WORLD` stage stays pixelated.
3. The UI is never affected.
4. Adjacent grading effects run in one pass (draw calls counted).
5. Runs on the API 23 emulator, debug and release; shaders are GLSL ES 1.00 (reserved-word test as in F-031).

## Tests
- **Headless** (recording GL): the chain's order, stage split, ping-pong use, the merged pass, the empty chain doing
  nothing.
- **Screenshot tests** on desktop with pixel sampling for each effect.
- The shader reserved-word test.

## Change notes (I-840, 2026-11-29)
Implemented with these differences:
1. **Buffers:** effects draw into a `PostBuffer` (texture and size), not a libGDX `FrameBuffer`, so the chain can be
   tested headless.
   - `PostContext` draws with `begin(output, shader)`, `draw(texture)`, `drawAdditive(texture)` and `end()`, plus
     `scratch(index, scale)`.
2. **Grading effects** (`ColorGrade`, `Vignette`, `ChromaticAberration`, `FilmGrain`) extend `GradeEffect` and always
   run through one shared grading shader. Adjacent ones on a stage are one pass, with a fixed order inside the pass:
   aberration, grade, vignette, grain.
3. **Field changes:**
   - `ChromaticAberration.strength` and `FilmGrain.strength` (with `amount` as the shared multiplier);
   - `ColorGrade.lut` is a `Texture` the game loads (no asset IDs in `ember.render`);
   - `GodRays.follow(world, entity)` follows any entity's position.
4. **`Bloom` has `iterations`** (default 3, widening blur steps). The desktop bench showed one blur pass spread only
   about 25 px at 1080p.
5. **JSON:** `PostProcessing.addFromJson(array)` reads the built-ins without reflection; unknown types and fields are
   warned about. `find(type)` and `effects()` were added.
6. **Leftover effects:** when the last scene on the stack exits, the engine clears what it left in the chain, in dev
   and release alike (a warning in dev). Overlay scenes leave the chain alone.
7. **Checked on desktop with the RPG lighting bench** (`bench.post`):
   - With a neutral grade, the image is pixel-identical to no post-processing in `SMOOTH` and pixel-perfect, at both
     stages.
   - Greyscale gives R = G = B.
   - The vignette darkens the corners (19 against 153 in the centre) while the UI text stays 255.
   - Bloom, god rays and aberration change the image as expected.
8. **The emulator run** (GLES 2) is done with the physics demo in I-870.

## Risks/open questions
1. **Bloom from `threshold` vs from marked sprites (selective, like the wiki recipe):** this spec does threshold. A
   selective mode can feed a mask from a render pass later.
2. **God rays need the bright source to be visible in the image;** with lighting the source pixels are bright, which
   works.
