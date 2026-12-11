package dev.ember2d.demo.minimap;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.assets.Assets;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.camera.CameraFollowSystem;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Log;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.kit.common.minimap.Exploration;
import dev.ember2d.kit.common.minimap.MinimapData;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.MinimapGrids;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.save.SaveData;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.Locale;

/**
 * A top-down cave (F-081) generated from the level graph {@code levelgen/cave} (128 x 128 tiles, always the same
 * seed), with the minimap in the tile style: the area around the hero is revealed as it walks; walls, floor and water
 * take their colours from the tileset's {@code mapColor} property. C goes back to the castle, F5 saves.
 */
final class CaveScene extends Scene {

    private static final Log LOG = Log.get("demo");
    static final String GRAPH = "levelgen/cave";
    static final float SPEED = 7f;
    static final float HALF = 0.3f;

    private final boolean walk;
    private Input input;
    private GeneratedLevel level;
    private TileGrid solid;
    private int hero;
    private MapUi mapUi;
    private Label status;
    private CaveWalk walker;
    private final Vector2 move = new Vector2();
    private int lastShown = -1;

    CaveScene(boolean walk) {
        this.walk = walk;
    }

    /** The demo's generator: the built-in steps and graph nodes. */
    static LevelGenerator generator(Assets assets) {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        return new LevelGenerator(assets, steps);
    }

    /** The cave, generated and built into a map. */
    static GeneratedLevel cave(Assets assets, float pixelsPerUnit) {
        return generator(assets).generate(GRAPH, DemoMinimapGame.CAVE_SEED, new GenParams()).finish(pixelsPerUnit);
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        World world = world();
        context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Z));
        long genStart = System.nanoTime();
        level = cave(context.assets(), context.renderer().pixelsPerUnit());
        float genMs = (System.nanoTime() - genStart) / 1e6f;
        TileMap map = level.map();
        solid = map.collision();
        for (MapLayer layer : map.tiled().getLayers()) {
            layer.getProperties().put(TileMapRenderer.RENDER_LAYER, "floor");
        }
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(),
                context.time());
        world.addSystem(new CameraFollowSystem(world, context.renderer().camera(), context.time()));
        world.addSystem(sprites);
        new TileMapRenderer(map, context.renderer(), context.time()).attachTo(sprites);

        Vector2 start = level.start(new Vector2());
        hero = world.create();
        world.setName(hero, "hero");
        world.add(hero, new Transform()).teleport(start.x, start.y);
        Sprite sprite = world.add(hero, new Sprite());
        sprite.regionId = "tex.hero";
        sprite.origin.set(8f, 4f);
        sprite.z = 2f;
        int camera = world.create();
        CameraFollow follow = world.add(camera, new CameraFollow());
        follow.target = world.ref(hero);
        follow.bounds = map.bounds(new com.badlogic.gdx.math.Rectangle());

        // the minimap: one dot per tile, coloured from mapColor
        long t0 = System.nanoTime();
        MinimapData data = MinimapData.ofTileMap(map, 1);
        long t1 = System.nanoTime();
        int[] grid = MinimapGrids.of(level, MinimapGrids.defaults());
        MinimapData.ofColours(grid, level.grid().width(), level.grid().height(), map.tileWidth(), map.tileHeight());
        long t2 = System.nanoTime();
        LOG.info(String.format(Locale.ROOT, "Minimap cave %d x %d: generated in %.1f ms; tile data built in %.3f ms,"
                + " from the level grid in %.3f ms", map.width(), map.height(), genMs, (t1 - t0) / 1e6,
                (t2 - t1) / 1e6));

        Ui ui = ui();
        BitmapFont font = context.assets().get("font.pixel", BitmapFont.class);
        ui.setSkin(UiSkins.pixel(font), true);
        Table root = ui.root();
        root.top().left().pad(4f);
        status = new Label("", ui.skin());
        root.add(status).left().row();
        boolean android = Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = walk ? "Scripted walk" : android ? "S save  M map  C castle" : "Arrows  F5 save  M map  C castle";
        root.add(new Label(hint, ui.skin())).expand().bottom().left();
        SaveData slot = walk ? new SaveData() : DemoMinimapGame.slotData(context);
        mapUi = new MapUi(ui, input, data, CastleScene.exploration(slot, "cave", data), font);
        if (walk) {
            walker = new CaveWalk(level);
            LOG.info("Minimap cave walk started: " + walker.length() + " cells from the start to the exit");
        }
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            if (mapUi.open()) {
                mapUi.full.close();   // Back and Escape close the full map first
            } else {
                Gdx.app.exit();
                return;
            }
        }
        float raw = context().time().unscaledDelta();
        Transform t = world().get(hero, Transform.class);
        if (walker != null) {
            if (!walker.done() && walker.update(t, raw)) {
                Exploration e = mapUi.exploration();
                LOG.info(String.format(Locale.ROOT, "Minimap cave walk done: %d of %d tiles revealed; %s",
                        e.visitedCount(), CastleScene.filledCells(mapUi.data), mapUi.drawTimes()));
            }
        } else if (!mapUi.open()) {
            input.axis2("move", move);
            step(t, move.x * SPEED * raw, move.y * SPEED * raw);
            if (input.justPressed("save")) {
                SaveData data = DemoMinimapGame.slotData(context());
                data.put("cave", mapUi.exploration(), Exploration.codec(mapUi.data));
                DemoMinimapGame.save(context(), data, "cave", "Cave, " + mapUi.exploration().visitedCount()
                        + " tiles seen");
                LOG.info("Minimap cave saved");
            } else if (input.justPressed("cave")) {
                context().scenes().replace(new CastleScene(false));
                return;
            }
        }
        mapUi.update(input, raw, t.position.x, t.position.y);
        int shown = mapUi.exploration().visitedCount();
        if (shown != lastShown) {
            lastShown = shown;
            status.setText("Cave - " + shown + " of " + CastleScene.filledCells(mapUi.data) + " tiles mapped");
        }
    }

    /** Moves the hero's box one axis at a time, stopping at solid tiles. */
    private void step(Transform t, float dx, float dy) {
        float x = t.position.x + dx;
        if (free(x, t.position.y)) {
            t.position.x = x;
        }
        float y = t.position.y + dy;
        if (free(t.position.x, y)) {
            t.position.y = y;
        }
    }

    private boolean free(float x, float y) {
        return !blocked(x - HALF, y - HALF) && !blocked(x + HALF, y - HALF) && !blocked(x - HALF, y + HALF)
                && !blocked(x + HALF, y + HALF);
    }

    private boolean blocked(float x, float y) {
        int cx = solid.cellX(x);
        int cy = solid.cellY(y);
        return cx < 0 || cy < 0 || cx >= solid.width() || cy >= solid.height() || solid.solid(cx, cy);
    }

    @Override
    protected void exit() {
        mapUi.dispose();
        level.dispose();
    }
}
