package dev.ember2d.demo.overworld;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.core.Log;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.GenerationJob;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.debug.ProcgenPanel;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.kit.procgen.state.LevelRestore;
import dev.ember2d.kit.procgen.state.LevelState;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.save.LoadResult;
import dev.ember2d.save.SaveData;
import dev.ember2d.save.SlotMeta;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.Locale;

/**
 * The overworld demo (F-078): a 256 x 256 world generated a little every frame behind a loading bar, its lake, forest
 * and two towns made by their own graphs in the regions the overworld marked out. The hero walks with the arrow keys
 * (or towards a tapped cell) on grass, sand and roads; the camera follows, "Map" shows the whole world. "Save" keeps the
 * level's recipe, a snapshot and the hero; "Continue" brings them back. The status line shows the generation, build and
 * save timings; the Level panel (F3) the time of every node.
 */
final class OverworldScene extends Scene {

    static final Log LOG = Log.get("overworld-demo");
    /** Generation work per frame, in milliseconds. */
    static final float BUDGET_MILLIS = 8f;
    /** The save slot. */
    static final int SLOT = 1;
    /** Hero speed in cells a second. */
    static final float SPEED = 8f;
    /** Frames measured per view in a scripted run. */
    static final int MEASURE_FRAMES = 90;

    private final long seed;
    private final boolean continueSave;
    private final boolean script;
    private Input input;
    private LevelGenerator generator;
    private GenerationJob job;
    private GeneratedLevel level;
    private LevelState state;
    private Label status;
    private Label note;
    private ProcgenPanel panel;
    private int hero = -1;
    private final Vector2 heroCell = new Vector2();
    private GridPoint2 target;
    private boolean mapView;
    private Image minimap;
    private Texture minimapTexture;
    private long genNanos;
    private long worstFrameNanos;
    private int genFrames;
    private int frames;
    private double frameMillis;
    private double closeMillis;

    OverworldScene(long seed, boolean continueSave, boolean script) {
        this.seed = seed;
        this.continueSave = continueSave;
        this.script = script;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT));
        generator = Levels.generator(context.assets());
        buildUi(context);
        panel = new ProcgenPanel(() -> level, () -> go(seed, false), () -> go(nextSeed(), false));
        context.debug().addPanel(panel);
        if (continueSave) {
            restore(context);
        } else {
            job = generator.generateAsync(Levels.OVERWORLD, seed, null);
        }
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        status = new Label("", ui.skin());
        note = new Label("", ui.skin());
        ui.root().top().left().pad(4f);
        ui.root().add(status).left().row();
        ui.root().add(note).expand().top().left().row();
        Table buttons = new Table();
        button(buttons, "New seed", () -> go(nextSeed(), false));
        button(buttons, "Map", () -> showMap(!mapView));
        button(buttons, "Save", this::save);
        button(buttons, "Continue", () -> go(seed, true));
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

    private void go(long nextSeed, boolean fromSave) {
        context().scenes().replace(new OverworldScene(nextSeed, fromSave, false));
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
        if (job != null) {
            generateSome();
            return;
        }
        if (level == null) {
            return;
        }
        moveHero(delta);
        follow();
        if (script) {
            measure(delta);
        }
    }

    /** Runs the generation for this frame's budget and shows the loading bar. */
    private void generateSome() {
        try {
            long start = System.nanoTime();
            boolean done = job.work(BUDGET_MILLIS);
            long took = System.nanoTime() - start;
            genNanos += took;
            worstFrameNanos = Math.max(worstFrameNanos, took);
            genFrames++;
            if (done) {
                level = job.result();
                job = null;
                state = LevelState.of(level, new GenParams());
                show(level.grid().mark("start"));
            } else {
                int filled = Math.round(job.progress() * 20f);
                StringBuilder bar = new StringBuilder("Generating [");
                for (int i = 0; i < 20; i++) {
                    bar.append(i < filled ? '#' : '.');   // no String.repeat: missing on older Android
                }
                status.setText(bar + "] " + Math.round(job.progress() * 100f) + "%  attempt " + job.attempts());
            }
        } catch (LevelGenerationException e) {
            job = null;
            status.setText("No world for this seed: " + e.reason());
            LOG.warn(e.getMessage());
        }
    }

    /** Builds and draws the map, spawns its objects and the hero at a cell. */
    private void show(GridPoint2 at) {
        EngineContext context = context();
        World world = world();
        long buildStart = System.nanoTime();
        level.finish(context.renderer().pixelsPerUnit());
        long buildNanos = System.nanoTime() - buildStart;
        TileMap map = level.map();
        for (com.badlogic.gdx.maps.MapLayer layer : map.tiled().getLayers()) {
            if (layer.getProperties().get(TileMapRenderer.RENDER_LAYER) == null) {
                layer.getProperties().put(TileMapRenderer.RENDER_LAYER, "floor");
            }
        }
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TileMapRenderer(map, context.renderer(), context.time()).attachTo(sprites);
        new MapSpawner(context.prefabs()).spawn(world, map);
        heroCell.set(at.x + 0.5f, at.y + 0.5f);
        hero = context.prefabs().spawn(world, "hero", 0f, 0f);
        world.get(hero, Sprite.class).tint.set(0.5f, 1f, 0.5f, 1f);
        placeHero();
        String line = String.format(Locale.ROOT, "seed %s  #%s  %d attempt(s)  generated in %.0f ms over %d frames "
                + "(longest %.1f ms), map built in %.1f ms", ProcgenPanel.seedText(seed),
                Checksum.hex(level.checksum()).substring(0, 8), level.attempts(), genNanos / 1e6, genFrames,
                worstFrameNanos / 1e6, buildNanos / 1e6);
        status.setText(line);
        LOG.info(line + "  checksum " + Checksum.hex(level.checksum()) + "  nodes " + nodeTimes());
    }

    private String nodeTimes() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < level.stepCount(); i++) {
            if (level.stepNanos(i) >= 500_000L) {
                b.append(String.format(Locale.ROOT, "%s %.1f ms, ", level.stepName(i), level.stepNanos(i) / 1e6));
            }
        }
        return b.length() == 0 ? "-" : b.substring(0, b.length() - 2);
    }

    private float unit() {
        return level.map().worldWidth() / level.grid().width();
    }

    private void placeHero() {
        Transform t = world().get(hero, Transform.class);
        t.position.set(heroCell.x * unit(), (heroCell.y - 0.4f) * unit());
    }

    /** Arrow keys or pad move the hero; a tap outside the buttons sets a cell to walk to. */
    private void moveHero(float delta) {
        Vector2 dir = input.axis2("move", new Vector2());
        if (input.pointerJustDown(0)) {
            Vector2 screen = input.pointerScreen(0, new Vector2());
            Vector2 stagePoint = ui().stage().screenToStageCoordinates(screen.cpy());
            if (ui().stage().hit(stagePoint.x, stagePoint.y, true) == null) {
                Vector2 w = input.pointerWorld(0, new Vector2());
                target = new GridPoint2((int) Math.floor(w.x / unit()), (int) Math.floor(w.y / unit()));
            }
        }
        if (!dir.isZero()) {
            target = null;
        } else if (target != null) {
            dir.set(target.x + 0.5f - heroCell.x, target.y + 0.5f - heroCell.y);
            if (dir.len() < 0.1f) {
                target = null;
                return;
            }
        } else {
            return;
        }
        dir.nor().scl(SPEED * delta);
        boolean moved = tryMove(dir.x, 0f) | tryMove(0f, dir.y);
        if (!moved) {
            target = null;
        }
        placeHero();
    }

    private boolean tryMove(float dx, float dy) {
        if (dx == 0f && dy == 0f) {
            return false;
        }
        float nx = heroCell.x + dx;
        float ny = heroCell.y + dy;
        IntGrid g = level.grid();
        int cx = (int) Math.floor(nx);
        int cy = (int) Math.floor(ny);
        if (!g.inside(cx, cy) || solid(g.get(cx, cy))) {
            return false;
        }
        heroCell.set(nx, ny);
        return true;
    }

    private boolean solid(int kind) {
        String name = level.kinds().name(kind);
        for (String s : Levels.SOLID) {
            if (s.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private void follow() {
        context().renderer().camera().position.set(heroCell.x * unit(), heroCell.y * unit());
    }

    /**
     * The whole world as one pixel a cell (drawing all 65 536 tiles zoomed out cost 72 ms a frame on the API 24
     * emulator), with the hero and the town squares marked; made again each time it opens.
     */
    private void showMap(boolean show) {
        mapView = show && level != null;
        if (minimap != null) {
            minimap.remove();
            minimap = null;
            minimapTexture.dispose();
            minimapTexture = null;
        }
        if (!mapView) {
            return;
        }
        IntGrid g = level.grid();
        Pixmap p = new Pixmap(g.width(), g.height(), Pixmap.Format.RGBA8888);
        int[] colours = new int[level.kinds().size()];
        for (int k = 0; k < colours.length; k++) {
            colours[k] = colour(level.kinds().name(k));
        }
        for (int y = 0; y < g.height(); y++) {
            for (int x = 0; x < g.width(); x++) {
                p.drawPixel(x, g.height() - 1 - y, colours[g.get(x, y)]);
            }
        }
        for (String m : new String[] {"town#0.square", "town#1.square"}) {
            GridPoint2 at = g.mark(m);
            if (at != null) {
                p.setColor(0xFFE040FF);
                p.fillRectangle(at.x - 2, g.height() - 3 - at.y, 5, 5);
            }
        }
        p.setColor(0xFFFFFFFF);
        p.fillRectangle((int) heroCell.x - 1, g.height() - 2 - (int) heroCell.y, 3, 3);
        minimapTexture = new Texture(p);
        p.dispose();
        minimap = new Image(minimapTexture);
        float side = Math.min(ui().width(), ui().height()) - 40f;
        minimap.setSize(side, side);
        minimap.setPosition((ui().width() - side) / 2f, (ui().height() - side) / 2f);
        ui().stage().addActor(minimap);
    }

    private static int colour(String kind) {
        switch (kind) {
            case "water": return 0x3870C8FF;
            case "sand": return 0xD8C88CFF;
            case "grass": return 0x58A048FF;
            case "forest": return 0x2C6430FF;
            case "rock": return 0x80786CFF;
            case "road": return 0xB08850FF;
            case "house": return 0xA04838FF;
            default: return 0x000000FF;
        }
    }

    /**
     * A scripted run: the mean frame time close up and with the map open, then Save and Continue, the generation
     * times at both sizes (all logged), then quits.
     */
    private void measure(float delta) {
        frames++;
        if (frames <= 10) {
            return;   // let the first frames settle
        }
        frameMillis += delta * 1000.0;
        if (frames == 10 + MEASURE_FRAMES) {
            closeMillis = frameMillis / MEASURE_FRAMES;
            frameMillis = 0;
            showMap(true);
        } else if (frames == 10 + 2 * MEASURE_FRAMES) {
            LOG.info(String.format(Locale.ROOT, "Frames close up %.2f ms, map open %.2f ms (mean of %d)",
                    closeMillis, frameMillis / MEASURE_FRAMES, MEASURE_FRAMES));
            save();
            context().scenes().replace(new OverworldScene(seed, true, true));
        }
    }

    /** Saves the level (recipe, snapshot) and the hero; shows the size and time. */
    private void save() {
        if (level == null) {
            return;
        }
        long start = System.nanoTime();
        state.keepSnapshot(level);
        SaveData data = new SaveData();
        data.put("level", state, LevelState.CODEC);
        data.set("heroX", heroCell.x).set("heroY", heroCell.y);
        int bytes = data.toJson().length();
        context().saves().save(SLOT, new SlotMeta("overworld", 0f, "seed " + ProcgenPanel.seedText(seed)), data);
        String line = String.format(Locale.ROOT, "Saved %d KB with a snapshot in %.1f ms", bytes / 1024,
                (System.nanoTime() - start) / 1e6);
        note.setText(line);
        LOG.info(line + " (" + bytes + " bytes)");
    }

    /** Continue: the saved level (generated again and compared with its checksum, else its snapshot) and the hero. */
    private void restore(EngineContext context) {
        LoadResult saved = context.saves().load(SLOT);
        if (!saved.ok()) {
            note.setText("Nothing saved yet");
            job = generator.generateAsync(Levels.OVERWORLD, seed, null);
            return;
        }
        long start = System.nanoTime();
        state = saved.data().get("level", LevelState.CODEC, null);
        LevelRestore r = generator.restore(state);
        level = r.level();
        long took = System.nanoTime() - start;
        GridPoint2 at = new GridPoint2((int) saved.data().getFloat("heroX", 0f), (int) saved.data().getFloat("heroY",
                0f));
        show(at);
        String line = String.format(Locale.ROOT, "Continued: %s in %.0f ms, checksum %s", r.outcome(), took / 1e6,
                Checksum.hex(level.checksum()));
        note.setText(line);
        LOG.info(line);
        if (script) {
            timeSizes();
            Gdx.app.exit();
        }
    }

    /** Scripted runs: generation times at 128 x 128 and 256 x 256 (seeds 1 to 5, all at once), logged. */
    private void timeSizes() {
        for (String id : new String[] {Levels.OVERWORLD_128, Levels.OVERWORLD}) {
            long total = 0;
            long worst = 0;
            for (long s = 1; s <= 5; s++) {
                long start = System.nanoTime();
                generator.generate(id, s, null).dispose();
                long took = System.nanoTime() - start;
                total += took;
                worst = Math.max(worst, took);
            }
            LOG.info(String.format(Locale.ROOT, "%s: mean %.0f ms, worst %.0f ms (seeds 1 to 5)", id, total / 5e6,
                    worst / 1e6));
        }
    }

    @Override
    protected void exit() {
        context().debug().removePanel(panel);
        showMap(false);
        if (level != null) {
            level.dispose();
        }
    }
}
