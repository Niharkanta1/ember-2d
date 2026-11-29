package dev.ember2d.demo.rpg.bench;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.core.Log;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.light.CompositeMode;
import dev.ember2d.light.Light;
import dev.ember2d.light.LightOccluder;
import dev.ember2d.light.LightType;
import dev.ember2d.light.Lighting;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.light.LightingStats;
import dev.ember2d.render.LayerContent;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.WaterReflection;
import dev.ember2d.render.post.Bloom;
import dev.ember2d.render.post.ChromaticAberration;
import dev.ember2d.render.post.ColorGrade;
import dev.ember2d.render.post.FilmGrain;
import dev.ember2d.render.post.GodRays;
import dev.ember2d.render.post.GradeEffect;
import dev.ember2d.render.post.PostEffect;
import dev.ember2d.render.post.PostProcessing;
import dev.ember2d.render.post.PostStage;
import dev.ember2d.render.post.Vignette;
import java.util.Random;

/**
 * The lighting bench (F-031, I-740): a dev scene for checking and measuring lighting at HD or pixel resolution. Started
 * by {@link #install} when the system property {@code bench.lighting} is set (desktop dev runs, for example through
 * {@code JAVA_TOOL_OPTIONS}). Properties:
 * <ul>
 *   <li>{@code bench.hd} 1: 1920x1080 {@code SMOOTH}; 0: 320x180 pixel-perfect;</li>
 *   <li>{@code bench.mode}: {@code identity} (white ambient, no lights: the image must not change), {@code profile}
 *       (one point light on a white floor, ambient black: the falloff can be sampled), {@code twox} (a bright light
 *       with {@code MULTIPLY_2X}), {@code stress} (default: many moving lights);</li>
 *   <li>{@code bench.lights}, {@code bench.shadowed}, {@code bench.boxes}, {@code bench.scale} (percent),
 *       {@code bench.sprites}, {@code bench.normals};</li>
 *   <li>{@code bench.post} (F-034): post effects, comma-separated: {@code neutral} (a grade that changes nothing),
 *       {@code bloom}, {@code grade} (greyscale), {@code warm}, {@code vignette}, {@code rays} (from the first
 *       light), {@code ca}, {@code grain}; {@code bench.poststage} {@code WORLD} or {@code SCREEN} for all of them;</li>
 *   <li>{@code bench.materials} 1 (F-035): swaying grass, a half-dissolved ball, a scrolling strip and water with a
 *       reflection, in the lower part of the view.</li>
 * </ul>
 * Stats are logged every two seconds under the category {@code bench}.
 */
public final class LightingBenchScene extends Scene {

    private static final Log LOG = Log.get("bench");

    static String prop(String name, String def) {
        return System.getProperty("bench." + name, def);
    }

    static int prop(String name, int def) {
        return Integer.parseInt(prop(name, String.valueOf(def)));
    }

    /** Whether a bench was asked for; the game's config then starts it at the bench's resolution. */
    public static boolean requested() {
        return System.getProperty("bench.lighting") != null;
    }

    public static boolean hd() {
        return prop("hd", 1) == 1;
    }

    private final String mode = prop("mode", "stress");
    private Lighting lighting;
    private Texture floor;
    private Texture white;
    private BitmapFont font;
    private float viewW;
    private float viewH;
    private float time;
    private float acc;
    private int frames;
    private float buildSum;
    private int lightCount;
    private float[] baseX;
    private float[] baseY;
    private int[] lightEntities;
    private int lightEntityLast;
    private WaterReflection reflection;
    private Texture grass;
    private Texture floorNormals;
    private Texture ball;
    private Texture ballNormals;
    private final com.badlogic.gdx.utils.IntArray spinners = new com.badlogic.gdx.utils.IntArray();
    private final java.util.List<float[]> boxList = new java.util.ArrayList<>();

    @Override
    protected void enter(EngineContext context) {
        Renderer r = context.renderer();
        r.setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT),
                new RenderLayer("water", SortMode.NONE), new RenderLayer("lighting", SortMode.NONE));
        World world = world();
        viewW = context.config().virtualWidth / r.pixelsPerUnit();
        viewH = context.config().virtualHeight / r.pixelsPerUnit();
        r.camera().position.set(viewW / 2f, viewH / 2f);
        boolean plain = mode.equals("profile") || mode.equals("twox");
        floor = plain ? solid(mode.equals("twox") ? 0.5f : 1f) : checker();   // grey for 2x: it can brighten
        white = solid(1f);

        LightingSettings settings = new LightingSettings();
        settings.mode = mode.equals("twox") || mode.equals("stress") ? CompositeMode.MULTIPLY_2X : CompositeMode.MULTIPLY;
        settings.lightmapScale = prop("scale", 100) / 100f;
        settings.normalMaps = mode.equals("normals") || prop("normals", 0) == 1;
        lighting = new Lighting(world, r, context.time(), settings);
        switch (mode) {
            case "identity" -> lighting.environment().ambient.set(Color.WHITE);
            case "profile" -> {
                lighting.environment().ambient.set(Color.BLACK);
                addLight(world, viewW / 2f, viewH / 2f, viewH * 0.4f, Color.WHITE, 1f);
            }
            case "twox" -> {
                lighting.environment().ambient.set(Color.WHITE);   // light 1 = the art's own colour; the lamp adds up to 2
                addLight(world, viewW / 2f, viewH / 2f, viewH * 0.4f, Color.WHITE, 1f);
            }
            case "shadow" -> {
                lighting.environment().ambient.set(Color.BLACK);
                addLight(world, viewW * 0.3f, viewH / 2f, viewH * 0.8f, Color.WHITE, 1f);
                world.get(lightEntityLast, Light.class).castShadows = true;
                world.get(lightEntityLast, Light.class).sourceRadius = 0f;   // hard edges, to sample exactly
                box(world, viewW / 2f - 1f, viewH / 2f - 1f, 2f, 2f);
            }
            case "sun" -> {
                lighting.environment().ambient.set(0.25f, 0.27f, 0.4f, 1f);
                lighting.environment().sun.enabled = true;
                lighting.environment().sun.intensity = 0.8f;
                lighting.environment().sun.angle = 300f;
                lighting.environment().sun.shadowLength = viewW / 20f * 1.5f;
                lighting.environment().sun.sourceSpread = viewW / 20f * 0.3f;
                boxes(world, prop("boxes", 60));
            }
            case "normals" -> {
                lighting.environment().ambient.set(0.15f, 0.15f, 0.22f, 1f);
                addLight(world, viewW * 0.25f, viewH * 0.5f, viewH * 0.6f, new Color(1f, 0.85f, 0.6f, 1f), 1.2f);
                world.get(lightEntityLast, Light.class).height = viewW / 20f * 0.6f;
                spheres(world);
            }
            default -> stress(world);
        }
        String postList = prop("post", "");
        if (!postList.isEmpty()) {
            post(r.post(), postList, world);
        }

        SpriteRenderSystem sprites = new SpriteRenderSystem(world, r, context.assets(), context.time());
        sprites.addLayerContent(new LayerContent() {
            @Override
            public void drawLayer(String layer, Batch batch) {
                if (layer.equals("floor")) {
                    batch.draw(floor, 0f, 0f, viewW, viewH, 0, 0, Math.round(viewW * 16), Math.round(viewH * 16),
                            false, false);
                } else if (layer.equals("world")) {
                    batch.setColor(0.55f, 0.5f, 0.45f, 1f);
                    for (float[] b : boxList) {
                        batch.draw(white, b[0], b[1], b[2], b[3]);
                    }
                    batch.setColor(Color.WHITE);
                }
            }
        });
        world.addSystem(sprites);
        lighting.attach(sprites);
        if (prop("materials", 0) == 1) {
            materials(world, r, sprites);
        }
        if (settings.normalMaps) {
            floorNormals = bevelNormals();
            lighting.setNormalMap(floor, floorNormals);
            if (ballNormals != null) {
                lighting.setNormalMap(ball, ballNormals);
            }
        }
        font = new BitmapFont();
        Label label = new Label("UI is not lit", new Label.LabelStyle(font, Color.WHITE));
        ui().root().top().left().pad(8f).add(label);
        LOG.info("lighting bench: " + mode + ", " + context.config().virtualWidth + "x" + context.config().virtualHeight
                + " " + context.config().renderMode + ", " + lightCount + " lights, lightmap scale "
                + settings.lightmapScale + ", " + settings.mode);
    }

    /** F-035: one of each built-in material; water across the bottom fifth reflects what is above it. */
    private void materials(World world, Renderer r, SpriteRenderSystem sprites) {
        float unit = viewW / 20f;
        float ppu = r.pixelsPerUnit();
        grass = blade();
        for (int i = 0; i < 12; i++) {
            Sprite s = sprite(world, grass, viewW * (0.05f + i * 0.04f), viewH * 0.2f, unit * 0.5f, unit * 1.4f, ppu);
            s.materialId = MaterialLibrary.WIND;
            s.params.set("u_phase", i * 0.13f).set("u_strength", 0.15f);
        }
        Sprite ballSprite = sprite(world, solidCircle(), viewW * 0.62f, viewH * 0.22f, unit * 2f, unit * 2f, ppu);
        ballSprite.tint.set(0.9f, 0.3f, 0.3f, 1f);
        ballSprite.materialId = MaterialLibrary.DISSOLVE;
        ballSprite.params.set("u_progress", 0.5f);
        Sprite strip = sprite(world, floor, viewW * 0.75f, viewH * 0.21f, unit * 3f, unit * 1.5f, ppu);
        strip.tint.set(1f, 0.5f, 0.2f, 1f);
        strip.materialId = MaterialLibrary.SCROLL;
        Sprite water = sprite(world, white, 0f, 0f, viewW, viewH * 0.2f, ppu);
        water.layer = "water";
        water.tint.set(0.15f, 0.3f, 0.45f, 1f);
        water.materialId = MaterialLibrary.WATER;
        reflection = new WaterReflection(r, sprites, "water", viewH * 0.2f, 0.5f);
        r.addPass(reflection);
    }

    /** A sprite of a whole texture, bottom-left at (x, y), w x h world units. */
    private Sprite sprite(World world, Texture texture, float x, float y, float w, float h, float ppu) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        Sprite s = world.add(e, new Sprite());
        s.region = new com.badlogic.gdx.graphics.g2d.TextureRegion(texture);
        world.get(e, Transform.class).scale.set(w * ppu / texture.getWidth(), h * ppu / texture.getHeight());
        return s;
    }

    /** A green grass blade, wide at the base. */
    private static Texture blade() {
        Pixmap p = new Pixmap(16, 48, Pixmap.Format.RGBA8888);
        p.setColor(0f, 0f, 0f, 0f);
        p.fill();
        for (int y = 0; y < 48; y++) {
            float half = 7f * (y + 1) / 48f;
            p.setColor(0.25f + 0.3f * (1f - y / 48f), 0.75f - 0.2f * (y / 48f), 0.25f, 1f);
            p.drawLine(Math.round(8 - half), y, Math.round(8 + half), y);
        }
        Texture t = new Texture(p);
        p.dispose();
        return t;
    }

    /** The post effects named in {@code bench.post} (F-034). */
    private void post(PostProcessing post, String list, World world) {
        PostStage stage = PostStage.valueOf(prop("poststage", "WORLD"));
        for (String name : list.split(",")) {
            PostEffect effect = switch (name.trim()) {
                case "neutral" -> new ColorGrade();
                case "bloom" -> {
                    Bloom b = new Bloom();
                    b.threshold = 0.6f;
                    b.intensity = 1.5f;
                    b.radius = 1.5f;
                    yield b;
                }
                case "grade" -> {
                    ColorGrade g = new ColorGrade();
                    g.saturation = 0f;
                    yield g;
                }
                case "warm" -> {
                    ColorGrade g = new ColorGrade();
                    g.temperature = 1f;
                    g.contrast = 1.15f;
                    yield g;
                }
                case "vignette" -> {
                    Vignette v = new Vignette();
                    v.intensity = 0.9f;
                    yield v;
                }
                case "rays" -> {
                    GodRays g = new GodRays();
                    if (lightEntityLast != World.NONE) {
                        g.follow(world, lightEntityLast);
                    } else {
                        g.sourceX = viewW / 2f;
                        g.sourceY = viewH * 0.8f;
                    }
                    g.threshold = 0.5f;
                    g.weight = 0.08f;
                    yield g;
                }
                case "ca" -> {
                    ChromaticAberration c = new ChromaticAberration();
                    c.strength = 0.02f;
                    yield c;
                }
                case "grain" -> {
                    FilmGrain f = new FilmGrain();
                    f.strength = 0.15f;
                    yield f;
                }
                default -> throw new IllegalArgumentException("bench.post: unknown effect " + name);
            };
            if (effect instanceof GradeEffect g) {
                g.stage = stage;
            } else if (effect instanceof Bloom b) {
                b.stage = stage;
            }
            post.add(effect);
        }
        LOG.info("lighting bench post: " + list + " at " + stage);
    }

    /** Spheres with a sphere normal map, turning, to check that normals turn with the sprite. */
    private void spheres(World world) {
        ball = solidCircle();
        ballNormals = sphereNormals();
        float unit = viewW / 20f;
        for (int i = 0; i < 6; i++) {
            int e = world.create();
            world.add(e, new Transform()).teleport(viewW * (0.45f + i * 0.09f), viewH * (0.3f + (i % 2) * 0.4f));
            dev.ember2d.render.Sprite sprite = world.add(e, new dev.ember2d.render.Sprite());
            sprite.region = new com.badlogic.gdx.graphics.g2d.TextureRegion(ball);
            sprite.origin.set(32f, 32f);
            world.get(e, Transform.class).scale.set(unit * 16f / 64f * 2f, unit * 16f / 64f * 2f);
            spinners.add(e);
        }
    }

    private void stress(World world) {
        lighting.environment().ambient.set(0.12f, 0.12f, 0.2f, 1f);
        int n = prop("lights", 64);
        int shadowedLights = prop("shadowed", 32);
        boxes(world, prop("boxes", 1250));
        Random rnd = new Random(5);
        float unit = viewW / 20f;
        baseX = new float[n];
        baseY = new float[n];
        lightEntities = new int[n];
        for (int i = 0; i < n; i++) {
            Color c = new Color().fromHsv(rnd.nextFloat() * 360f, 0.5f, 1f);
            int e = addLight(world, rnd.nextFloat() * viewW, rnd.nextFloat() * viewH, unit * (1.5f + rnd.nextFloat() * 2f),
                    c, 0.5f + rnd.nextFloat() * 0.5f);
            Light l = world.get(e, Light.class);
            l.castShadows = i < shadowedLights;
            l.sourceRadius = unit * 0.15f;
            if (i % 4 == 3) {
                l.type = LightType.SPOT;
                l.innerAngle = 20f;
                l.outerAngle = 32f;
            }
            baseX[i] = world.get(e, Transform.class).position.x;
            baseY[i] = world.get(e, Transform.class).position.y;
            lightEntities[i] = e;
        }
    }

    private int addLight(World world, float x, float y, float radius, Color color, float intensity) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        Light l = world.add(e, new Light());
        l.radius = radius;
        l.color.set(color);
        l.intensity = intensity;
        l.castShadows = false;
        lightCount++;
        lightEntityLast = e;
        return e;
    }

    /** Random static boxes over twice the view, drawn as stone blocks, each a static occluder. */
    private void boxes(World world, int count) {
        Random rnd = new Random(11);
        float unit = viewW / 20f;
        for (int i = 0; i < count; i++) {
            box(world, rnd.nextFloat() * viewW * 2f - viewW / 2f, rnd.nextFloat() * viewH * 2f - viewH / 2f,
                    unit * (0.15f + rnd.nextFloat() * 0.4f), unit * (0.15f + rnd.nextFloat() * 0.4f));
        }
    }

    private void box(World world, float x, float y, float w, float h) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        LightOccluder o = world.add(e, new LightOccluder());
        o.box.set(0f, 0f, w, h);
        o.isStatic = true;
        boxList.add(new float[] {x, y, w, h});
    }

    @Override
    protected void update(float delta) {
        time += delta;
        for (int i = 0; i < spinners.size; i++) {
            Transform t = world().get(spinners.get(i), Transform.class);
            t.rotation = time * 30f + i * 60f;
        }
        if (lightEntities != null) {
            float unit = viewW / 20f;
            for (int i = 0; i < lightEntities.length; i++) {
                Transform t = world().get(lightEntities[i], Transform.class);
                t.position.set(baseX[i] + MathUtils.cos(time * 0.7f + i) * unit,
                        baseY[i] + MathUtils.sin(time * 0.5f + i * 1.3f) * unit);
                world().get(lightEntities[i], Light.class).angle = time * 40f + i * 30f;
            }
        }
        LightingStats s = lighting.stats();
        buildSum += s.buildMillis;
        frames++;
        acc += Gdx.graphics.getDeltaTime();
        if (acc >= 2f) {
            LOG.info(String.format("frame %.2f ms (%d fps) | lighting pass %.2f ms | lights %d visible %d drawn %d "
                    + "shadowed %d | draws %d | quads %d fins %d tested %d static %d | lightmap %dx%d",
                    acc * 1000f / frames, Math.round(frames / acc), buildSum / frames, s.lights, s.visible, s.drawn,
                    s.shadowed, s.drawCalls, s.shadowQuads, s.fins, s.segmentsTested, s.staticSegments,
                    s.lightmapWidth, s.lightmapHeight));
            acc = 0f;
            frames = 0;
            buildSum = 0f;
        }
    }

    private static Texture checker() {
        Pixmap p = new Pixmap(64, 64, Pixmap.Format.RGBA8888);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                boolean a = ((x / 16) + (y / 16)) % 2 == 0;
                p.setColor(a ? 0.75f : 0.6f, a ? 0.72f : 0.58f, a ? 0.68f : 0.55f, 1f);
                p.drawPixel(x, y);
            }
        }
        Texture t = new Texture(p);
        p.dispose();
        t.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
        return t;
    }

    /** Normals for the checker floor: each 16-pixel cell is a raised tile with 4-pixel bevels. */
    private static Texture bevelNormals() {
        Pixmap p = new Pixmap(64, 64, Pixmap.Format.RGBA8888);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int cx = x % 16;
                int cy = 15 - (y % 16);   // pixmap rows go down; normals use y up
                float nx = cx < 4 ? -0.7f : cx > 11 ? 0.7f : 0f;
                float ny = cy < 4 ? -0.7f : cy > 11 ? 0.7f : 0f;
                float nz = (float) Math.sqrt(Math.max(0.0, 1.0 - nx * nx - ny * ny));
                float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                p.setColor(nx / len * 0.5f + 0.5f, ny / len * 0.5f + 0.5f, nz / len * 0.5f + 0.5f, 1f);
                p.drawPixel(x, y);
            }
        }
        Texture t = new Texture(p);
        p.dispose();
        t.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
        return t;
    }

    private static Texture solidCircle() {
        Pixmap p = new Pixmap(64, 64, Pixmap.Format.RGBA8888);
        p.setColor(0.8f, 0.75f, 0.7f, 1f);
        p.fillCircle(32, 32, 30);
        Texture t = new Texture(p);
        p.dispose();
        return t;
    }

    /** A sphere's normals, with a notch on one side so turning is visible. */
    private static Texture sphereNormals() {
        Pixmap p = new Pixmap(64, 64, Pixmap.Format.RGBA8888);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                float nx = (x - 31.5f) / 30f;
                float ny = (31.5f - y) / 30f;
                float d = nx * nx + ny * ny;
                if (d > 1f) {
                    p.setColor(0.5f, 0.5f, 1f, 0f);
                } else {
                    float nz = (float) Math.sqrt(1f - d);
                    if (nx > 0.3f && Math.abs(ny) < 0.15f) {
                        nx = -nx;   // a notch facing the other way
                    }
                    p.setColor(nx * 0.5f + 0.5f, ny * 0.5f + 0.5f, nz * 0.5f + 0.5f, 1f);
                }
                p.drawPixel(x, y);
            }
        }
        Texture t = new Texture(p);
        p.dispose();
        return t;
    }

    private static Texture solid(float v) {
        Pixmap p = new Pixmap(4, 4, Pixmap.Format.RGBA8888);
        p.setColor(v, v, v, 1f);
        p.fill();
        Texture t = new Texture(p);
        p.dispose();
        t.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
        return t;
    }

    @Override
    protected void exit() {
        context().renderer().post().clear();
        if (reflection != null) {
            context().renderer().removePass(reflection);
            reflection.dispose();
        }
        if (grass != null) {
            grass.dispose();
        }
        lighting.dispose();
        floor.dispose();
        if (floorNormals != null) {
            floorNormals.dispose();
        }
        if (ball != null) {
            ball.dispose();
            ballNormals.dispose();
        }
        white.dispose();
        font.dispose();
    }
}
