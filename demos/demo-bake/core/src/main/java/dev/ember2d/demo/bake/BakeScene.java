package dev.ember2d.demo.bake;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.core.Log;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.state.PinnedLevel;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * The bake demo (F-076): levels from files the editor wrote. <b>Pinned level</b> loads {@code levels/keep.level.json}
 * with {@link PinnedLevel#load}: the dungeon graph's level for its seed with the designer's changes on top (two
 * slimes moved, a coin removed, two hearts added by the start). <b>Without the pins</b> is the same graph and seed as
 * generated. <b>Baked rooms</b> stitches the rooms Bake to Room wrote ({@code rooms/hall_room_*.tmx}). Each level logs
 * its checksum.
 */
final class BakeScene extends Scene {

    static final Log LOG = Log.get("bake-demo");

    private final int index;
    private final boolean exitOnShow;
    private Input input;
    private GeneratedLevel level;
    private Label status;

    BakeScene() {
        this(0, false);
    }

    BakeScene(int index, boolean exitOnShow) {
        this.index = index;
        this.exitOnShow = exitOnShow;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT));
        buildUi(context);
        String line;
        try {
            level = make(context);
            line = show(context);
        } catch (LevelGenerationException e) {
            line = Levels.NAMES[index] + ": no level: " + e.reason();
            LOG.warn(e.getMessage());
        }
        status.setText(line);
        if (exitOnShow) {
            Gdx.app.exit();
        }
    }

    private GeneratedLevel make(EngineContext context) {
        LevelGenerator generator = Levels.generator(context.assets());
        return switch (index) {
            case 0 -> {
                PinnedLevel pinned = PinnedLevel.parse(context.assets().get(Levels.PINNED, JsonValue.class),
                        Levels.PINNED);
                GeneratedLevel generated = generator.generate(pinned.source(), pinned.seed(), pinned.params());
                pinned.logOrphans(generated);   // none unless the graph changed since the level was pinned
                generated.dispose();
                yield PinnedLevel.load(generator, context.assets(), Levels.PINNED);
            }
            case 1 -> {
                PinnedLevel pinned = PinnedLevel.parse(context.assets().get(Levels.PINNED, JsonValue.class),
                        Levels.PINNED);
                yield generator.generate(pinned.source(), pinned.seed(), pinned.params());
            }
            default -> generator.generate(Levels.BAKED_HALLS, DemoBakeGame.BAKED_SEED, null);
        };
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        status = new Label("", ui.skin());
        ui.root().top().left().pad(4f);
        ui.root().add(status).expand().top().left().row();
        Table buttons = new Table();
        for (int i = 0; i < Levels.NAMES.length; i++) {
            int next = i;
            TextButton b = new TextButton(Levels.NAMES[i], ui.skin());
            b.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    context.scenes().replace(new BakeScene(next, false));
                }
            });
            buttons.add(b).pad(1f).height(14f);
        }
        ui.root().add(buttons).bottom().left();
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
    }

    /** Builds the map, draws it, spawns its objects and the start and exit markers, fits the camera. */
    private String show(EngineContext context) {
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
        String line = Levels.NAMES[index] + "  objects " + level.objects().size() + "  #"
                + Checksum.hex(level.checksum()).substring(0, 8);
        LOG.info(line + "  checksum " + Checksum.hex(level.checksum()));
        return line;
    }

    @Override
    protected void exit() {
        if (level != null) {
            level.dispose();
        }
    }
}
