package dev.ember2d.demo.worldview;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Log;
import dev.ember2d.input.Input;
import dev.ember2d.kit.common.minimap.Exploration;
import dev.ember2d.kit.common.minimap.MinimapData;
import dev.ember2d.kit.common.minimap.MinimapStyle;
import dev.ember2d.kit.common.minimap.MinimapWidget;
import dev.ember2d.kit.procgen.world.ProgressionCheck;
import dev.ember2d.kit.procgen.world.RoomGrids;
import dev.ember2d.kit.procgen.world.RoomObject;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldRoom;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The World view demo (F-082): the castle world arranged in the editor's World tab ({@code maps/castle.world}),
 * checked by kit-procgen's {@link ProgressionCheck} with the hero's ability profiles ({@link WorldViewSteps}, the same
 * the World tab uses) and shown with the game's minimap. Right steps through the order of discovery (rooms entered,
 * the red key taken, the gate opened), Left goes back, Up shows the whole map.
 */
final class WorldViewScene extends Scene {

    static final Log LOG = Log.get("world-view");
    static final String WORLD = "world.castle";
    static final String START_ROOM = "hall";
    /** One screen of the castle in world units (20 x 12 tiles). */
    static final float CELL_W = 20f;
    static final float CELL_H = 12f;

    private final boolean exitOnShow;
    private Input input;
    private MapWorld world;
    private MinimapData data;
    private ProgressionCheck.Result result;
    private MinimapWidget widget;
    private Label status;
    private Label step;
    private int shown;
    private Texture white;

    WorldViewScene(boolean exitOnShow) {
        this.exitOnShow = exitOnShow;
    }

    /** What the scene computes, without drawing (tests). */
    record Checked(MapWorld world, MinimapData data, ProgressionCheck.Result result) {
    }

    /** Loads the world and its rooms (each room map is in its own asset group, named after the room), checks it, builds the minimap data. */
    static Checked check(Assets assets, float pixelsPerUnit) {
        MapWorld world = MapWorld.load(assets, WORLD, pixelsPerUnit);
        Map<WorldRoom, TileMap> maps = new HashMap<>();
        for (WorldRoom r : world.rooms()) {
            assets.loadGroup(r.name()).finish();   // each room map is in a group named after the room
            maps.put(r, TileMap.load(assets, r.mapId(), pixelsPerUnit));
        }
        RoomGrids grids = RoomGrids.fromMaps(maps::get);
        WorldRoom start = world.room(START_ROOM);
        float[] at = startCell(grids.objects(start));
        ProgressionCheck.Result result = ProgressionCheck.run(world, grids, WorldViewSteps.profiles(), START_ROOM, at[0],
                at[1]);
        MinimapData data = MinimapData.ofWorld(world, CELL_W, CELL_H, maps::get);
        return new Checked(world, data, result);
    }

    /** The start marker's cell in the start room (the World tab starts the check there too). */
    static float[] startCell(List<RoomObject> objects) {
        for (RoomObject o : objects) {
            if ("start".equals(o.name())) {
                return new float[] {o.x() + o.width() / 2f, o.y() + o.height() / 2f};
            }
        }
        throw new IllegalStateException("no \"start\" object in " + START_ROOM);
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        Checked c = check(context.assets(), context.renderer().pixelsPerUnit());
        world = c.world();
        data = c.data();
        result = c.result();
        String line = String.format(Locale.ROOT, "castle: %d rooms, %s, %d steps, %d problems, %d backtracks",
                world.rooms().size(), result.finishable() ? "finishable" : "NOT finishable", result.order().size(),
                result.problems().size(), result.backtracks());
        LOG.info(line);
        for (String p : result.problems()) {
            LOG.warn("problem: " + p);
        }
        buildUi(context, line);
        show(0);
        if (exitOnShow) {
            Gdx.app.exit();
        }
    }

    private void buildUi(EngineContext context, String line) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        Pixmap pixel = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pixel.setColor(Color.WHITE);
        pixel.fill();
        white = new Texture(pixel);
        pixel.dispose();
        MinimapStyle style = MinimapStyle.plain(new TextureRegion(white));
        style.iconColours.put("key", new Color(0.9f, 0.3f, 0.3f, 1f));
        widget = new MinimapWidget(data, new Exploration(data), style);
        widget.setScale(1.4f);
        status = new Label(line, ui.skin());
        step = new Label("", ui.skin());
        step.setWrap(true);
        ui.root().top().left().pad(4f);
        ui.root().add(status).left().row();
        ui.root().add(widget).size(300f, 120f).padTop(6f).row();
        ui.root().add(step).width(312f).left().padTop(4f).row();
        ui.root().add(new Label("Right: next step  Left: back  Up: whole map", ui.skin())).left().expandY().bottom();
    }

    /** Shows step {@code n} of the discovery order (0: every room visited). */
    private void show(int n) {
        List<String> order = result.order();
        shown = Math.max(0, Math.min(order.size(), n));
        Set<String> rooms = new LinkedHashSet<>();
        for (int i = 0; i < shown; i++) {
            if (order.get(i).startsWith("room ")) {
                rooms.add(order.get(i).substring("room ".length()));
            }
        }
        Exploration e = new Exploration(data);
        for (int cell = 0; cell < data.cellCount(); cell++) {
            if (data.filled(cell) && (shown == 0 || rooms.contains(data.room(cell)))) {
                e.visit(data.originX() + (cell % data.columns() + 0.5f) * data.cellWidth(),
                        data.originY() + (cell / data.columns() + 0.5f) * data.cellHeight());
            }
        }
        widget.setExploration(e);
        String last = null;
        for (String r : rooms) {
            last = r;
        }
        WorldRoom room = last == null ? null : world.room(last);
        if (room != null) {
            widget.setPlayer(room.x() + room.width() / 2f, room.y() + room.height() / 2f);
        }
        step.setText(shown == 0 ? "Every room visited" : "Step " + shown + " of " + order.size() + ": "
                + order.get(shown - 1));
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
        if (input.justPressed("next")) {
            show(shown >= result.order().size() ? 1 : shown + 1);
        }
        if (input.justPressed("back")) {
            show(shown <= 1 ? result.order().size() : shown - 1);
        }
        if (input.justPressed("all")) {
            show(0);
        }
    }

    @Override
    protected void exit() {
        if (white != null) {
            white.dispose();
        }
    }
}
