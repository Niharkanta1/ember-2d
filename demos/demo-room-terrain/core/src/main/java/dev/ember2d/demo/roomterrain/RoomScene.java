package dev.ember2d.demo.roomterrain;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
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
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.debug.ProcgenPanel;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.Locale;

/**
 * The seamless rooms demo (F-077): one room set stitched for a seed, either seamless (the stitcher reads each room's
 * {@code terrain} layer as cell kinds and paints the whole level in one pass, so walls join across seams and
 * corridors) or pasted (each room's own tiles, as before). "Seamless" and "Pasted" switch between them for the same
 * seed, so the seams can be compared; "New seed" makes another level. Two rooms of every level come from a room graph
 * ({@code gen:levelgen/cave_room/0} and {@code /1}); the pool room's water is a second tileset. Markers from the rooms
 * show as icons: points of interest as blue hearts, enemy spots as faint red coins (the slimes stand on some of them).
 */
final class RoomScene extends Scene {

    static final Log LOG = Log.get("room-terrain-demo");
    /** Generation work per frame, in milliseconds. */
    static final float BUDGET_MILLIS = 6f;
    /** Seeds per pipeline in the timing. */
    static final int TIMING_SEEDS = 20;

    private final int index;
    private final long seed;
    private final boolean timeAndExit;
    private Input input;
    private LevelGenerator generator;
    private GenerationJob job;
    private GeneratedLevel level;
    private Label status;
    private ProcgenPanel panel;

    RoomScene(int index, long seed, boolean timeAndExit) {
        this.index = index;
        this.seed = seed;
        this.timeAndExit = timeAndExit;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT));
        generator = Levels.generator(context.assets());
        job = generator.generateAsync(Levels.IDS[index], seed, null);
        panel = new ProcgenPanel(() -> level, () -> go(index, seed), () -> go(index, nextSeed()));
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
            int to = i;
            button(buttons, Levels.NAMES[i], () -> go(to, seed));
        }
        button(buttons, "New seed", () -> go(index, nextSeed()));
        button(buttons, "Time", this::time);
        ui.root().add(buttons).bottom().left();
    }

    private void button(Table table, String text, Runnable action) {
        TextButton b = new TextButton(text, ui().skin());
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        table.add(b).pad(1f).height(14f);
    }

    private long nextSeed() {
        return seed * 6364136223846793005L + 1442695040888963407L;
    }

    private void go(int to, long nextSeed) {
        context().scenes().replace(new RoomScene(to, nextSeed, false));
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
        if (job == null) {
            return;
        }
        try {
            if (job.work(BUDGET_MILLIS)) {
                level = job.result();
                job = null;
                show();
                if (timeAndExit) {
                    time();
                    Gdx.app.exit();
                }
            } else {
                status.setText(Levels.NAMES[index] + ": generating... " + Math.round(job.progress() * 100f) + "%");
            }
        } catch (LevelGenerationException e) {
            job = null;
            status.setText("No playable level for this seed: " + e.reason());
            LOG.warn(e.getMessage());
        }
    }

    /** Builds the map, draws it, spawns its objects, the start, exit and room markers, fits the camera. */
    private void show() {
        EngineContext context = context();
        World world = world();
        level.finish(context.renderer().pixelsPerUnit());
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
        float unit = map.worldWidth() / level.grid().width();   // world units per cell; markers are in cells
        int poi = 0;
        int spots = 0;
        for (PlacedObjects.PlacedObject m : level.markers()) {
            boolean isPoi = "poi".equals(m.type);
            int e = context.prefabs().spawn(world, isPoi ? "pickup/heart" : "pickup/coin", m.x * unit, m.y * unit);
            Sprite s = world.get(e, Sprite.class);
            if (isPoi) {
                s.tint.set(0.4f, 0.6f, 1f, 1f);
                poi++;
            } else {
                s.tint.set(1f, 0.3f, 0.3f, 0.45f);
                spots++;
            }
        }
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
        String line = Levels.NAMES[index] + "  seed " + ProcgenPanel.seedText(seed) + "  #"
                + Checksum.hex(level.checksum()).substring(0, 8) + "  markers " + poi + " poi, " + spots + " spots";
        status.setText(line);
        LOG.info(line + "  checksum " + Checksum.hex(level.checksum()));
    }

    /**
     * Times {@value #TIMING_SEEDS} seeds of each pipeline (blocking) and logs the mean time of the stitching step:
     * the difference is the cost of reading the terrain layers and painting the whole level once.
     */
    private void time() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Levels.IDS.length; i++) {
            long stitch = 0;
            long total = 0;
            for (long s = 0; s < TIMING_SEEDS; s++) {
                GeneratedLevel l = generator.generate(Levels.IDS[i], s, null);
                stitch += l.stepNanos(1);
                for (int k = 0; k < l.stepCount(); k++) {
                    total += l.stepNanos(k);
                }
            }
            String text = String.format(Locale.ROOT, "%s: rooms step %.2f ms, level %.2f ms (mean of %d seeds)",
                    Levels.NAMES[i], stitch / 1e6 / TIMING_SEEDS, total / 1e6 / TIMING_SEEDS, TIMING_SEEDS);
            LOG.info("Timing " + text);
            out.append(text).append('\n');
        }
        status.setText(out.toString().trim());
    }

    @Override
    protected void exit() {
        context().debug().removePanel(panel);
        if (level != null) {
            level.dispose();
        }
    }
}
