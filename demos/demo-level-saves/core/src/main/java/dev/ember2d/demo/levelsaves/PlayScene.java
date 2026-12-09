package dev.ember2d.demo.levelsaves;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.core.Log;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.state.LevelEntities;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.save.LoadResult;
import dev.ember2d.save.SaveData;
import dev.ember2d.save.SlotMeta;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.Locale;

/**
 * Playing a generated level (F-073): arrow keys or WASD walk (the on-screen arrows on phones), X or Space digs the
 * wall ahead, F5 or Save saves, Quit goes back to the title. The level's changes are recorded in its
 * {@code LevelState} as they happen; the map and the entities are changed in place.
 */
final class PlayScene extends Scene {

    static final Log LOG = Log.get("level-saves-demo");
    /** Seconds between steps while a direction is held. */
    static final float REPEAT = 0.14f;

    private final boolean continueSave;
    private final DemoLevelSavesGame.Script script;
    private Input input;
    private Play play;
    private LevelEntities entities;
    private int hero = -1;
    private int faceX;
    private int faceY = -1;
    private float repeat;
    private float tileUnits;
    private Label status;
    private Label note;

    PlayScene(boolean continueSave) {
        this.continueSave = continueSave;
        this.script = DemoLevelSavesGame.Script.NONE;
    }

    PlayScene(DemoLevelSavesGame.Script script) {
        this.continueSave = script == DemoLevelSavesGame.Script.RESTORE;
        this.script = script;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT));
        buildUi(context);
        LevelGenerator generator = Levels.generator(context.assets(), DemoLevelSavesGame.changedRooms);
        try {
            long start = System.nanoTime();
            if (continueSave) {
                LoadResult saved = context.saves().load(DemoLevelSavesGame.SLOT);
                if (!saved.ok()) {
                    context.scenes().replace(new TitleScene("Nothing saved yet"));
                    return;
                }
                play = Play.restore(generator, saved.data());
                long checksum = play.level.checksum();
                LOG.info(String.format(Locale.ROOT, "LevelSaves RESTORE outcome %s checksum %s attempts %d "
                        + "changes %d in %.2f ms (%s)", play.outcome, Checksum.hex(checksum), play.level.attempts(),
                        play.state.changes().size(), (System.nanoTime() - start) / 1e6, play.message));
            } else {
                play = Play.start(generator, DemoLevelSavesGame.seed, DemoLevelSavesGame.keepSnapshot);
                if (script == DemoLevelSavesGame.Script.SAVE) {
                    play.script();
                    int bytes = save();
                    LOG.info("LevelSaves SAVE seed " + Checksum.hex(play.state.seed()) + " generated "
                            + Checksum.hex(play.state.fingerprint()) + " changes " + play.state.changes().size()
                            + " save " + bytes + " bytes");
                }
            }
        } catch (LevelGenerationException | IllegalArgumentException e) {
            LOG.warn("Cannot play this level: " + e.getMessage());
            context.scenes().replace(new TitleScene("Cannot play this level: " + e.getMessage()));
            return;
        }
        note.setText(play.message);
        show(context);
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        Table root = ui.root();
        root.top().left().pad(4f);
        status = new Label("", ui.skin());
        note = new Label("", ui.skin());
        root.add(status).left().row();
        root.add(note).left().row();
        root.add().expand().row();
        Table bottom = new Table();
        Buttons.button(ui, bottom, "Save", () -> {
            int bytes = save();
            note.setText("Saved: " + bytes + " bytes (" + play.state.changes().size() + " changes"
                    + (play.state.hasSnapshot() ? ", with snapshot)" : ")"));
        });
        Buttons.button(ui, bottom, "Quit", () -> context.scenes().replace(new TitleScene("")));
        if (DemoLevelSavesGame.files != null) {
            Buttons.button(ui, bottom, "Export TMX", this::export);
        }
        bottom.add().width(24f);
        Buttons.button(ui, bottom, "<", () -> step(-1, 0));
        Buttons.button(ui, bottom, "^", () -> step(0, 1));
        Buttons.button(ui, bottom, "v", () -> step(0, -1));
        Buttons.button(ui, bottom, ">", () -> step(1, 0));
        Buttons.button(ui, bottom, "Dig", this::dig);
        root.add(bottom).left();
    }

    /** Builds the map, draws it, spawns the objects and the hero. */
    private void show(EngineContext context) {
        World world = world();
        float ppu = context.renderer().pixelsPerUnit();
        play.level.finish(ppu);
        tileUnits = play.level.tileSize() / ppu;
        for (MapLayer layer : play.level.map().tiled().getLayers()) {
            if (layer.getProperties().get(TileMapRenderer.RENDER_LAYER) == null) {
                layer.getProperties().put(TileMapRenderer.RENDER_LAYER, "floor");   // tiles under the sprites
            }
        }
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TileMapRenderer(play.level.map(), context.renderer(), context.time()).attachTo(sprites);
        IntArray spawned = new MapSpawner(context.prefabs()).spawn(world, play.level.map());
        entities = LevelEntities.of(play.level, spawned);
        for (PlacedObjects.PlacedObject o : play.level.objects().all()) {
            int e = entities.entity(o.genId);
            if (e >= 0 && world.has(e, Chest.class) && world.get(e, Chest.class).open) {
                openSprite(e);
            }
        }
        hero = context.prefabs().spawn(world, "hero", (play.heroX + 0.5f) * tileUnits, (play.heroY + 0.5f) * tileUnits);
        follow();
        updateStatus();
    }

    @Override
    protected void update(float delta) {
        if (play == null || hero < 0) {
            return;
        }
        if (input.justPressed("quit")) {
            context().scenes().replace(new TitleScene(""));
            return;
        }
        if (input.justPressed("save")) {
            note.setText("Saved: " + save() + " bytes");
        }
        if (input.justPressed("dig")) {
            dig();
        }
        int dx = input.pressed("left") ? -1 : input.pressed("right") ? 1 : 0;
        int dy = dx != 0 ? 0 : input.pressed("down") ? -1 : input.pressed("up") ? 1 : 0;
        boolean fresh = input.justPressed("left") || input.justPressed("right") || input.justPressed("up")
                || input.justPressed("down");
        repeat -= delta;
        if ((dx != 0 || dy != 0) && (fresh || repeat <= 0f)) {
            step(dx, dy);
            repeat = REPEAT;
        }
    }

    private void step(int dx, int dy) {
        if (play == null) {
            return;
        }
        faceX = dx;
        faceY = dy;
        Play.Step s = play.step(dx, dy);
        World world = world();
        if (s == Play.Step.COIN) {
            int e = entities.entity(play.touched);
            if (e >= 0) {
                entities.forget(e);
                world.destroy(e);
            }
        } else if (s == Play.Step.CHEST) {
            int e = entities.entity(play.touched);
            if (e >= 0) {
                world.get(e, Chest.class).open = true;
                openSprite(e);
            }
            note.setText("A chest: +10 gold");
        }
        world.get(hero, Transform.class).position.set((play.heroX + 0.5f) * tileUnits, (play.heroY + 0.5f) * tileUnits);
        follow();
        updateStatus();
    }

    private void dig() {
        int x = play.heroX + faceX;
        int y = play.heroY + faceY;
        if (!play.dig(faceX, faceY)) {
            note.setText("Nothing to dig there");
            return;
        }
        TiledMap tiled = play.level.map().tiled();
        ((TiledMapTileLayer) tiled.getLayers().get(Play.WALLS)).setCell(x, y, null);
        TiledMapTileLayer floor = (TiledMapTileLayer) tiled.getLayers().get(Play.FLOOR);
        TiledMapTileLayer.Cell cell = floor.getCell(x, y);
        if (cell == null) {
            cell = new TiledMapTileLayer.Cell();
            floor.setCell(x, y, cell);
        }
        cell.setTile(tiled.getTileSets().getTile(Play.FLOOR_TILE));
        updateStatus();
    }

    private void openSprite(int entity) {
        Sprite sprite = world().get(entity, Sprite.class);
        sprite.regionId = "atlas.saves/chest_open";
        sprite.region = null;
    }

    private void follow() {
        var cam = context().renderer().camera();
        cam.position.set((play.heroX + 0.5f) * tileUnits, (play.heroY + 0.5f) * tileUnits);
    }

    private void updateStatus() {
        status.setText("Gold " + play.gold + "   changes " + play.state.changes().size() + "   seed "
                + Checksum.hex(play.state.seed()) + (DemoLevelSavesGame.changedRooms ? "   rooms: changed" : ""));
    }

    /** Saves the level and the hero; returns the save's size in bytes (JSON text). */
    private int save() {
        SaveData data = new SaveData();
        play.write(data);
        context().saves().save(DemoLevelSavesGame.SLOT, new SlotMeta("dungeon", 0f, "gold " + play.gold), data);
        return data.toJson().length();
    }

    private void export() {
        try {
            note.setText("Exported " + DemoLevelSavesGame.files.export(play.level, play.state.params()));
        } catch (Exception e) {
            note.setText("Export failed: " + e.getMessage());
            LOG.warn("Export failed", e);
        }
    }

    @Override
    protected void exit() {
        if (play != null) {
            play.level.dispose();
        }
    }
}
