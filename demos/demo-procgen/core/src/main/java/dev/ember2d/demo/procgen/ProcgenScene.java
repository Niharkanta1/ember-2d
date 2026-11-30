package dev.ember2d.demo.procgen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.core.Log;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.GenerationJob;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.debug.ProcgenPanel;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * The procedural levels demo (F-040): four pipelines, each a level a seed makes, the same on every device.
 * <ul>
 *   <li><b>Dungeon</b>: prebuilt rooms stitched by a room graph with corridors, a treasure room, slimes and coins
 *       placed by rules, checked walkable;</li>
 *   <li><b>Cave</b>: a side-on cellular cave autotiled with a bitmask table, checked with the platformer's jump;</li>
 *   <li><b>Rooms</b>: a 4 x 4 grid of room templates on a path from top to bottom (Spelunky style), chance tiles;</li>
 *   <li><b>Town</b>: streets and blocks by wave function collapse from a small sample, joined up, painted.</li>
 * </ul>
 * The level is generated a few milliseconds per frame (the progress shows), built into a tile map, and its objects
 * spawned by the ordinary map spawner. "New seed" makes another; "Again" the same one (same checksum). A green coin
 * marks the start, a heart the exit. Each scene is rebuilt per level, so every level starts from a fresh world.
 */
final class ProcgenScene extends Scene {

    static final Log LOG = Log.get("procgen-demo");
    /** Generation work per frame, in milliseconds. */
    static final float BUDGET_MILLIS = 6f;

    private final int pipeline;
    private final long seed;
    private Input input;
    private LevelGenerator generator;
    private GenerationJob job;
    private GeneratedLevel level;
    private Label status;
    private ProcgenPanel panel;
    private final StringBuilder line = new StringBuilder();
    /** Time spent generating this level (every attempt), and in how many frames. */
    private long genNanos;
    private int genFrames;

    ProcgenScene() {
        this(0, 0x7F3A21C9L);
    }

    ProcgenScene(int pipeline, long seed) {
        this.pipeline = pipeline;
        this.seed = seed;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT));
        generator = Levels.generator(context.assets());
        job = generator.generateAsync(Levels.PIPELINES[pipeline], seed, null);
        panel = new ProcgenPanel(() -> level, () -> go(pipeline, seed), () -> go(pipeline, nextSeed()));
        context.debug().addPanel(panel);
        buildUi(context);
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        status = new Label("", ui.skin());
        ui.root().top().left().pad(4f);
        ui.root().add(status).expand().top().left().row();
        Table buttons = new Table();
        for (int i = 0; i < Levels.NAMES.length; i++) {
            int index = i;
            button(buttons, Levels.NAMES[i], () -> go(index, seed));
        }
        button(buttons, "New seed", () -> go(pipeline, nextSeed()));
        button(buttons, "Again", () -> go(pipeline, seed));
        button(buttons, "Time", this::time);
        ui.root().add(buttons).bottom().left();
    }

    private void button(Table table, String text, Runnable action) {
        TextButton b = new TextButton(text, ui().skin());
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                action.run();
            }
        });
        table.add(b).pad(1f).height(14f);
    }

    private long nextSeed() {
        return seed * 6364136223846793005L + 1442695040888963407L;
    }

    private void go(int index, long nextSeed) {
        context().scenes().replace(new ProcgenScene(index, nextSeed));
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
        if (job != null) {
            try {
                long start = System.nanoTime();
                boolean done = job.work(BUDGET_MILLIS);
                genNanos += System.nanoTime() - start;
                genFrames++;
                if (done) {
                    level = job.result();
                    job = null;
                    show();
                } else {
                    status.setText(Levels.NAMES[pipeline] + ": generating... " + Math.round(job.progress() * 100f)
                            + "%  attempt " + job.attempts());
                }
            } catch (LevelGenerationException e) {
                job = null;
                status.setText("No playable level for this seed: " + e.reason());
                LOG.warn(e.getMessage());
            }
        }
    }

    /** Builds the map, draws it, spawns its objects and the start and exit markers, fits the camera. */
    private void show() {
        EngineContext context = context();
        World world = world();
        float ppu = context.renderer().pixelsPerUnit();
        long buildStart = System.nanoTime();
        level.finish(ppu);
        long buildNanos = System.nanoTime() - buildStart;
        TileMap map = level.map();
        for (com.badlogic.gdx.maps.MapLayer layer : map.tiled().getLayers()) {
            if (layer.getProperties().get(TileMapRenderer.RENDER_LAYER) == null) {
                layer.getProperties().put(TileMapRenderer.RENDER_LAYER, "floor");   // tiles under the sprites
            }
        }
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TileMapRenderer(map, context.renderer(), context.time()).attachTo(sprites);
        new MapSpawner(context.prefabs()).spawn(world, map);
        Vector2 at = new Vector2();
        if (level.start(at) != null) {
            int e = context.prefabs().spawn(world, "pickup/coin", at.x, at.y);
            world.get(e, Sprite.class).tint.set(0.4f, 1f, 0.4f, 1f);
        }
        if (level.exit(at) != null) {
            context.prefabs().spawn(world, "pickup/heart", at.x, at.y);
        }
        var cam = context.renderer().camera();
        cam.position.set(map.worldWidth() / 2f, map.worldHeight() / 2f);
        cam.zoom = Math.max(1f, Math.max(map.worldWidth() / cam.viewSize.x, map.worldHeight() / cam.viewSize.y) * 1.08f);
        long total = 0;
        for (int i = 0; i < level.stepCount(); i++) {
            total += level.stepNanos(i);
        }
        line.setLength(0);
        line.append(Levels.NAMES[pipeline]).append("  seed ").append(ProcgenPanel.seedText(seed)).append("  attempts ")
                .append(level.attempts()).append("  ").append(Math.round(total / 100_000.0) / 10.0).append(" ms  #")
                .append(Checksum.hex(level.checksum()), 0, 8);
        status.setText(line);
        LOG.info(line.toString() + "  objects " + level.objects().size() + "  checksum "
                + Checksum.hex(level.checksum()) + String.format(java.util.Locale.ROOT,
                "  generated in %.1f ms over %d frames, map built in %.2f ms", genNanos / 1e6, genFrames,
                buildNanos / 1e6));
    }

    /** Times 20 seeds of every pipeline (blocking for a few seconds) and shows and logs the result. */
    private void time() {
        String result = Timing.run(generator, 20);
        status.setText(result.trim());
        for (String l : result.trim().split("\n")) {   // String.lines() is missing on Android 6
            LOG.info("Timing " + l);
        }
    }

    @Override
    protected void exit() {
        context().debug().removePanel(panel);
        if (level != null) {
            level.dispose();
        }
    }
}
