# 06 — 2D lighting

This chapter lights a game with Ember2D's lighting package, `ember.light` (F-031, ADR-023, tasks I-700 to I-740):
- ambient and directional light;
- point lights and spotlights;
- occluders that cast soft shadows;
- normal maps.

The example is the RPG demo's **cellar**: dark, lit by wall torches and the knight's lantern, with the pillars throwing
shadows. HD numbers come from the **lighting bench**, a dev scene in the same demo.

> Status: draft for the developer's review at the Phase 6 gate. Not approved yet.

## 1. How it works
Lighting is part of `ember-core`; there is nothing to add to the build. It costs nothing until a scene creates a
`Lighting`. Each frame:
1. **A render pass builds the lightmap**, a frame buffer the size of the view (`RenderPass`, I-700):
   - it is cleared to the ambient light, and the sun is added;
   - each shadowed light is added through a mask of its shadows (two draw calls, clipped to the light's bounds);
   - the other lights are added together in one draw call.
2. **The world is drawn as usual.**
3. **At the start of the composite layer**, the lightmap is multiplied over everything drawn so far. That layer, every
   layer after it, and the UI are not lit.

The pass runs after the camera is final, so lights and shadows never lag behind the world, even when the camera shakes.

## 2. Set up a scene
```java
// enter(): a layer for the lightmap, after everything that should be lit
context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT),
        new RenderLayer("lighting", SortMode.NONE));
SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
world.addSystem(sprites);

LightingSettings settings = new LightingSettings();   // MULTIPLY, lightmap at full resolution
Lighting lighting = new Lighting(world, context.renderer(), context.time(), settings);
lighting.environment().ambient.set(0.16f, 0.14f, 0.24f, 1f);   // a dark cellar
lighting.attach(sprites);

// exit()
lighting.dispose();
```
Register the components in your `ComponentSetup` if prefabs or Tiled objects carry them:
`LightingKit.register(registry)` (registers `Light` and `LightOccluder`). The RPG demo does, so the dev tools'
inspector edits lights live.

**Settings** (`LightingSettings`, validated when lighting is created):

| Field | Default | Meaning |
|---|---|---|
| `compositeLayer` | `"lighting"` | the render layer where the lightmap is applied |
| `mode` | `MULTIPLY` | `MULTIPLY_2X` lets lights brighten up to twice the art's colour (HD) |
| `lightmapScale` | 1 | 1, 0.5 or 0.25 of the world image; lower is softer and cheaper |
| `maxLights` | 256 | the highest `priority` first, then the nearest to the view's centre |
| `maxShadowedLights` | 32 | lights past this budget are drawn without shadows that frame |
| `bands` | 0 | quantise light levels for a stepped, retro look |
| `normalMaps` | false | §7 |
| `occluderGridCell` | 4 | cell size of the static occluder grid, world units |

`MULTIPLY` keeps pixel-art palettes exact: under full light a pixel is the art's own colour. With `MULTIPLY_2X`, a light
value of 1 is the art's own colour and values up to 2 brighten it, for bright highlights in HD games.

### From the scene file
A scene file can hold the lighting setup in `settings.lighting` (F-060). The editor writes it from Scene Settings
(chapter 08, §11b), and it shows the same picture in its Scene View. Every key is optional:
```json
"lighting": {
  "ambient": "#2a2840ff", "ambientIntensity": 1,
  "sun": { "enabled": false, "color": "#fff2d9ff", "intensity": 0.6, "angle": 225,
           "castShadows": true, "shadowLength": 1, "elevation": 0.6 },
  "normalMaps": true, "bands": 0, "mode": "MULTIPLY", "lightmapScale": 1,
  "compositeLayer": "lighting",
  "normalMapPairs": { "tex.crate": "tex.crate_n" }
}
```
The game still creates `Lighting` itself. `SceneLighting` turns the block into settings and applies the rest:
```java
LoadedScene loaded = new SceneLoader(context.assets(), context.prefabs(), r, context.audio(), context.time())
        .load(world, "scene.main", sprites);
SceneLightingData block = loaded.settings().lighting();          // null without a block
lighting = new Lighting(world, r, context.time(), SceneLighting.settings(block));
SceneLighting.apply(block, lighting, context.assets());           // ambient, sun, normal map pairs
lighting.normalMapsFromTilesets(loaded.map(), context.assets());  // the tilesets' normalMap property
lighting.attach(sprites);
```
A missing key keeps the `LightingSettings` / `LightingEnvironment` default. A bad value (an intensity outside 0..4,
a `lightmapScale` other than 1, 0.5 or 0.25, an unknown key, a normal map the manifest lacks) is reported when the
scene loads, like the other settings blocks. Render layers stay in code (`Renderer.setLayers`).

`demos/demo-lighting` is the sample: a cellar with three point lights, a spotlight that sweeps, box, circle and
polyline occluders, a tileset with a normal map and two normal map pairs. Run it with
`./gradlew :demos:demo-lighting:desktop:run`.

## 3. Ambient light and the sun
```java
LightingEnvironment env = lighting.environment();
env.ambient.set(0.3f, 0.3f, 0.45f, 1f);    // the universal light: what unlit places look like
env.ambientIntensity = 1f;
env.sun.enabled = true;                    // a directional light: adds over the whole view
env.sun.color.set(1f, 0.95f, 0.85f, 1f);
env.sun.intensity = 0.8f;
env.sun.angle = 300f;                      // the direction the light travels; shadows fall this way
env.sun.shadowLength = 1.5f;               // world units
env.sun.sourceSpread = 0.3f;               // soft edges

LightingEnvironment night = new LightingEnvironment();
night.ambient.set(0.08f, 0.08f, 0.16f, 1f);
env.transitionTo(night, 10f);              // fades on game time; the sun fades down and switches off
```
`env.enabled = false` turns lighting off with no cost beyond the check.

## 4. Lights
A `Light` is a component on any entity with a `Transform`:
```java
Light torch = world.add(entity, new Light());
torch.color.set(1f, 0.62f, 0.3f, 1f);
torch.radius = 5.5f;           // world units: the light reaches 0 here
torch.intensity = 1f;          // above 1 matters with MULTIPLY_2X
torch.falloff = 1f;            // 2+ for a tighter bright core
torch.sourceRadius = 0.15f;    // the width of the shadows' soft edges; 0 = hard
torch.offset.set(0f, 0.5f);    // turned with the entity's rotation

Light beam = world.add(player, new Light());
beam.type = LightType.SPOT;
beam.radius = 8f;
beam.innerAngle = 15f;         // full light inside
beam.outerAngle = 25f;         // fades to 0 here
beam.angle = aim.angle;        // or followRotation = true
```
**From a prefab:**
```json
"Light": { "type": "SPOT", "color": "ffd9a0", "radius": 7, "innerAngle": 18, "outerAngle": 28 }
```
**Light falloff:** `(1 - (d/r)²)²` raised to `falloff`. It is soft, reaches exactly 0 at the radius, and needs no
cut-off.

**Flicker:** change `intensity` every frame, as the cellar does. Changing `radius` works too, but is better kept for
slow changes.

**Priority and budgets:** `priority` keeps important lights (the cellar's lantern has 10) when there are more lights
than `maxLights`, or more shadowed lights than `maxShadowedLights`. Over-budget counts are in `lighting.stats()`.

## 5. Occluders and shadows
Shadows come from occluder **outlines**. A light's shadow starts behind the outline's edges that face away from it.
Lights and occluders share a layer mask, `Light.shadowLayers` matched against `LightOccluder.layers`.

**Static level geometry.** Add it once to `lighting.occluders()`. Two adapters do this:
```java
Occluders.fromTileGrid(lighting.occluders(), map.collision(), 1);      // merged outlines of solid tiles
Occluders.fromMapObjects(lighting.occluders(), map, "occluders", 1);    // rectangles, polygons, lines, ellipses
```
The cellar uses the first: its walls and four pillars become six outlines with 24 edges. Tiled objects may set
`occluderMode` (`BEHIND`/`FULL`) and `occluderLayers` in their properties.
Shadows from part of a tile (a thin pillar, a rock) come from an object layer read by `fromMapObjects`; see
`08-tilesets-and-autotile.md` §3.2. Shapes drawn per tile in Tiled with class `occluder` are added by
`Occluders.fromTileShapes(lighting.occluders(), map.shapes(), 1)` (F-067; §3.1 there).

**Entities.** A `LightOccluder` component, with shape `BOX`, `POLYGON`, `POLYLINE` or `CIRCLE`, relative to the
entity's position and rotation:
```java
LightOccluder o = world.add(crate, new LightOccluder());
o.box.set(-0.5f, 0f, 1f, 1f);
o.isStatic = false;            // moves: rebuilt every frame (static ones are indexed once)
world.addSystem(new OccludersFromColliders(world, 1 << CRATE_LAYER, 1));   // or derive them from colliders
```
**Where shadows start:** `OccluderMode.BEHIND` (default) starts the shadow behind the occluder, so its face stays lit.
Use it for walls, pillars and HD sprites. `FULL` also darkens the occluder's own area.

**Open lines** (`POLYLINE`) cast from both sides: fences, thin walls.

**Box2D bodies** (with the optional `ember-box2d` module): `OccludersFromRigidBodies` keeps an occluder matching each
body, turning with it:
```java
world.addSystem(new OccludersFromRigidBodies(world, ~0, 1));   // Box2D categories that cast, occluder layers
```
The platformer's Crates scene is lit this way: two lamps under the ceiling, crate shadows that tumble with the crates,
and a Lights item in its menu to compare.

**What doesn't block light:**
- sprites (add an occluder shaped like the sprite's footprint);
- a light inside a solid outline casts nothing from it, but a light inside a room (a hole in the outline) still does.

## 6. Pixel art and HD
| | Pixel art (the cellar) | HD (the bench) |
|---|---|---|
| Render mode | `PIXEL_PERFECT` | `SMOOTH` |
| `mode` | `MULTIPLY` | `MULTIPLY_2X` |
| `lightmapScale` | 1: light edges are pixelated like the art | 0.5: soft, a quarter of the pixels |
| `bands` | 0 or 4–6 for a stepped look | 0 |

## 7. Normal maps
With `settings.normalMaps = true`:
1. lighting redraws the lit layers into a normal buffer, swapping each texture for its normal map;
2. lights and the sun then shade each pixel by the direction they come from (N·L).

Normal maps attach **per texture**, with the same layout as the texture. A sprite sheet's normal map is a second sheet
drawn the same size, so animation frames pick up their normals with no per-sprite data.
```java
lighting.setNormalMap(assets, "tex.hero", "tex.hero_n");   // a sheet and its normal sheet
lighting.normalMapsFromTilesets(map, assets);               // tilesets with a "normalMap" property (an asset ID)
torch.height = 0.6f;                                        // lights higher above the surface light it more flatly
```
**Format:**
- tangent-space normals: red = x (right), green = y (**up**, the OpenGL convention), blue = z (towards the viewer);
- alpha = coverage, like the texture;
- use Nearest filtering for pixel art.

Rotated and flipped sprites are handled. Things drawn without a normal map are lit flatly.

**Limits:**
- Tiled's tile flip flags are not applied to tile normals.
- Bullets, particles and text are flat in the normal buffer.

## 8. Diagnostics and tuning
- **F3 overlay:** a fifth line shows lights drawn/total, shadowed lights, lightmap draw calls, the lightmap size and the
  pass time.
- **Dev tools → Lighting:**
  - every stat;
  - lighting on/off;
  - the ambient colour and intensity, the sun's intensity and angle;
  - drawing light radii and occluder outlines over the game (with F3 on).
- **`lighting.stats()`:** the same numbers, in code.
- **The bench:**
  ```
  JAVA_TOOL_OPTIONS="-Dbench.lighting=1 -Dbench.mode=stress" ./gradlew :demos:demo-rpg:desktop:run
  ```
  Modes: `stress` (64 lights, 32 shadowed, 5,000 occluder edges), `shadow`, `sun`, `normals`, `identity`, `profile`,
  `twox`. Add `-Dbench.hd=0` for 320×180 and `-Dbench.scale=50` for a half-size lightmap.

**Measured** (bench `stress`, 1920×1080):

| Where | Lighting pass | Frame |
|---|---|---|
| Desktop (RTX 4070) | 0.18 ms | 0.41 ms |
| API 23 emulator | 1.5 ms | 57 fps (display cap) |

A real phone has not been measured yet. Start HD games on Android at `lightmapScale` 0.5 and `maxShadowedLights` 16.

## 9. Android
- Every shader is GLSL ES 1.00, checked on the API 23 emulator: debug (the bench, normal maps) and release with R8 (the
  cellar).
- A test keeps the shaders free of GLSL ES reserved words. `packed`, which desktop accepts, broke the first emulator
  run.
- Frame buffers are RGBA8888.
- After a lost graphics context, libGDX rebuilds them, and the lightmap is redrawn every frame anyway.

## 10. Checklist
- [ ] A `lighting` render layer after the lit layers.
- [ ] `new Lighting(...)`, then `attach(sprites)`; `dispose()` in `exit()`.
- [ ] An ambient colour; a sun if outdoors.
- [ ] `Light` components; priorities for the lights that must never drop out.
- [ ] Occluders: `fromTileGrid` / `fromMapObjects` for the level, `LightOccluder` or `OccludersFromColliders` for things
      that move.
- [ ] `MULTIPLY` and lightmap scale 1 for pixel art; `MULTIPLY_2X` and scale 0.5 for HD.
- [ ] Check the F3 line and the Lighting panel; run the bench on your target hardware.
