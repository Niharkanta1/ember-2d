# F-031 — 2D lighting (`ember.light`)

- Status: Ready (approved by the developer 2026-11-29, after spike S-05); implemented I-700 to I-740 (2026-11-29), the Android phone budget still to be measured
- Phase: 6 (optional extras; the roadmap lists "Lighting")
- Module / package: `ember-core` / `dev.ember2d.light`, plus the render-pass hook in `dev.ember2d.render` (ADR-023)
- Depends on: F-004 (renderer, layers, camera), F-003 (ECS), F-006 (collision, tile grids), F-009 (tile maps), F-010 (component registry)
- Tasks: S-05, I-700, I-710, I-720, I-730, I-740, G-6 (lighting chapter)

## Goal
Any Ember2D game, pixel art or HD, can light its world with a few lines:
- an ambient (universal) light and a directional sun or moon;
- point lights and spotlights with soft falloff;
- occluders that cast soft shadows;
- masks that decide which lights are blocked by which occluders;
- later, normal-mapped sprites.

It should be fast enough for production: many lights, hundreds of occluders, on desktop and Android (OpenGL ES 2.0). It should cost nothing in games that don't use it, and give diagnostics to tune by.

## Scope
**Render passes (`ember.render`, I-700):**
- `Renderer.addPass(RenderPass)` / `removePass`: code that draws into its own frame buffers every frame.
- **When passes run:** after this frame's camera is final (follow, shake and pixel snapping applied) and before the world target is bound and the world pass begins.
- **What a pass gets:** a `RenderPassContext` with:
  - the engine's `Batch`, not begun;
  - this frame's world camera;
  - the visible world rectangle;
  - the size of the world image in pixels: the virtual size in the pixel-perfect modes, the window's world area in `SMOOTH`;
  - the render mode.
- **State restored after each pass:**
  - the screen frame buffer and viewport;
  - the default blend function, enabled blending;
  - no shader on the batch, a white batch colour, the batch ended.
- **Failures:**
  - in dev mode, an exception names the pass and stops the game;
  - in release, the error is logged once, the pass is disabled for the rest of the scene and the state is restored.
- Pass timings and failures are counted for diagnostics.

**Lighting (`ember.light`, I-710):**
- `Lighting` is the scene's lighting service. `new Lighting(world, renderer, time, settings)`, then `attach(sprites)`:
  - registers its render pass (lightmap build);
  - registers its layer content, which composites in the settings' `compositeLayer`.
- **What is lit:** every render layer *before* the composite layer. The composite layer and everything after it (glow, effects that should not be darkened) are unlit. The UI is never lit.
- **Lightmap:**
  - one RGBA8888 frame buffer, sized from the world image × `lightmapScale` (1, ½ or ¼);
  - anchored in world space, so it lines up when the camera moves;
  - cleared every frame to the ambient light;
  - `Nearest` filtering at scale 1 in the pixel-perfect modes (crisp pixel-art light), `Linear` otherwise.
- **Composite modes:**
  - `MULTIPLY`: world × light. At full light the art keeps its exact colours; recommended for palette pixel art.
  - `MULTIPLY_2X`: world × light × 2. The lightmap stores half the light value, so a light can brighten up to twice the art's colour. Bright highlights, recommended for HD.
- **Light types**, one `Light` component per entity:

  | Type | Fields | Shape |
  |---|---|---|
  | `POINT` | `radius`, `falloff` | `(1 - (d/r)²)²` windowed, then `^falloff` (1 = soft, 2+ = tight) |
  | `SPOT` | `radius`, `falloff`, `angle` (direction), `innerAngle`, `outerAngle` | as `POINT`, times a smoothstep between the outer and inner cone |

  Common fields:
  - `color`, `intensity` (0..4; values above 1 matter with `MULTIPLY_2X`);
  - `offset` (local), `followRotation` (adds the entity's rotation to `angle`);
  - `castShadows`, `sourceRadius` (penumbra size; 0 = hard shadows), `shadowLayers` (mask);
  - `priority` (for budgets), `enabled`.
- **Ambient and directional light**, in the environment (not entities):
  - `LightingEnvironment.ambient`, `ambientIntensity`, `enabled`;
  - `sun`: a directional light with `color`, `intensity`, `angle`, `shadowLength`, `castShadows`, `shadowLayers`, `sourceSpread` (softness), `enabled`. It adds a flat light over the view, and its shadows are occluders extruded along its direction by `shadowLength`: sun shadows in top-down games, long evening shadows;
  - `environment.transitionTo(target, seconds)` fades between environments: day to night, entering a cave. It runs on game time, so it stops when the game is paused.
- **Drawing lights:** all visible lights go into a single `Mesh`. Each vertex carries position, colour × intensity, light-space coordinates, cone and falloff parameters. One light shader (GLSL ES 1.00) draws them, so unshadowed lights take **one draw call** together.
- **Culling:** a light whose bounds miss the lightmap's world rectangle is skipped.
- **Budgets:**
  - `maxLights` (default 256): the highest priorities, then the nearest to the view centre;
  - `maxShadowedLights` (default 32): the others are drawn without shadows that frame.
- **Retro look:** `bands` (0 = smooth). Light levels are quantised in the shader for a stepped, pixel-art look.

**Occluders and shadows (I-720):**
- **`LightOccluder` component:**
  - `shape`: `BOX` (`box`), `POLYGON` (`points`, closed), `POLYLINE` (`points`, open), or `CIRCLE` (`radius`, approximated by 12 to 32 sides by size);
  - local to the entity's `Transform` (position and rotation); `layers` (mask); `enabled`;
  - `mode`: `BEHIND` (default) means the shadow starts behind the occluder and the occluder itself is lit, which suits wall faces and HD sprites. `FULL` means the occluder's own area is dark too;
  - `isStatic`: built once into the static index.
- **Occluder index:**
  - static occluders sit in a uniform grid of segments;
  - dynamic ones are collected each frame;
  - each light asks only for the segments within its radius whose layers match its `shadowLayers`.
- **Shadow technique** (per shadowed light, all into the lightmap, **scissored to the light's bounds** in lightmap pixels; S-05 found the scissor essential):
  1. clear the alpha channel to 1 (`glColorMask(false, false, false, true)`, then a scissored `glClear`);
  2. multiply alpha by each shadow quad (back edges extruded away from the light to 1.5 × its radius) and by soft penumbra fins at silhouette vertices (vertex alpha 0 to 1, width from `sourceRadius`);
  3. add the light with blend `(GL_DST_ALPHA, GL_ONE)`.

  That is two draws per shadowed light. It needs no stencil, no depth texture and no float texture. Unshadowed lights skip steps 1–2 and are drawn together in one call.
- **Adapters:**
  - `OccludersFromColliders(world, layerMask)`: a system that adds and keeps `LightOccluder` boxes in step with colliders on those layers. Colliders without `Actor` are treated as static;
  - `Occluders.fromTileGrid(grid, layers)`: merged outlines of solid tiles as static polylines (a contour trace, so a wall of 50 tiles is a few long segments);
  - `Occluders.fromMapObjects(map, layerName)`: rectangles and polygons drawn in Tiled.
- **Box2D (I-745, change request 2026-11-29):** `OccludersFromRigidBodies(world, categoryMask, occluderLayers)` in `ember-box2d` (the engine core may not depend on the optional module). It works like the collider adapter:
  - `BOX` bodies get `BOX` occluders, centred like Box2D's boxes;
  - `CIRCLE` bodies get `CIRCLE` occluders, or a polygon when the body has an offset;
  - `STATIC` bodies get static occluders;
  - sensors are skipped.
  Shadows turn with the bodies, because `Box2dSystem` writes each body's angle to the `Transform`.
- **Sprites:** sprites don't cast shadows automatically (non-goal). A game adds a `LightOccluder` shaped to the sprite's footprint.

**Normal maps (I-730; S-05 part 2: feasible, 0.12 ms for 2,000 sprites at 1080p on desktop):**
- **Normal maps attach per texture** (I-730, changed from per-sprite fields): `lighting.setNormalMap(texture, normalMap)`, `setNormalMap(assets, textureId, normalMapId)`, and `normalMapsFromTilesets(map, assets)` (tileset property `normalMap`). The normal map has the same layout as the texture (sheet, atlas page or tileset image), so animation frames and tiles pick up their normals with no per-sprite data.
- **The normal pass:** `SpriteRenderSystem.drawLayersBefore(layer, batch)` redraws the lit layers (layer content, then sprites in the world pass's order and positions, without material effects) into the normal buffer through a wrapping batch. The wrapper swaps each texture for its normal map and encodes rotation and flips; textures without one are drawn flat. The redraw sorts the sprites again (changed from a shared sort: no change to the world pass, and the cost is small: S-05 measured 0.12 ms for 2,000 sprites).
- **Limits:**
  - tile flips (Tiled's flip flags) are not applied to tile normals;
  - region-based draws (bullets, particles, text) are flat in the normal buffer.
- The light shader reads it for N·L. Lights get a `height` (z) field.
- **Format:** tangent-space normal maps, RGB = XYZ × 0.5 + 0.5, Y up (OpenGL convention), alpha = coverage, unfiltered for pixel art. The normal buffer stores x/y in red/green, the normal-mapped weight in blue, and coverage in alpha; z is rebuilt in the light shader.
- Off by default (`settings.normalMaps`). Sprites without a normal region use a flat normal.

**Diagnostics (I-740):**
- `LightingStats`, updated every frame:
  - lights: total, visible, drawn, shadowed, culled, over budget;
  - occluder segments tested, shadow quads, fins;
  - lightmap size, draw calls, CPU build time.
- F3 overlay lines.
- A dev-tools Lighting panel: stats, sliders for the ambient and the sun, light bounds and occluders drawn over the game, and lighting on or off.

**Data:** `LightingKit.register(registry)` registers `Light` and `LightOccluder`, so prefabs and Tiled overrides can set them:
```json
"Light": { "type": "SPOT", "color": "ffd9a0", "intensity": 1.2, "radius": 7, "innerAngle": 18, "outerAngle": 28, "castShadows": true, "sourceRadius": 0.3 }
"LightOccluder": { "shape": "BOX", "box": { "x": -0.5, "y": 0, "width": 1, "height": 1 } }
```

## Non-goals
- Area lights, light cookies (textures), static light caching, volumetric light, global illumination and 3D lighting. These are candidates after measurement.
- Shadows cast automatically from sprite alpha.
- Per-sprite opt-out inside a lit layer. Unlit things go in a layer after the composite.
- Several viewports with their own lighting. That waits for a viewport feature; `Lighting` takes the renderer's single view today.
- Post-processing (bloom, colour grading). It is a separate spec, using the same render-pass hook.
- ~~Box2D integration.~~ Added on the developer's request (2026-11-29, I-745): `OccludersFromRigidBodies` in `ember-box2d` (see Scope).

## User-facing behaviour
- A scene that creates no `Lighting` renders exactly as before: no pass, no frame buffer.
- With lighting attached:
  - layers before the composite layer are lit;
  - lights appear and disappear with their entities;
  - shadows follow moving occluders and lights in the same frame, with no lag;
  - the UI and layers after the composite are unaffected.
- `MULTIPLY` with white ambient light and no lights draws the world unchanged (an identity check used in tests).
- Turning `environment.enabled` off composites nothing and costs only the check.

## API sketch
```java
package dev.ember2d.render;

@PublicApi public interface RenderPass {
    /** Draws into the pass's own frame buffers; called once per frame before the world pass. */
    void render(RenderPassContext context);
    default String name() { return getClass().getSimpleName(); }
}

@PublicApi public interface RenderPassContext {
    Batch batch();                           // not begun; any projection; the renderer restores state afterwards
    OrthographicCamera worldCamera();        // this frame's, final (shake and snapping applied)
    Rectangle view(Rectangle out);           // visible world rectangle
    int imageWidth();  int imageHeight();    // world image size in pixels (virtual size or the window's world area)
    float pixelsPerUnit();
    RenderMode mode();
}

public interface Renderer {   // additions
    void addPass(RenderPass pass);           // in call order; no effect if already added
    void removePass(RenderPass pass);
}
```
```java
package dev.ember2d.light;

@PublicApi public final class Lighting implements Disposable {
    public Lighting(World world, Renderer renderer, Time time, LightingSettings settings);   // time: environment fades
    public void attach(SpriteRenderSystem sprites);   // pass + composite content; once
    public LightingEnvironment environment();
    public OccluderIndex occluders();
    public LightingStats stats();
    public void dispose();                            // frame buffers, mesh, shaders; detaches
}

@PublicApi public final class LightingSettings {
    public String compositeLayer = "lighting";
    public CompositeMode mode = CompositeMode.MULTIPLY;
    public float lightmapScale = 1f;                  // 1, 0.5, 0.25
    public int maxLights = 256;
    public int maxShadowedLights = 32;
    public int bands;                                 // 0 = smooth
    public boolean normalMaps;                        // I-730
    public float occluderGridCell = 4f;               // world units
    public void validate();
}

@PublicApi public enum CompositeMode { MULTIPLY, MULTIPLY_2X }

@PublicApi public final class LightingEnvironment {
    public boolean enabled = true;
    public final Color ambient = new Color(1f, 1f, 1f, 1f);
    public float ambientIntensity = 1f;
    public final DirectionalLight sun = new DirectionalLight();   // disabled by default
    public void set(LightingEnvironment other);
    public void transitionTo(LightingEnvironment target, float seconds);
    public boolean inTransition();
}

@PublicApi public final class DirectionalLight {
    public boolean enabled;
    public final Color color = new Color(1f, 0.95f, 0.85f, 1f);
    public float intensity = 0.6f;
    public float angle = 225f;          // the direction light travels, degrees
    public boolean castShadows = true;
    public float shadowLength = 1f;     // world units
    public float sourceSpread = 0.1f;   // softness
    public int shadowLayers = 1;
}

@PublicApi public enum LightType { POINT, SPOT }

@PublicApi public final class Light {   // component
    public LightType type = LightType.POINT;
    public final Color color = new Color(1f, 1f, 1f, 1f);
    public float intensity = 1f;
    public float radius = 4f;
    public float falloff = 1f;
    public float angle;                  // SPOT direction, degrees
    public float innerAngle = 20f, outerAngle = 30f;   // SPOT half angles
    public boolean followRotation;
    public final Vector2 offset = new Vector2();
    public boolean castShadows = true;
    public float sourceRadius = 0.2f;   // 0 = hard shadows
    public int shadowLayers = 1;
    public int priority;
    public float height = 1f;           // normal maps (I-730)
    public boolean enabled = true;
}

@PublicApi public enum OccluderShape { BOX, POLYGON, POLYLINE, CIRCLE }
@PublicApi public enum OccluderMode { BEHIND, FULL }

@PublicApi public final class LightOccluder {   // component
    public OccluderShape shape = OccluderShape.BOX;
    public final Rectangle box = new Rectangle(-0.5f, -0.5f, 1f, 1f);
    public float[] points;              // POLYGON / POLYLINE, local, x0,y0,x1,y1,...
    public float radius = 0.5f;         // CIRCLE
    public OccluderMode mode = OccluderMode.BEHIND;
    public int layers = 1;
    public boolean isStatic;
    public boolean enabled = true;
}

@PublicApi public final class Occluders {
    public static void fromTileGrid(OccluderIndex index, TileGrid grid, int layers);
    public static void fromMapObjects(OccluderIndex index, TileMap map, String layerName, int layers);
}
@PublicApi public final class OccludersFromColliders extends EntitySystem {   // LATE
    public OccludersFromColliders(World world, int colliderLayerMask, int occluderLayers);
}
@PublicApi public final class OccluderIndex {
    public int addStatic(float[] segments, int layers);   // returns a handle
    public void removeStatic(int handle);
    public int staticSegmentCount();
}
@PublicApi public final class LightingStats {   // read-only snapshot, updated per frame
    public int lights, visible, drawn, shadowed, culled, overBudget;
    public int segmentsTested, shadowQuads, fins, drawCalls;
    public int lightmapWidth, lightmapHeight;
    public float buildMillis;
}
@PublicApi public final class LightingKit { public static void register(ComponentRegistry registry); }
```

## Data model
- **Components:** `Light` and `LightOccluder` hold plain data, prefab- and Tiled-friendly through `ComponentRegistry`. Colours are hex strings or `{r,g,b,a}`; enums are names.
- **Runtime-only data** (shapes in world space, budget order, shadow geometry) lives in `ember.light.internal`, never in components.
- **`LightingEnvironment`** is plain data that can be saved by a game: for example, time of day in its save.

## Dependencies
- Engine packages: `ember.render`, `ember.camera`, `ember.ecs`, `ember.collision` (collider adapter), `ember.tilemap` (tile and map adapters), `ember.data` (kit registration), `ember.core` (`Time`, logging).
- libGDX: `FrameBuffer`, `Mesh`, `ShaderProgram`, `GL20`.
- No new third-party dependency.

## Lifecycle/resource ownership
- **`Lighting` owns:** the lightmap frame buffer, the light mesh, the light and shadow shaders, a 1×1 white texture and, with I-730, the normal buffer. All are created on the first frame, not in the constructor (so tests can create one headless), and resized when the world image size or `lightmapScale` changes.
- **Disposal:** `dispose()` detaches the pass and the layer content and frees everything. A scene calls it in `exit()`. In dev mode, a `Lighting` that was never disposed is reported when its scene exits.
- **Android context loss:** libGDX rebuilds the frame buffers and managed textures. Shaders are rebuilt on the next use. The lightmap's contents don't matter, because it is redrawn every frame.
- **Graphics thread:** all calls go on the render thread (the same rule as the rest of the engine). The occluder index can be changed from systems in any phase.

## Error handling
- `LightingSettings.validate()`: no composite layer by that name, a scale not in {1, ½, ¼}, or negative budgets throw `IllegalArgumentException` naming the field.
- **Shader compile failure:** throws with the shader's name and log in dev mode. In release it logs and disables lighting, so the world draws unlit rather than black.
- A `POLYGON` with fewer than 3 points, or a `POLYLINE` with fewer than 2, logs one warning per entity, and the occluder is ignored.
- Over budget: no error. Counted in `stats().overBudget`.
- **Render pass exceptions:** see Scope (dev mode: stop; release: log, disable, restore state).

## Performance considerations
- **No lighting, no cost:** the pass list is empty, so nothing runs.
- **Unshadowed lights:** one draw call in total. CPU work is building 4 vertices per light.
- **Shadowed lights:**
  - CPU: segments in range × silhouette test. Static segments come from the grid, so it doesn't scan the whole level. Shadow quads and fins go into one mesh per light.
  - GPU: two draws per shadowed light, scissored to the light's bounds (without the scissor, overdraw dominated: S-05).
  - `maxShadowedLights` caps the cost.
- **Fill rate:** the lightmap at ¼ scale is 1/16 of the pixels. HD games on phones should start at ½.
- **No steady-state allocation:** meshes and arrays grow to their peak and are reused. Light sorting for budgets uses a reused int array.
- **Measured in S-05** (`spikes/S-05-lighting.md`, RTX 4070, scissor on):
  - 64 lights with 32 shadowed at 1080p: 0.87 ms;
  - a stress case of 64 shadowed lights testing 75,000 edges: 3.0 ms, of which 2.1 ms is CPU extrusion;
  - pixel 320×180: 0.69 ms;
  - the normal-buffer pass: 0.12 ms for 2,000 sprites;
  - the API 23 emulator held 57 fps (display-capped).
- **Measured in I-740** (the RPG demo's lighting bench, `-Dbench.lighting=1`; 64 lights, 32 shadowed, 5,000 static occluder edges, 1920×1080):

  | Where | Lighting pass (CPU) | Frame | Draw calls |
  |---|---|---|---|
  | Desktop, RTX 4070 | 0.18 ms | 0.41 ms (2,440 fps, uncapped) | 65 |
  | API 23 emulator (host GPU through translation) | 1.5 ms | 17.6 ms (57 fps, display-capped) | 65 |

  Edges facing a light or out of its reach are not extruded, so far fewer shadow quads are made than in S-05 (about 1,800 instead of 5,100).
- **Budgets:**
  - **Desktop:** the defaults hold (`maxLights` 256, `maxShadowedLights` 32, lightmap scale 1).
  - **Android:** start HD games at `lightmapScale` 0.5 and `maxShadowedLights` 16 until a real phone is measured. The emulator's numbers are the host GPU's, so **the phone measurement is still open** (it needs a device: the developer).
- **Benchmarks** (the bench scene, modes `stress`, `shadow`, `sun`, `normals`, `identity`, `profile`, `twox`): 0, 16, 64 and 256 lights; 0, 8 and 32 shadowed; 0, 500 and 5,000 occluder segments; HD (1920×1080, `SMOOTH`) and pixel (320×180), desktop and the API 23 emulator. Report frame time, build time and draw calls. **Budgets are set from these numbers, not assumed** (REQ-PERF-012).

## Worked example
```java
// GoldGame-style scene, enter()
context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT),
        new RenderLayer("lighting", SortMode.NONE), new RenderLayer("glow", SortMode.NONE));
// in the game's ComponentSetup: LightingKit.register(registry);

LightingSettings settings = new LightingSettings();
settings.mode = CompositeMode.MULTIPLY_2X;      // HD: lights may brighten
settings.lightmapScale = 0.5f;
lighting = new Lighting(world, context.renderer(), context.time(), settings);
lighting.attach(sprites);
lighting.environment().ambient.set(0.12f, 0.12f, 0.2f, 1f);   // night
Occluders.fromTileGrid(lighting.occluders(), wallsGrid, 1);    // static walls
world.addSystem(new OccludersFromColliders(world, 1 << CRATES, 1));   // moving crates cast shadows

int lamp = prefabs.spawn(world, "props/lamp", 12f, 4f);        // prefab with "Light": {...}
Light torch = world.add(player, new Light());
torch.type = LightType.SPOT;  torch.radius = 8f;  torch.innerAngle = 15f;  torch.outerAngle = 25f;
torch.followRotation = false;
// update(): torch.angle = aim.angle;

// day to night over 10 s
LightingEnvironment night = new LightingEnvironment();
night.ambient.set(0.1f, 0.1f, 0.2f, 1f);
lighting.environment().transitionTo(night, 10f);

// exit()
lighting.dispose();
```

## Acceptance criteria
1. A scene without `Lighting` renders pixel-identically to before (the platformer, shooter, RPG, novel and Gold in Shadows demos, checked by screenshot comparison).
2. `MULTIPLY` with white ambient light and no lights is an identity composite (screenshot test).
3. Point lights and spotlights draw with the specified falloff and cone. Unshadowed lights take one draw call together (from `stats().drawCalls`).
4. Shadows:
   - box, polygon, polyline and circle occluders cast correct hard shadows (`sourceRadius` 0) and soft ones;
   - `BEHIND` lights the occluder's face, `FULL` doesn't;
   - `shadowLayers` and `layers` masks work;
   - moving occluders and lights have no frame of lag.
5. The directional light adds light and casts shadows of `shadowLength` in its direction.
6. `transitionTo` fades the environment on game time.
7. Budgets: the highest priorities win, the rest are dropped or drawn unshadowed, and both are counted.
8. Adapters: collider occluders follow their colliders. Tile outlines are merged (a straight wall of N tiles makes one segment per side).
9. **Render passes:**
   - passes see this frame's camera;
   - the GL state is restored after each pass;
   - a throwing pass is handled as specified in dev and release.
10. **Android:** the lighting bench runs on the API 23 emulator, debug and release (R8), without GL errors. Shaders compile as GLSL ES 1.00. The bench is also run on a real Android phone, and its numbers set the Android budgets.
11. Benchmarks are recorded and budgets written into this spec.
12. A demo uses it (see Risks/open questions), and the G-6 lighting chapter and wiki page are written from the delivered code.

## Tests
- **Unit (headless, no GL):**
  - silhouette and extrusion geometry for each shape;
  - penumbra fin placement;
  - `BEHIND` and `FULL`;
  - polyline ends;
  - occluder grid queries, static and dynamic;
  - tile outline merging (U shapes, holes, single tiles);
  - collider adapter sync;
  - budget selection;
  - environment transition maths;
  - settings validation;
  - the light vertex data (falloff and cone parameters).
- **Render pass ordering and state restore:** headless with a mocked `GL20` that records calls.
- **Screenshot tests** (desktop, dev run with timed screenshots and pixel sampling):
  - identity composite;
  - one point light's falloff profile sampled along a line;
  - a box's shadow edges;
  - `MULTIPLY_2X` brightening;
  - the UI is unlit.
- **Manual:** the lighting bench on the emulator; Android context loss (home, then back) with lighting on.

## Risks/open questions
1. **Which game pulls this in (ADR-018)?** Gold in Shadows should keep the original's look. The art packs in `assets/` are all pixel art, and an HD demo needs HD art. Options:
   - (a) you provide HD art;
   - (b) a lighting showcase scene with simple generated shapes and textures, enough for the bench and screenshots but not "beautiful";
   - (c) download a CC0 HD art pack (needs your approval);
   - (d) light the RPG demo's cellar (pixel art) as the first user, with HD validated by the bench.

   **Chosen by the developer (2026-11-29): (d).** The RPG demo's cellar is the first scene lit, and HD is proven by the `LightingBench` scene at 1920×1080.
2. **Spike S-05, done 2026-11-29: CPU extrusion is fast enough** (see `spikes/S-05-lighting.md`; per-light scissor required; a real phone is still needed to set the Android budgets, in I-740). The questions were:
   - **Part 1:** alpha-mask shadows with fins at 1080p and 320×180, 32 shadowed lights and 5,000 segments, on desktop and the API 23 emulator. Is CPU extrusion fast enough, or do we need GPU polar shadow maps?
   - **Part 2:** the normal-buffer pass. Its cost, and whether `SpriteRenderSystem` can redraw a layer range with normal regions without duplicating its sort.
3. **8-bit lightmap precision with `MULTIPLY_2X`:** 7 effective bits can band in slow gradients. S-05 saw no banding at 1080p (looked at, not measured). Optional dithering in the light shader stays available if a game shows it.
4. **`SMOOTH` mode with fractional scales:** the lightmap is sized from the world area in window pixels. Check for shimmer when the camera moves.
5. **Dev-tools panel scope:** stats and toggles are in this spec. Editing lights live in the inspector already works through the component registry.
