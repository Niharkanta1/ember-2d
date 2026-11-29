# Sprite Materials

Package `ember.render` (`Sprite` fields, `SpriteMaterials`) plus `HitFlash` in kit-common. Spec F-026. These are three common sprite effects that need no GLSL from you: a **hit flash**, a **1-pixel outline** and a **palette swap**.

![Hit flash: the boss turns white when hit (left) and normally (right)](images/material-hit-flash.png)

## 1. The fields
```java
sprite.flash = 1f;                       // 0..1: mix towards flashColor
sprite.flashColor.set(Color.WHITE);
sprite.outline.set(1f, 0.85f, 0.3f, 1f); // alpha 0 = no outline
sprite.paletteId = "tex.palette.red_slime";
boolean on = sprite.hasMaterial();
```
All of them are off by default. A sprite with none set draws exactly as before and keeps batching.

They can be set in prefabs like any sprite field:
```json
"Sprite": { "regionId": "atlas.shooter/slime", "origin": [8, 0], "z": 1, "paletteId": "tex.palette.red_slime" }
```

## 2. Hit flash with kit-common
```json
"HitFlash": { "seconds": 0.06 }
```
```java
world.addSystem(new HitFlashSystem(world, context.events()));   // UPDATE
```
On `Damaged`, the system sets the target's `Sprite.flash` to 1 with `HitFlash.color`, and back to 0 after `seconds` of game time. All of the shooter's enemies and its boss use it.

## 3. Outline
The outline colour is drawn on **fully transparent** pixels that touch an opaque pixel (alpha 0.5 or more). Semi-transparent pixels such as shadows keep their look.

Rules:
- **Margin:** the region needs a 1-pixel transparent margin where the outline should show, because the outline is drawn inside the sprite's quad.
- **Neighbours:** samples outside the region count as transparent, so atlas neighbours never bleed in.

The RPG demo outlines whatever the player can interact with:
```java
context.events().on(InteractionFocus.class, e -> {
    outline(focused, false);
    focused = e.target();
    outline(focused, true);
});

private void outline(int entity, boolean on) {
    Sprite sprite = entity == World.NONE || !world.isAlive(entity) ? null : world.get(entity, Sprite.class);
    if (sprite != null) {
        sprite.outline.set(1f, 0.85f, 0.3f, on ? 1f : 0f);
    }
}
```
![The focused elder gets a yellow outline](images/rpg-town-focus-outline.png)

## 4. Palette swap
A palette is a small texture asset, up to 16 × 2 pixels:
- **Row 0:** the source colours, exactly as they appear in the sheet.
- **Row 1:** the colours they become.
- Pixels of other colours are unchanged.

```json
{ "id": "tex.palette.red_slime", "path": "gfx/palette_red_slime.png", "type": "texture", "group": "global" }
```
The shooter's `make_assets.py` builds its palette from the slime's own colours and shifts them from green to red:
```python
for c in colours:                       # the sprite's distinct colours, black excluded
    h, s, v = colorsys.rgb_to_hsv(*[k / 255 for k in c])
    r, g, b = colorsys.hsv_to_rgb((h + 0.62) % 1.0, s, v)
    rows[0].append(c + (255,))
    rows[1].append((round(r * 255), round(g * 255), round(b * 255), 255))
```
![Red slimes are the green slime with a palette swap](images/shooter-palette-swap.png)

Rules:
- Colours match within 0.01 per channel, so use the sheet's exact colours.
- A palette wider than 16 pixels uses the first 16 and logs a warning.
- An unknown `paletteId` fails like any unknown asset ID.

## 5. How it works
- `SpriteRenderSystem` asks `renderer.materials()` (a `SpriteMaterials`) to `begin` before a sprite that has an effect and `end` after it.
- The built-in implementation (`render.internal.MaterialShader`) flushes the batch, switches to one GLSL ES 1.00 program, sets the uniforms for that sprite, draws it, flushes again and restores the default shader.
- The shader does, in order: the palette lookup, the outline test on the texture's own alpha, the tint, then the flash mix.
- The shader is compiled on first use. If it fails (an old driver), that is logged once and sprites draw without effects.
- Renderers without shaders return `SpriteMaterials.NONE`, which is also handy in tests.

## 6. Cost and limits
- Each sprite with an effect costs a batch flush. That's fine for dozens at a time. Don't put effects on every bullet. (Bullets are not sprites anyway; they draw in one pass.)
- Outlines are 1 pixel. For your own shaders see section 7; for whole-screen effects, [Post-Processing](Post-Processing).
- Checked on an API 23 emulator (GLES 2): flash, outline and palette all work. On desktop the shader was compiled into the build but not checked by hand.

## 7. Custom materials (F-035)
A sprite can draw with a material: a shader with its own values.
```json
"Sprite": { "regionId": "tex.props_grass", "origin": [8, 0], "materialId": "material.wind", "params": { "u_phase": 0.3 } }
```
```java
sprite.materialId = MaterialLibrary.DISSOLVE;
sprite.params.set("u_progress", 0.5f);
```
![Wind in the grass, a dissolving ball, a scrolling strip and water that mirrors them (bench)](images/materials-bench.png)

| ID | Effect | Values |
|---|---|---|
| `material.wind` | the top of the sprite sways, the base stays; done on the CPU, so a field of grass still batches | `u_strength`, `u_speed`, `u_phase` |
| `material.dissolve` | noise eats the sprite from 0 to 1, with a glowing edge | `u_progress`, `u_edgeColor`, `u_edgeWidth`, `u_noiseScale` |
| `material.scroll` | the texture scrolls and waves (lava, waterfalls); the texture must repeat (its own image, Repeat wrap) | `u_speedX`, `u_speedY`, `u_wave`, `u_waveFreq` |
| `material.water` | ripples and a tint; with a `WaterReflection`, mirrors what is above | `u_tint`, `u_waveAmp`, `u_waveFreq`, `u_reflectivity` |

- **Batching:** sprites with the same material and no `params` of their own draw together. A sprite with its own
  `params` (wind's do not count), or a `flash`, costs a flush.
- **F-026 effects:** with a material, outline and palette swap are off. `flash` still works on the built-in
  materials.
- **Tile layers:** the Tiled layer property `material` (for example `material.scroll`) draws a whole layer with it.
- **Reflections:** `WaterReflection` is a render pass that redraws the layers before the water layer, mirrored about
  `waterLineY`, for the water material to sample. Reflections show no lighting or material effects.
  ```java
  WaterReflection reflection = new WaterReflection(renderer, sprites, "water", waterTop, 0.5f);
  renderer.addPass(reflection);
  // exit(): renderer.removePass(reflection); reflection.dispose();
  ```

**Your own material** is a `material` asset naming `shader` assets by ID:
```json
{ "version": 1, "fragment": "shader.glow.frag", "vertex": "shader.glow.vert",
  "uniforms": { "u_strength": 0.5, "u_tint": "#ffcc88" }, "textures": { "u_noise": "tex.noise" } }
```
- **`assetManifest`** files `*.material.json` as `material.<name>` and `.frag`/`.vert`/`.glsl` as `shader.<file>`.
- **The default vertex shader** gives fragment shaders `v_texCoords`, `v_color` and `v_worldPos`. The engine sets
  `u_time`, `u_screen` (for screen-space effects) and `u_flash` when the shader has them.
- **Hot reload:** saving a shader in a dev run rebuilds the material. A shader that stops compiling keeps the last
  good one, and the error is logged.
- **Code access:** `renderer.materialLibrary().get(id)` returns the `Material`; `setTexture(id, uniform, texture)`
  binds extra textures.
