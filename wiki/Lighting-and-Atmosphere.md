# Lighting and Atmosphere

Package `ember.light` (`Lighting`, `LightingSettings`, `LightingEnvironment`, `DirectionalLight`, `Light`, `LightType`, `CompositeMode`, `LightOccluder`, `OccluderShape`, `OccluderMode`, `OccluderIndex`, `Occluders`, `OccludersFromColliders`, `LightingStats`, `LightingKit`). Spec F-031, ADR-023. The full walkthrough is the guide chapter `documents/guide/06-lighting.md`.

Ember2D lights 2D worlds, pixel art or HD:
- ambient (universal) light and a directional sun;
- point lights and spotlights;
- occluders that cast soft shadows;
- normal maps.

It costs nothing until a scene creates a `Lighting`. The second half of this page has **recipes** for atmosphere effects that are game code, not engine features: drifting mist, glow halos, selective bloom, and drop shadows of sprites. For bloom over the whole image, colour grading, a vignette or light shafts, the engine has [post-processing](Post-Processing).

| The RPG demo's cellar (pixel art) | Sun shadows (HD bench) |
|---|---|
| ![Torches, a lantern and pillar shadows in the cellar](images/lighting-cellar.png) | ![Sun shadows of blocks](images/lighting-sun.png) |

---

## 1. How it works
1. **A render pass builds a lightmap** every frame (see [Rendering and Camera → render passes](Rendering-and-Camera)):
   - it is cleared to the ambient light, and the sun is added;
   - each shadowed light is added through a mask of its shadows, scissored to the light's bounds (two draw calls);
   - all other lights are added in **one** draw call.
2. **In the world pass**, at the start of the **composite layer**, the lightmap is multiplied over everything drawn so far.
   - The composite layer, the layers after it and the UI are not lit.
   - Put glow and effects that should not be darkened after it.

## 2. Setting up
```java
context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT),
        new RenderLayer("lighting", SortMode.NONE));            // the lightmap is applied here

LightingSettings settings = new LightingSettings();
Lighting lighting = new Lighting(world, context.renderer(), context.time(), settings);
lighting.environment().ambient.set(0.16f, 0.14f, 0.24f, 1f);    // a dark cellar
lighting.attach(sprites);
// exit(): lighting.dispose();
```
`LightingKit.register(registry)` in your `ComponentSetup` registers `Light` and `LightOccluder` for prefabs and Tiled.

| Setting | Default | Meaning |
|---|---|---|
| `compositeLayer` | `"lighting"` | where the lightmap is applied |
| `mode` | `MULTIPLY` | `MULTIPLY_2X`: lights brighten up to twice the art's colour (HD) |
| `lightmapScale` | 1 | 1, 0.5 or 0.25 of the world image |
| `maxLights` / `maxShadowedLights` | 256 / 32 | budgets: higher `priority` first, then nearest the view's centre |
| `bands` | 0 | stepped light levels for a retro look |
| `normalMaps` | false | §6 |

**Pixel art:** `MULTIPLY`, scale 1. Light edges come out pixelated like the art, and fully lit pixels keep the palette.
**HD:** `MULTIPLY_2X`, scale 0.5.

## 3. Universal light and the sun
```java
LightingEnvironment env = lighting.environment();
env.ambient.set(0.3f, 0.3f, 0.45f, 1f);
env.sun.enabled = true;
env.sun.intensity = 0.8f;
env.sun.angle = 300f;          // the direction the light travels; shadows fall this way
env.sun.shadowLength = 1.5f;   // world units
env.sun.sourceSpread = 0.3f;   // soft edges
env.transitionTo(night, 10f);  // fades on game time: day to night, entering a cave
```

## 4. Point lights and spotlights
```java
Light torch = world.add(entity, new Light());
torch.color.set(1f, 0.62f, 0.3f, 1f);
torch.radius = 5.5f;           // world units
torch.intensity = 1f;
torch.sourceRadius = 0.15f;    // shadow softness; 0 = hard
torch.offset.set(0f, 0.5f);    // turns with the entity

Light flashlight = world.add(player, new Light());
flashlight.type = LightType.SPOT;
flashlight.radius = 8f;
flashlight.innerAngle = 15f;
flashlight.outerAngle = 25f;
flashlight.angle = aim.angle;  // or followRotation = true
```
```json
"Light": { "type": "SPOT", "color": "ffd9a0", "radius": 7, "innerAngle": 18, "outerAngle": 28 }
```
- **Falloff:** `(1 - (d/r)²)²`, raised to `falloff`.
- **Flicker:** change `intensity` every frame.
- **Never dropped by a budget:** give the light a high `priority` (the cellar's lantern has 10).

## 5. Light occluders
Shadows come from outlines. A light casts from the edges that face away from it, so a wall's face stays lit.
```java
Occluders.fromTileGrid(lighting.occluders(), map.collision(), 1);       // merged outlines of solid tiles
Occluders.fromMapObjects(lighting.occluders(), map, "occluders", 1);     // Tiled rectangles, polygons, lines, ellipses

LightOccluder o = world.add(pillar, new LightOccluder());                // BOX, POLYGON, POLYLINE or CIRCLE
o.box.set(-0.5f, 0f, 1f, 1f);
o.isStatic = true;                                                       // indexed once
world.addSystem(new OccludersFromColliders(world, 1 << CRATES, 1));     // occluders kept on colliders
```
- **`OccluderMode.BEHIND`** (default): the occluder itself is lit.
- **`FULL`:** darkens its own area too.
- **Masks:** `Light.shadowLayers` against `LightOccluder.layers`.
- **Sprites** are not occluders. Give a character a small occluder at its feet, or use the drop-shadow recipe below.
- **Box2D bodies** (optional `ember-box2d`): `world.addSystem(new OccludersFromRigidBodies(world, ~0, 1))` gives each body a matching occluder that turns with it. Static bodies are indexed once, and sensors cast nothing. See [Physics with Box2D](Physics-Box2D).

## 6. Normal maps
![Normal-mapped floor tiles and spheres](images/lighting-normals.png)

```java
settings.normalMaps = true;
lighting.setNormalMap(assets, "tex.hero", "tex.hero_n");   // same layout as the sheet: animation just works
lighting.normalMapsFromTilesets(map, assets);               // tileset property "normalMap" = a texture asset ID
torch.height = 0.6f;                                        // height above the surface
```
**Format:**
- tangent-space normals: red = x (right), green = y (up, OpenGL), blue = z (towards you);
- alpha = coverage;
- Nearest filtering for pixel art.

Rotated and flipped sprites are handled.

## 7. Diagnostics and performance
- **F3 overlay:** a lighting line (lights, shadowed lights, draw calls, lightmap size, time).
- **Dev tools → Lighting:** stats, ambient and sun controls, light radii and occluder outlines.
- **In code:** `lighting.stats()`.
- **Bench:** `-Dbench.lighting=1 -Dbench.mode=stress|shadow|sun|normals` on the RPG demo's desktop dev run.

| 1080p, 64 lights, 32 shadowed, 5,000 occluder edges | Lighting pass |
|---|---|
| Desktop, RTX 4070 | 0.18 ms |
| API 23 emulator | 1.5 ms (57 fps, display-capped) |

**Android:** GLSL ES 1.00 shaders, checked on the emulator in debug and release. A real phone has not been measured yet, so start HD games there at `lightmapScale` 0.5 and `maxShadowedLights` 16.

---

## 8. Atmosphere recipes (game code)
These effects are **not** part of the engine. They are small classes you copy into your game. Each was compiled and run together with engine lighting in the RPG demo's bench while this page was written (desktop, libGDX 1.14.2); none was run on Android.

![Mist, glow halos, bloom on glowing spheres, and drop shadows, with engine lighting](images/lighting-atmosphere.png)

**Layer order**, back to front:
```java
renderer.setLayers(floor, world, new RenderLayer("mist", SortMode.NONE),   // lit: darker in the dark
        new RenderLayer("lighting", SortMode.NONE),                          // the lightmap
        new RenderLayer("glow", SortMode.NONE));                             // halos and bloom: not darkened
```

| Effect | Class | Where |
|---|---|---|
| Drifting mist, smoke, cloud shadows | `Atmosphere.Mist`; call `update(delta)` each frame | layer content in `mist` |
| Soft glow around point lights | `Atmosphere.Halos` (reads engine `Light`s) | layer content in `glow` |
| Selective bloom of marked sprites | `BloomSystem` + `Emissive` component | system (`LATE`) and layer content in `glow` |
| Drop shadows of sprites (sun-like) | `Atmosphere.DropShadows` + `CastsShadow` component | layer content in `world` (drawn before its sprites) |

```java
Atmosphere.Mist mist = new Atmosphere.Mist(renderer, "mist");
sprites.addLayerContent(mist);
Atmosphere.Halos halos = new Atmosphere.Halos(world, "glow");
sprites.addLayerContent(halos);
BloomSystem bloom = new BloomSystem(world, renderer, "glow", 4);
world.addSystem(bloom);
sprites.addLayerContent(bloom);
sprites.addLayerContent(new Atmosphere.DropShadows(world, renderer, "world"));
world.add(coin, new Emissive());
world.add(knight, new Atmosphere.CastsShadow());
// exit(): mist.dispose(); halos.dispose(); bloom.dispose();
```
**Full-screen effects** (bloom of everything bright, colour grading, vignette, CRT) need the engine's world image, which is internal. A post-processing pass on the render-pass hook is a candidate for later.

### Atmosphere.java
```java
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.light.Light;
import dev.ember2d.light.LightType;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.render.LayerContent;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.Sprite;

/** Cheap atmosphere as layer content (wiki recipes): light halos, drifting mist and directional drop shadows. */
public final class Atmosphere {

    private Atmosphere() {
    }

    /** A soft white disc fading to transparent: for halos, glows and light cookies. */
    public static Texture radialTexture(int size) {
        Pixmap p = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        float r = size / 2f;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float d = (float) Math.sqrt((x + 0.5f - r) * (x + 0.5f - r) + (y + 0.5f - r) * (y + 0.5f - r)) / r;
                float a = Math.max(0f, 1f - d);
                p.setColor(1f, 1f, 1f, a * a);
                p.drawPixel(x, y);
            }
        }
        Texture t = new Texture(p);
        p.dispose();
        t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        return t;
    }

    /** Tileable blotchy noise (value noise, wrapped), for mist and clouds. */
    public static Texture noiseTexture(int size, int cells, long seed) {
        java.util.Random random = new java.util.Random(seed);
        float[][] grid = new float[cells][cells];
        for (float[] row : grid) {
            for (int i = 0; i < cells; i++) {
                row[i] = random.nextFloat();
            }
        }
        Pixmap p = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float gx = (float) x / size * cells;
                float gy = (float) y / size * cells;
                int x0 = (int) gx;
                int y0 = (int) gy;
                float fx = smooth(gx - x0);
                float fy = smooth(gy - y0);
                float top = MathUtils.lerp(grid[y0 % cells][x0 % cells], grid[y0 % cells][(x0 + 1) % cells], fx);
                float low = MathUtils.lerp(grid[(y0 + 1) % cells][x0 % cells], grid[(y0 + 1) % cells][(x0 + 1) % cells], fx);
                float v = MathUtils.lerp(top, low, fy);
                p.setColor(1f, 1f, 1f, v * v);
                p.drawPixel(x, y);
            }
        }
        Texture t = new Texture(p);
        p.dispose();
        t.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
        return t;
    }

    private static float smooth(float t) {
        return t * t * (3f - 2f * t);
    }

    /** A soft additive halo around every enabled point {@link Light} (the engine component): cheap glow, no frame buffer. */
    public static final class Halos implements LayerContent, Disposable {
        public float strength = 0.35f;
        public float size = 0.6f;   // fraction of the light's radius
        private final World world;
        private final Family lights;
        private final String layer;
        private final Texture disc = radialTexture(64);

        public Halos(World world, String layer) {
            this.world = world;
            this.layer = layer;
            this.lights = world.family(Light.class, Transform.class);
        }

        @Override
        public void drawLayer(String layerName, Batch batch) {
            if (!layer.equals(layerName) || lights.size() == 0) {
                return;
            }
            int src = batch.getBlendSrcFunc();
            int dst = batch.getBlendDstFunc();
            batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
            for (int i = 0; i < lights.size(); i++) {
                int e = lights.entities().get(i);
                Light l = world.get(e, Light.class);
                if (!l.enabled || l.type == LightType.SPOT) {
                    continue;
                }
                Transform t = world.get(e, Transform.class);
                float r = l.radius * size;
                batch.setColor(l.color.r, l.color.g, l.color.b, strength * Math.min(1f, l.intensity));
                batch.draw(disc, t.position.x + l.offset.x - r, t.position.y + l.offset.y - r, 2f * r, 2f * r);
            }
            batch.setColor(Color.WHITE);
            batch.setBlendFunction(src, dst);
        }

        @Override
        public void dispose() {
            disc.dispose();
        }
    }

    /** Two layers of noise drifting at different speeds across the view: mist, smoke or cloud shadows. */
    public static final class Mist implements LayerContent, Disposable {
        public final Color color = new Color(0.75f, 0.8f, 0.9f, 1f);
        public float opacity = 0.35f;
        /** World units per second. */
        public float windX = 0.3f;
        public float windY = 0.1f;
        /** World units one noise tile covers. */
        public float scale = 6f;
        private final Renderer renderer;
        private final String layer;
        private final Texture noise = noiseTexture(64, 8, 7L);
        private float time;

        public Mist(Renderer renderer, String layer) {
            this.renderer = renderer;
            this.layer = layer;
        }

        /** Call once a frame (the scene's {@code update}). */
        public void update(float delta) {
            time += delta;
        }

        @Override
        public void drawLayer(String layerName, Batch batch) {
            if (!layer.equals(layerName) || opacity <= 0f) {
                return;
            }
            float w = renderer.camera().viewWidth() + 2f;
            float h = renderer.camera().viewHeight() + 2f;
            float x = renderer.camera().position.x - w / 2f;
            float y = renderer.camera().position.y - h / 2f;
            drawSheet(batch, x, y, w, h, time * windX, time * windY, scale, opacity);
            drawSheet(batch, x, y, w, h, -time * windY * 0.7f, time * windX * 0.6f, scale * 0.6f, opacity * 0.6f);
            batch.setColor(Color.WHITE);
        }

        private void drawSheet(Batch batch, float x, float y, float w, float h, float driftX, float driftY,
                float tile, float alpha) {
            batch.setColor(color.r, color.g, color.b, alpha);
            // Texture coordinates follow the world, so the mist stays put while the camera moves.
            float u = (x - driftX) / tile;
            float v = (y - driftY) / tile;
            batch.draw(noise, x, y, w, h, u, v + h / tile, u + w / tile, v);
        }

        @Override
        public void dispose() {
            noise.dispose();
        }
    }

    /** Marks an entity whose sprite casts a directional (sun or moon) drop shadow. */
    public static final class CastsShadow {
        public float opacity = 0.35f;
    }

    /**
     * Directional shadows: each {@link CastsShadow} sprite drawn dark, offset away from the light and squashed. Add it
     * as content of the actors' layer; layer content draws before that layer's sprites, so shadows land under them.
     */
    public static final class DropShadows implements LayerContent {
        /** Direction the light comes from, degrees (0 right, 90 up); shadows fall the other way. */
        public float sunDegrees = 135f;
        /** Shadow offset length in world units. */
        public float length = 0.25f;
        private final World world;
        private final Renderer renderer;
        private final String layer;
        private final Family casters;

        public DropShadows(World world, Renderer renderer, String layer) {
            this.world = world;
            this.renderer = renderer;
            this.layer = layer;
            this.casters = world.family(CastsShadow.class, Sprite.class, Transform.class);
        }

        @Override
        public void drawLayer(String layerName, Batch batch) {
            if (!layer.equals(layerName)) {
                return;
            }
            float ppu = renderer.pixelsPerUnit();
            float dx = -MathUtils.cosDeg(sunDegrees) * length;
            float dy = -MathUtils.sinDeg(sunDegrees) * length;
            for (int i = 0; i < casters.size(); i++) {
                int e = casters.entities().get(i);
                Sprite s = world.get(e, Sprite.class);
                TextureRegion region = s.region;
                if (region == null || !s.visible) {
                    continue;
                }
                Transform t = world.get(e, Transform.class);
                float w = region.getRegionWidth() / ppu * Math.abs(t.scale.x);
                float h = region.getRegionHeight() / ppu * Math.abs(t.scale.y);
                float x = t.position.x - s.origin.x / ppu * Math.abs(t.scale.x) + dx;
                float y = t.position.y - s.origin.y / ppu * Math.abs(t.scale.y) + dy;
                batch.setColor(0f, 0f, 0f, world.get(e, CastsShadow.class).opacity);
                boolean flip = s.flipX != region.isFlipX();
                batch.draw(region.getTexture(), x, y, 0f, 0f, w, h * 0.6f, 1f, 1f, 0f, region.getRegionX(),
                        region.getRegionY(), region.getRegionWidth(), region.getRegionHeight(), flip, false);
            }
            batch.setColor(Color.WHITE);
        }
    }
}
```

### Emissive.java
```java
import com.badlogic.gdx.graphics.Color;

/** Makes an entity's sprite glow: it is drawn into the bloom buffer, blurred and added over the lit world. */
public final class Emissive {

    public final Color color = new Color(1f, 0.8f, 0.4f, 1f);
    /** How strong the glow is when added back. */
    public float strength = 1f;
}
```

### BloomSystem.java
```java
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.render.LayerContent;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.Sprite;

/**
 * Selective bloom as game code (wiki recipe): every {@link Emissive} sprite is drawn into a small buffer (a quarter of
 * the view's pixels), blurred twice (horizontal, then vertical, a 9-tap Gaussian in GLSL ES 1.00), and added over the
 * world with additive blending. Only what you mark glows, so it works without access to the engine's world image.
 */
public final class BloomSystem extends EntitySystem implements LayerContent, Disposable {

    private static final String VERTEX = """
            attribute vec4 a_position;
            attribute vec4 a_color;
            attribute vec2 a_texCoord0;
            uniform mat4 u_projTrans;
            varying vec4 v_color;
            varying vec2 v_uv;
            void main() {
                v_color = a_color;
                v_uv = a_texCoord0;
                gl_Position = u_projTrans * a_position;
            }
            """;
    private static final String BLUR = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying vec4 v_color;
            varying vec2 v_uv;
            uniform sampler2D u_texture;
            uniform vec2 u_step;
            void main() {
                vec4 c = texture2D(u_texture, v_uv) * 0.2270270;
                c += texture2D(u_texture, v_uv + u_step * 1.3846154) * 0.3162162;
                c += texture2D(u_texture, v_uv - u_step * 1.3846154) * 0.3162162;
                c += texture2D(u_texture, v_uv + u_step * 3.2307692) * 0.0702703;
                c += texture2D(u_texture, v_uv - u_step * 3.2307692) * 0.0702703;
                gl_FragColor = c * v_color;
            }
            """;

    /** Overall strength of the glow added back. */
    public float intensity = 1.2f;
    public boolean enabled = true;

    private final Renderer renderer;
    private final String layer;
    private final int divisor;
    private final ShaderProgram blur;
    private final Matrix4 projection = new Matrix4();
    private FrameBuffer a;
    private FrameBuffer b;
    private float left;
    private float bottom;
    private float width;
    private float height;
    private boolean drawn;

    /**
     * @param layer   the render layer the glow is added in (after the lightmap, so the glow is not darkened)
     * @param divisor buffer pixels per virtual pixel divisor: 4 = a quarter, soft and cheap
     */
    public BloomSystem(World world, Renderer renderer, String layer, int divisor) {
        super(Phase.LATE, world.family(Emissive.class, Sprite.class, Transform.class));
        this.renderer = renderer;
        this.layer = layer;
        this.divisor = Math.max(1, divisor);
        ShaderProgram.pedantic = false;
        blur = new ShaderProgram(VERTEX, BLUR);
        if (!blur.isCompiled()) {
            throw new IllegalStateException("Bloom blur shader: " + blur.getLog());
        }
    }

    @Override
    protected void begin() {
        drawn = false;
        float viewW = renderer.camera().viewWidth();
        float viewH = renderer.camera().viewHeight();
        if (!enabled || family().size() == 0 || viewW <= 0f) {
            return;
        }
        float step = divisor / renderer.pixelsPerUnit();
        float margin = 1f;
        left = MathUtils.floor((renderer.camera().position.x - viewW / 2f - margin) / step) * step;
        bottom = MathUtils.floor((renderer.camera().position.y - viewH / 2f - margin) / step) * step;
        int pw = MathUtils.ceil((viewW + 2f * margin) / step);
        int ph = MathUtils.ceil((viewH + 2f * margin) / step);
        width = pw * step;
        height = ph * step;
        if (a == null || a.getWidth() != pw || a.getHeight() != ph) {
            disposeBuffers();
            a = buffer(pw, ph);
            b = buffer(pw, ph);
        }
        a.begin();
        Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        Batch batch = renderer.batch();
        projection.setToOrtho2D(left, bottom, width, height);
        batch.setProjectionMatrix(projection);
        batch.begin();
        drawn = true;
    }

    @Override
    protected void process(int e, float delta) {
        if (!drawn) {
            return;
        }
        Sprite sprite = world().get(e, Sprite.class);
        TextureRegion region = sprite.region;
        if (region == null || !sprite.visible) {
            return;
        }
        Emissive glow = world().get(e, Emissive.class);
        Transform t = world().get(e, Transform.class);
        float ppu = renderer.pixelsPerUnit();
        Batch batch = renderer.batch();
        batch.setColor(glow.color.r, glow.color.g, glow.color.b, glow.strength);
        float sx = t.scale.x;
        float sy = t.scale.y;
        batch.draw(region, t.position.x - sprite.origin.x / ppu * sx, t.position.y - sprite.origin.y / ppu * sy,
                region.getRegionWidth() / ppu * sx, region.getRegionHeight() / ppu * sy);
    }

    @Override
    protected void end() {
        if (!drawn) {
            return;
        }
        Batch batch = renderer.batch();
        batch.setColor(Color.WHITE);
        batch.end();
        a.end();
        // Two blur passes: a -> b horizontally, b -> a vertically.
        projection.setToOrtho2D(0f, 0f, a.getWidth(), a.getHeight());
        batch.setProjectionMatrix(projection);
        batch.setShader(blur);
        pass(batch, a, b, 1f / a.getWidth(), 0f);
        pass(batch, b, a, 0f, 1f / a.getHeight());
        batch.setShader(null);
    }

    private void pass(Batch batch, FrameBuffer from, FrameBuffer to, float stepX, float stepY) {
        to.begin();
        Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        batch.begin();
        blur.setUniformf("u_step", stepX, stepY);
        Texture tex = from.getColorBufferTexture();
        batch.draw(tex, 0f, 0f, to.getWidth(), to.getHeight(), 0, 0, tex.getWidth(), tex.getHeight(), false, true);
        batch.end();
        to.end();
    }

    /** Adds the blurred glow over what is drawn so far. */
    @Override
    public void drawLayer(String layerName, Batch batch) {
        if (!layer.equals(layerName) || !enabled || a == null || !drawn) {
            return;
        }
        int src = batch.getBlendSrcFunc();
        int dst = batch.getBlendDstFunc();
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
        Texture tex = a.getColorBufferTexture();
        batch.setColor(1f, 1f, 1f, Math.min(1f, intensity));
        batch.draw(tex, left, bottom, width, height, 0, 0, tex.getWidth(), tex.getHeight(), false, true);
        if (intensity > 1f) {   // a second, weaker copy for a hotter glow
            batch.setColor(1f, 1f, 1f, intensity - 1f);
            batch.draw(tex, left, bottom, width, height, 0, 0, tex.getWidth(), tex.getHeight(), false, true);
        }
        batch.setColor(Color.WHITE);
        batch.setBlendFunction(src, dst);
    }

    private static FrameBuffer buffer(int w, int h) {
        FrameBuffer f = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
        f.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        return f;
    }

    private void disposeBuffers() {
        if (a != null) {
            a.dispose();
            b.dispose();
            a = null;
            b = null;
        }
    }

    @Override
    public void dispose() {
        disposeBuffers();
        blur.dispose();
    }
}
```

Positional sound and ambience for the same scenes are in [Audio → Positional sound and ambience](Audio).
