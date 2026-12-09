package dev.ember2d.demo.levelgraphs;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.core.Log;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.GenerationJob;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.debug.ProcgenPanel;
import dev.ember2d.kit.procgen.graph.GraphParam;
import dev.ember2d.kit.procgen.graph.LevelGraph;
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
 * The level graphs demo (F-072): three level graphs, each a level a seed makes, the same on every device.
 * <ul>
 *   <li><b>Dungeon (converted)</b>: demo-procgen's dungeon pipeline converted to a graph; the same levels;</li>
 *   <li><b>Flooded dungeon</b>: a room-graph dungeon and a cave branch merged where the dungeon has floor, the
 *       water painted after the merge, enemies placed on dry floor;</li>
 *   <li><b>Platformer</b>: a chain of room segments and a noise-hills branch merged around them, the exit the
 *       farthest spot a jump reaches.</li>
 * </ul>
 * The sliders are the graph's declared parameters; releasing one makes the level again with the new value. "New seed"
 * makes another level, "Again" the same one (same checksum). The Level panel (F3) lists the time of every node.
 */
final class GraphScene extends Scene {

    static final Log LOG = Log.get("level-graphs-demo");
    /** Generation work per frame, in milliseconds. */
    static final float BUDGET_MILLIS = 6f;

    private final int graphIndex;
    private final long seed;
    /** The parameter values set with the sliders, by graph and name; kept across levels. */
    private final ObjectMap<String, String> values;
    /** Runs the Time measurement once the level shows (scripted runs). */
    private final boolean timeOnShow;
    private Input input;
    private LevelGenerator generator;
    private LevelGraph graph;
    private GenerationJob job;
    private GeneratedLevel level;
    private Label status;
    private ProcgenPanel panel;
    private long genNanos;
    private int genFrames;

    GraphScene() {
        this(0, 0x7F3A21C9L, new ObjectMap<>(), false);
    }

    GraphScene(int graphIndex, long seed, ObjectMap<String, String> values, boolean timeOnShow) {
        this.graphIndex = graphIndex;
        this.seed = seed;
        this.values = values;
        this.timeOnShow = timeOnShow;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT));
        generator = Levels.generator(context.assets());
        graph = generator.graph(Levels.GRAPHS[graphIndex]);
        job = generator.generateAsync(Levels.GRAPHS[graphIndex], seed, params());
        panel = new ProcgenPanel(() -> level, () -> go(graphIndex, seed), () -> go(graphIndex, nextSeed()));
        context.debug().addPanel(panel);
        buildUi(context);
    }

    /** The slider values of this graph as generation parameters. */
    private GenParams params() {
        GenParams p = new GenParams();
        for (GraphParam param : graph.params()) {
            String v = values.get(key(param));
            if (v != null) {
                p.values.put(param.name(), v);
            }
        }
        return p;
    }

    private String key(GraphParam param) {
        return Levels.GRAPHS[graphIndex] + "/" + param.name();
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        status = new Label("", ui.skin());
        ui.root().top().left().pad(4f);
        ui.root().add(status).expand().top().left().row();
        Table sliders = new Table();
        for (GraphParam param : graph.params()) {
            if (param.type() == GraphParam.Type.INT || param.type() == GraphParam.Type.FLOAT) {
                slider(sliders, param);
            }
        }
        ui.root().add(sliders).left().row();
        Table buttons = new Table();
        for (int i = 0; i < Levels.NAMES.length; i++) {
            int index = i;
            button(buttons, Levels.NAMES[i], () -> go(index, seed));
        }
        button(buttons, "New seed", () -> go(graphIndex, nextSeed()));
        button(buttons, "Again", () -> go(graphIndex, seed));
        button(buttons, "Time", this::time);
        ui.root().add(buttons).bottom().left();
    }

    /** A slider over the parameter's range; releasing it makes the level again with the new value. */
    private void slider(Table table, GraphParam param) {
        boolean isInt = param.type() == GraphParam.Type.INT;
        float value = Float.parseFloat(values.get(key(param), param.defaultValue()));
        float min = param.min() != null ? param.min() : Math.min(0f, value);
        float max = param.max() != null ? param.max() : Math.max(1f, value * 2f);
        Slider s = new Slider(min, max, isInt ? 1f : (max - min) / 100f, false, ui().skin());
        s.setValue(value);
        Label text = new Label(text(param, s.getValue()), ui().skin());
        s.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                text.setText(text(param, s.getValue()));
                if (!s.isDragging()) {
                    values.put(key(param), isInt ? Integer.toString(Math.round(s.getValue()))
                            : String.format(Locale.ROOT, "%.3f", s.getValue()));
                    go(graphIndex, seed);
                }
            }
        });
        table.add(text).left().width(150f).padRight(4f);
        table.add(s).width(120f).height(10f).padBottom(2f).row();
    }

    private static String text(GraphParam param, float value) {
        return param.type() == GraphParam.Type.INT ? param.name() + " " + Math.round(value)
                : String.format(Locale.ROOT, "%s %.2f", param.name(), value);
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

    private void go(int index, long nextSeed) {
        context().scenes().replace(new GraphScene(index, nextSeed, values, false));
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
                    if (timeOnShow) {
                        time();
                    }
                } else {
                    status.setText(Levels.NAMES[graphIndex] + ": generating... " + Math.round(job.progress() * 100f)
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
        String line = Levels.NAMES[graphIndex] + "  seed " + ProcgenPanel.seedText(seed) + "  attempts "
                + level.attempts() + "  " + Math.round(total / 100_000.0) / 10.0 + " ms  #"
                + Checksum.hex(level.checksum()).substring(0, 8);
        status.setText(line);
        LOG.info(line + "  objects " + level.objects().size() + "  checksum " + Checksum.hex(level.checksum())
                + String.format(Locale.ROOT, "  generated in %.1f ms over %d frames, map built in %.2f ms",
                genNanos / 1e6, genFrames, buildNanos / 1e6));
    }

    /**
     * Times 20 seeds of every graph and the linear-graph overhead (three pipelines and their conversions, 10 rounds of
     * 50 seeds), blocking for a few seconds, and shows and logs the result.
     */
    private void time() {
        String result = Timing.run(generator, Levels.GRAPHS, 20)
                + Timing.overhead(generator, Levels.OVERHEAD, 50, 10);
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
