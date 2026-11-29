package dev.ember2d.demo.rpg.spike;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.core.Log;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.render.LayerContent;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import java.util.Random;

/** The S-05 spike bench (spikes/S-05-lighting.md), kept for reference; started by {@link SpikeBench}. */
public final class BenchScene extends Scene {

    private static final Log LOG = Log.get("spike");

    static int prop(String name, int def) {
        String v = System.getProperty("spike." + name);
        return v == null ? def : Integer.parseInt(v);
    }

    private final int lightCount = prop("lights", 64);
    private final int shadowed = prop("shadowed", 32);
    private final int boxCount = prop("boxes", 1250);
    private final int spriteCount = prop("sprites", 0);
    private final boolean normals = prop("normals", 0) == 1;
    private final float lightScale = prop("scale", 100) / 100f;
    private final boolean twoX = prop("twox", 1) == 1;
    private final boolean lit = prop("lit", 1) == 1;
    private SpikeLights lights;
    private SpikeLights.L[] ls;
    private final float[] baseX = new float[prop("lights", 64)];
    private final float[] baseY = new float[prop("lights", 64)];
    private float time;
    private Texture floor;
    private Texture white;
    private Texture spriteTex;
    private FrameBuffer normalFbo;
    private int frames;
    private float acc;
    private long buildSum, gpuSum, cpuSum, normalSum;
    private float viewW, viewH;

    @Override
    protected void enter(EngineContext context) {
        Renderer r = context.renderer();
        r.setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT),
                new RenderLayer("lighting", SortMode.NONE));
        World world = world();
        viewW = context.config().virtualWidth / r.pixelsPerUnit();
        viewH = context.config().virtualHeight / r.pixelsPerUnit();
        r.camera().position.set(viewW / 2f, viewH / 2f);
        floor = checker();
        white = solid();
        spriteTex = blob();
        Random rnd = new Random(5);
        // occluders over twice the view
        float[] boxes = new float[boxCount * 4];
        float unit = viewW / 20f;
        for (int i = 0; i < boxCount; i++) {
            boxes[i * 4] = rnd.nextFloat() * viewW * 2f - viewW / 2f;
            boxes[i * 4 + 1] = rnd.nextFloat() * viewH * 2f - viewH / 2f;
            boxes[i * 4 + 2] = unit * (0.15f + rnd.nextFloat() * 0.4f);
            boxes[i * 4 + 3] = unit * (0.15f + rnd.nextFloat() * 0.4f);
        }
        lights = new SpikeLights();
        lights.setBoxes(boxes, boxCount);
        lights.twoX = twoX;
        lights.scale = lightScale;
        lights.sync = prop("sync", 0) == 1;
        lights.scissor = prop("scissor", 1) == 1;
        ls = new SpikeLights.L[lightCount];
        for (int i = 0; i < lightCount; i++) {
            SpikeLights.L l = new SpikeLights.L();
            l.x = rnd.nextFloat() * viewW;
            l.y = rnd.nextFloat() * viewH;
            l.r = unit * (2f + rnd.nextFloat() * 3f);
            Color c = new Color().fromHsv(rnd.nextFloat() * 360f, 0.5f, 1f);
            l.cr = c.r; l.cg = c.g; l.cb = c.b;
            l.intensity = 0.8f + rnd.nextFloat() * 0.6f;
            l.spot = i % 4 == 3;
            l.inner = 20f;
            l.outer = 32f;
            l.shadows = i < shadowed;
            l.source = unit * 0.15f;
            ls[i] = l;
            baseX[i] = l.x;
            baseY[i] = l.y;
        }
        for (int i = 0; i < spriteCount; i++) {
            int e = world.create();
            world.add(e, new Transform()).teleport(rnd.nextFloat() * viewW, rnd.nextFloat() * viewH);
            Sprite s = world.add(e, new Sprite());
            s.region = new TextureRegion(spriteTex);
            s.layer = "world";
        }
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, r, context.assets(), context.time());
        float[] b = boxes;
        sprites.addLayerContent(new LayerContent() {
            @Override
            public void drawLayer(String layer, Batch batch) {
                if (layer.equals("floor")) {
                    batch.draw(floor, 0f, 0f, viewW, viewH, 0, 0, (int) (viewW * 16), (int) (viewH * 16), false, false);
                } else if (layer.equals("world")) {
                    batch.setColor(0.55f, 0.5f, 0.45f, 1f);
                    for (int i = 0; i < boxCount; i++) {
                        batch.draw(white, b[i * 4], b[i * 4 + 1], b[i * 4 + 2], b[i * 4 + 3]);
                    }
                    batch.setColor(Color.WHITE);
                }
            }
        });
        if (lit) {
            sprites.addLayerContent(lights);
        }
        world.addSystem(new EntitySystem(Phase.LATE, world.family(Transform.class)) {
            @Override
            protected void begin() {
                buildPass(context);
            }

            @Override
            protected void process(int e, float delta) {
            }
        });
        world.addSystem(sprites);
        LOG.info("GPU: " + Gdx.gl.glGetString(GL20.GL_RENDERER) + " / " + Gdx.gl.glGetString(GL20.GL_VERSION));
        LOG.info("bench: virtual " + context.config().virtualWidth + "x" + context.config().virtualHeight + " "
                + context.config().renderMode + ", lights " + lightCount + " (shadowed " + shadowed + "), boxes "
                + boxCount + " (" + boxCount * 4 + " segments), sprites " + spriteCount + ", normals " + normals
                + ", lightmap scale " + lightScale + ", 2x " + twoX + ", lit " + lit + ", scissor " + prop("scissor", 1));
    }

    private void buildPass(EngineContext context) {
        time += Gdx.graphics.getDeltaTime();
        for (int i = 0; i < ls.length; i++) {
            SpikeLights.L l = ls[i];
            l.x = baseX[i] + MathUtils.cos(time * 0.7f + i) * viewW / 20f;
            l.y = baseY[i] + MathUtils.sin(time * 0.5f + i * 1.3f) * viewW / 20f;
            l.angle = time * 40f + i * 30f;
        }
        int w = context.config().virtualWidth;
        int h = context.config().virtualHeight;
        if (lit) {
            lights.build(ls, ls.length, 0f, 0f, viewW, viewH, w, h);
            buildSum += lights.buildNanos;
            gpuSum += lights.gpuNanos;
            cpuSum += lights.buildCpu;
        }
        if (normals) {
            normalSum += normalPass(context, w, h);
        }
        frames++;
        acc += Gdx.graphics.getDeltaTime();
        if (acc >= 2f) {
            LOG.info(String.format("frame %.2f ms (%d fps) | lightmap total %.2f ms (cpu extrude %.2f, gpu+state %.2f) "
                    + "| normals %.2f ms | draws %d, quads %d, fins %d, segments %d", acc * 1000f / frames,
                    Math.round(frames / acc), buildSum / 1e6 / frames, cpuSum / 1e6 / frames, gpuSum / 1e6 / frames,
                    normalSum / 1e6 / frames, lights.drawCalls, lights.shadowQuads, lights.fins,
                    lights.segmentsTested));
            frames = 0;
            acc = 0f;
            buildSum = gpuSum = cpuSum = normalSum = 0;
        }
    }

    /** A second draw of every sprite into a normal buffer, as a normal-map pass would do. */
    private long normalPass(EngineContext context, int w, int h) {
        if (normalFbo == null) {
            normalFbo = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
        }
        Gdx.gl.glFinish();
        long t = System.nanoTime();
        Batch batch = context.renderer().batch();
        normalFbo.begin();
        Gdx.gl.glClearColor(0.5f, 0.5f, 1f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        batch.setProjectionMatrix(new Matrix4().setToOrtho2D(0f, 0f, viewW, viewH));
        batch.begin();
        for (int e : world().family(Sprite.class, Transform.class).entities().toArray()) {
            Transform tr = world().get(e, Transform.class);
            batch.draw(spriteTex, tr.position.x, tr.position.y, 1f, 1f);
        }
        batch.end();
        normalFbo.end();
        Gdx.gl.glFinish();
        return System.nanoTime() - t;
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

    private static Texture solid() {
        Pixmap p = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        p.setColor(Color.WHITE);
        p.fill();
        Texture t = new Texture(p);
        p.dispose();
        return t;
    }

    private static Texture blob() {
        Pixmap p = new Pixmap(16, 16, Pixmap.Format.RGBA8888);
        p.setColor(0.9f, 0.5f, 0.3f, 1f);
        p.fillCircle(8, 8, 7);
        Texture t = new Texture(p);
        p.dispose();
        return t;
    }

    @Override
    protected void exit() {
        lights.dispose();
        floor.dispose();
        white.dispose();
        spriteTex.dispose();
        if (normalFbo != null) {
            normalFbo.dispose();
        }
    }
}
