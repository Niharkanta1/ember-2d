# F-035 — Custom sprite materials

- Status: Ready (approved by the developer 2026-11-29)
- Phase: 6 (pulled in by the physics platformer demo, F-036)
- Module / package: `ember-core` / `dev.ember2d.render` (extends F-026's sprite materials)
- Depends on: F-004 (sprites, layers), F-026 (built-in material effects), F-008 (assets, hot reload), F-031 (render
  passes: reflections)
- Tasks: I-850

## Goal
Sprites and tile layers can use their own shaders for environment effects, data-driven, with live editing in dev runs:
- grass and leaves swaying in the wind;
- water surfaces that ripple and reflect;
- dissolving enemies;
- scrolling lava.

## Scope
- **`material` assets:** a JSON file naming a fragment shader (and optionally a vertex shader), the uniforms with their
  defaults, and texture slots:
  ```json
  { "version": 1, "fragment": "shaders/wind.frag", "vertex": "shaders/wind.vert",
    "uniforms": { "u_strength": 0.08, "u_speed": 1.5, "u_tint": [1, 1, 1, 1] }, "textures": { "u_noise": "tex.noise" } }
  ```
- **On sprites:**
  - `Sprite.materialId` (asset ID);
  - `Sprite.params`: per-sprite uniform overrides (floats, colours, vectors), so a hundred grass tufts share one
    material with different phases.
- **On tile layers:** a Tiled layer property `material` draws that layer with the material: wavy water tiles, flowing
  lava.
- **Shader conventions:** libGDX's batch attributes (`a_position`, `a_color`, `a_texCoord0`, `u_projTrans`,
  `u_texture`) plus engine uniforms:
  - `u_time` (game time; real time on request);
  - `u_worldPos` (the sprite's position, so effects vary across the world);
  - `u_texelSize`;
  - for reflections, `u_reflection`.
- **Built-in materials** (assets shipped in `ember-core`):

  | ID | Effect | Main uniforms |
  |---|---|---|
  | `material.wind` | vertices above the sprite's base sway; the base stays put | `u_strength`, `u_speed`, `u_phase` (per sprite) |
  | `material.dissolve` | noise-masked dissolve with a glowing edge | `u_progress`, `u_edgeColor`, `u_edgeWidth`, `u_noise` |
  | `material.scroll` | UV scrolling with optional wave distortion (lava, waterfalls) | `u_speedX`, `u_speedY`, `u_wave` |
  | `material.water` | surface ripples, tint, a reflection of the layers above (optional) | `u_tint`, `u_waveAmp`, `u_waveFreq`, `u_reflectivity` |

- **Water reflections:** `WaterReflection` is a render pass (F-031's hook). It redraws the layers before the water layer
  into a buffer mirrored about the water line (`SpriteRenderSystem.drawLayersBefore`); the water material samples it.
- **Batching:** sprites are drawn in their layer's sort order; a material change flushes the batch. Sprites with the
  same material and no per-sprite parameters batch together. A tip in the docs: put many material sprites on their own
  layer.
- **F-026 effects:** a sprite with a custom material ignores flash, outline and palette swap. The built-in materials
  include a `u_flash` uniform, so a hit flash still works on them.
- **Hot reload:** saving a shader or material file in a dev run recompiles it. A broken shader keeps the old one and
  shows the error in the dev tools.

## Non-goals
- A visual shader graph.
- Multi-pass materials (use a render pass).
- Lighting inside materials: lighting is the lightmap composite (F-031); materials draw before it and are lit like any
  sprite.

## User-facing behaviour
- Grass sways, each tuft slightly differently; the base never moves.
- The pond ripples and reflects the hero and the lamps above it.
- A defeated enemy dissolves with a glowing edge.
- Editing `wind.frag` in a dev run changes the grass immediately.

## API sketch
```java
package dev.ember2d.render;

public final class Sprite {   // additions
    public String materialId;                                    // null = the default sprite shader (and F-026 effects)
    public final MaterialParams params = new MaterialParams();
}
@PublicApi public final class MaterialParams {                   // per-sprite overrides, no allocation per frame
    public MaterialParams set(String uniform, float value);
    public MaterialParams set(String uniform, Color value);
    public MaterialParams set(String uniform, float x, float y);
    public void clear();
    public boolean isEmpty();
}
@PublicApi public final class Material {                         // a loaded material asset
    public String id();
    public ShaderProgram shader();
    public float defaultFloat(String uniform);
}
@PublicApi public final class WaterReflection implements RenderPass, Disposable {
    public WaterReflection(SpriteRenderSystem sprites, String waterLayer, float waterLineY, float scale);
}
```
Material assets load through the manifest (type `material`); `assetManifest` learns the type.

## Data model
- The material JSON as above, versioned.
- Uniform types: float, vec2/3/4 (arrays), colour (hex or array), texture (asset ID).
- Per-sprite params override by name.
- Prefabs and Tiled:
  ```json
  "Sprite": { "materialId": "material.wind", "params": { "u_phase": 0.3 } }
  ```

## Dependencies
`ember.render`, `ember.assets` (a material loader), libGDX `ShaderProgram`. Nothing new.

## Lifecycle/resource ownership
- Materials are assets: loaded with their group, unloaded with it, reloaded in dev.
- Shaders are rebuilt after an Android context loss (libGDX managed shaders).
- `WaterReflection` owns its frame buffer and is disposed by the scene.

## Error handling
- An unknown `materialId`: the sprite draws with the default shader; one warning per ID.
- A uniform in params that the shader lacks: ignored, one warning per material and uniform in dev mode.
- A shader compile error: dev mode throws on load with the file and log; hot reload keeps the old shader.

## Performance considerations
- Each material switch is a batch flush; uniform uploads happen only when values change (cached locations, from F-026's
  shader).
- `WaterReflection` is one redraw of the reflected layers at a chosen `scale` (½ by default).
- Measured in the bench: 500 swaying grass sprites, one reflecting pond.

## Worked example
```java
Sprite grass = world.add(tuft, new Sprite());
grass.regionId = "atlas.env/grass";
grass.materialId = "material.wind";
grass.params.set("u_phase", MathUtils.random());

sprites.addLayerContent(...);   // the pond: a tile layer with property material=material.water
WaterReflection reflection = new WaterReflection(sprites, "water", 3f, 0.5f);
context.renderer().addPass(reflection);
```

## Acceptance criteria
1. Each built-in material works on sprites and tile layers; parameters per sprite; hot reload in dev.
2. Batches stay merged for same-material sprites without params (draw calls counted).
3. Reflections mirror the right layers at the water line and move with the camera.
4. F-026 effects keep working on default-shader sprites; `u_flash` works on the built-in materials.
5. Runs on the API 23 emulator, debug and release; GLSL ES 1.00 (reserved-word test).

## Tests
- **Unit:** material parsing and validation, param overrides, batching flush counts (recording batch), reflection
  geometry.
- **Screenshot tests** for each built-in material.
- **Hot reload test** (dev assets).

## Change notes (I-850, 2026-11-29)
Implemented with these differences:
1. **Shaders are assets of a new type `shader`** (GLSL text), and materials are of type `material`.
   - A material JSON names its shaders by asset ID (`"fragment": "shader.wind.frag"`), not by path, so they
     hot-reload like any asset.
   - The manifest tool infers `*.material.json` as `material.<name>` and `.frag`/`.vert`/`.glsl` as
     `shader.<file>`.
2. **Built-in materials are compiled from engine code,** not shipped as asset files. They are reached through
   `renderer.materialLibrary()` (a new `Renderer` method): `MaterialLibrary.WIND`, `DISSOLVE`, `SCROLL` and
   `WATER`.
3. **Wind runs on the CPU.** The sprite's top vertices are moved, the shader stays the default, and swaying sprites
   batch together with per-sprite phases.
   - This replaces the `u_regionV` uniform of risk 1, which would have broken batching.
   - Custom shaders get `v_worldPos` from the material vertex shader, instead of a per-sprite `u_worldPos`, for the
     same reason.
4. **`WaterReflection` takes the renderer** (`new WaterReflection(renderer, sprites, waterLayer, waterLineY,
   scale)`). `waterLineY` is a public field, so the water can rise.
   - The water shader samples the reflection in screen space through `u_screen`, set by the renderer for each mode.
   - Reflections are drawn without lighting and without material effects.
5. **`material.scroll` needs a repeating texture** (its own image with Repeat wrap); atlas regions would show their
   neighbours. Dissolve uses procedural noise, so it needs no noise texture.
6. **Prefabs set `Sprite.params`** as an object of numbers, 1 to 4 numbers, or hex colours (a new `MaterialParams`
   field kind in `ember.data`).
7. **Errors:** a material whose shader fails at first load draws with the default shader (logged once). On a hot
   reload, the last good shader is kept. There is no dev-mode throw.
8. **Checked on desktop with the RPG bench** (`bench.materials=1`) in `SMOOTH` and pixel-perfect: swaying grass, a
   half-dissolved ball with a glowing edge, a waving strip, and water mirroring them at the line. The emulator run is
   with I-870.

## Risks/open questions
1. **Wind on atlas regions:** the shader needs the region's v-range to find the sprite's base; the engine passes it as
   `u_regionV` per sprite (a uniform change, which breaks batching for wind sprites in different regions). The spike
   checks the cost; per-vertex data via colour packing is the fallback.
