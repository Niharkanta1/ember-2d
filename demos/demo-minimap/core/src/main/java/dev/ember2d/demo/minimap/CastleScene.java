package dev.ember2d.demo.minimap;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.IdentityMap;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.camera.CameraFollowSystem;
import dev.ember2d.collision.Collision;
import dev.ember2d.collision.CollisionSystem;
import dev.ember2d.core.Log;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.kit.common.minimap.Exploration;
import dev.ember2d.kit.common.minimap.MinimapData;
import dev.ember2d.kit.common.world.RoomListener;
import dev.ember2d.kit.common.world.RoomRunner;
import dev.ember2d.kit.common.world.WorldProgress;
import dev.ember2d.kit.platformer.PlatformerBody;
import dev.ember2d.kit.platformer.PlatformerSystem;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.save.SaveData;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.tilemap.WorldRoom;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.Locale;

/**
 * The castle of demo-map-world (F-079) with a minimap (F-081): the corner minimap shows the rooms explored as room
 * cells (visited bright, rooms behind their exits dim, walls, icons for the save room, the boss, the shop, the tower's
 * chest and the doors); M (Tab, Select, the M button) opens the full map to pan, zoom and place markers; C goes to the
 * cave. The world itself:
 * <ul>
 *   <li>walking off an open edge scrolls into the neighbouring room (the hall into the gallery, the gallery into the
 *       tower's upper half, the tower into the garden, the crypt into the vault); the gallery is twice as wide and the
 *       camera follows inside it; the tower is twice as high;</li>
 *   <li>the hall and the crypt are joined by a door pair: Up (or the ^ button) in front of a door fades to the other;</li>
 *   <li>F5 (S button) saves the room, position and visited rooms; the next start continues there; N starts anew.</li>
 * </ul>
 * Each room map is its own asset group: the neighbours load in the background after a room is entered, and rooms
 * farther away are unloaded. The debug line shows the time the last room change took.
 */
final class CastleScene extends Scene {

    private static final Log LOG = Log.get("demo");
    static final String START_ROOM = "hall";
    static final float START_X = 2f;
    static final float START_Y = 1f;

    private final boolean walk;
    private Input input;
    private RoomRunner rooms;
    private MapWorld map;
    private int hero;
    private SpriteRenderSystem sprites;
    private final IdentityMap<TileMap, TileMapRenderer> renderers = new IdentityMap<>();
    private Label status;
    private Label debug;
    private Image cover;
    private Walk walker;
    private long changeStart;
    private float frameMax;
    private float changeFrameMax;
    private float roomFrameMax;
    private int watchFrames;
    private int entries;
    private MapUi mapUi;
    private final Vector2 heroWorld = new Vector2();

    CastleScene(boolean walk) {
        this.walk = walk;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        World world = world();
        Renderer r = context.renderer();
        r.setLayers(new RenderLayer("world", SortMode.Z));

        Collision collision = new Collision(world, context.events());
        world.addSystem(new PlatformerSystem(world, collision, input, context.events()));
        world.addSystem(new CollisionSystem(world, collision));
        world.addSystem(new CameraFollowSystem(world, r.camera(), context.time()));
        sprites = new SpriteRenderSystem(world, r, context.assets(), context.time());
        world.addSystem(sprites);

        hero = context.prefabs().spawn(world, "hero", START_X, START_Y);
        world.setName(hero, "hero");
        int camera = world.create();
        CameraFollow follow = world.add(camera, new CameraFollow());
        follow.target = world.ref(hero);
        follow.deadZone.set(0f, 0f, 2f, 2f);

        long loadStart = System.nanoTime();
        map = MapWorld.load(context.assets(), "world.castle", r.pixelsPerUnit());
        rooms = new RoomRunner(context, world, collision, map, hero, new RoomListener() {
            @Override
            public void roomEntered(WorldRoom room, TileMap tiles) {
                renderers.put(tiles, new TileMapRenderer(tiles, r, context.time()).attachTo(sprites));
                entered(room);
            }

            @Override
            public void roomLeft(WorldRoom room, TileMap tiles) {
                TileMapRenderer renderer = renderers.remove(tiles);
                if (renderer != null) {
                    sprites.removeLayerContent(renderer);
                }
            }
        }).camera(r.camera(), follow);
        LOG.info(String.format(Locale.ROOT, "MapWorld %s: %d rooms read in %.2f ms", map.source(), map.rooms().size(),
                (System.nanoTime() - loadStart) / 1e6));

        buildUi(context);

        SaveData slot = walk ? new SaveData() : DemoMinimapGame.slotData(context);
        MinimapData data = mapData(context, map);
        mapUi = new MapUi(ui(), input, data, exploration(slot, "map", data), context.assets().get("font.pixel",
                BitmapFont.class));

        WorldProgress saved = slot.get("world", WorldProgress.CODEC, null);
        changeStart = System.nanoTime();
        if (saved != null && saved.room() != null && map.room(saved.room()) != null) {
            rooms.restore(saved);
            rooms.enter(saved.room(), saved.x(), saved.y());
            LOG.info("MapWorld continue in " + saved.room() + ", visited " + saved.visited().size());
        } else {
            rooms.enter(START_ROOM, START_X, START_Y);
        }
        if (walk) {
            walker = new Walk();
            world.get(hero, PlatformerBody.class).locked = true;
            LOG.info("MapWorld walk started");
        }
    }

    /**
     * The minimap data of the world, built once. Room maps are separate asset groups the room runner streams, so the
     * icons are read here by loading each room's group (group = map ID in this demo's manifest) and unloading it.
     */
    static MinimapData mapData(EngineContext context, MapWorld map) {
        long start = System.nanoTime();
        for (WorldRoom room : map.rooms()) {
            context.assets().loadGroup(room.mapId()).finish();
        }
        float ppu = context.renderer().pixelsPerUnit();
        MinimapData data = MinimapData.ofWorld(map, CELL_W, CELL_H,
                room -> TileMap.load(context.assets(), room.mapId(), ppu));
        long built = System.nanoTime();
        for (WorldRoom room : map.rooms()) {
            context.assets().unloadGroup(room.mapId());
        }
        LOG.info(String.format(Locale.ROOT, "Minimap castle: %d x %d cells, %d icons; maps loaded and data built in"
                + " %.2f ms", data.columns(), data.rows(), data.icons().size(), (built - start) / 1e6));
        long t = System.nanoTime();
        MinimapData.ofWorld(map, CELL_W, CELL_H, null);
        LOG.info(String.format(Locale.ROOT, "Minimap castle cells without icons built in %.3f ms",
                (System.nanoTime() - t) / 1e6));
        return data;
    }

    /** One room cell: a screen of the castle (20 x 12 tiles). */
    static final float CELL_W = 20f;
    static final float CELL_H = 12f;

    /** A saved exploration, or a fresh one (also when the save was for another map). */
    static Exploration exploration(SaveData slot, String key, MinimapData data) {
        try {
            Exploration e = slot.get(key, Exploration.codec(data), null);
            return e != null ? e : new Exploration(data);
        } catch (IllegalArgumentException e) {
            LOG.warn("Minimap: " + e.getMessage() + "; starting the map fresh");
            return new Exploration(data);
        }
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        cover = new Image(ui.skin().newDrawable("white", Color.BLACK));
        cover.setFillParent(true);
        cover.getColor().a = 0f;
        cover.setTouchable(com.badlogic.gdx.scenes.scene2d.Touchable.disabled);
        ui.stage().addActor(cover);
        Table root = ui.root();
        root.top().left().pad(4f);
        status = new Label("", ui.skin());
        root.add(status).left().row();
        debug = new Label("", ui.skin());
        debug.setColor(1f, 1f, 1f, 0.6f);
        root.add(debug).left().row();
        boolean android = Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = walk ? "Scripted walk" : android ? "^ door  S save  M map  C cave"
                : "Arrows Space Up  F5 save  M map  C cave  N new";
        root.add(new Label(hint, ui.skin())).expand().bottom().left();
    }

    private void entered(WorldRoom room) {
        entries++;
        watchFrames = 3;   // the frames right after a room change (spec F-079 criterion 7: none over 33 ms)
        float ms = (System.nanoTime() - changeStart) / 1e6f;
        WorldProgress p = rooms.progress();
        String name = title(room.name());
        status.setText(name + " - " + p.visited().size() + " of " + map.rooms().size() + " rooms visited");
        debug.setText(String.format(Locale.ROOT, "room change %.1f ms", ms));
        LOG.info(String.format(Locale.ROOT, "MapWorld enter %s (%d of %d visited) in %.2f ms, spawned %d",
                room.name(), p.visited().size(), map.rooms().size(), ms, rooms.spawned().size));
    }

    static String title(String name) {
        return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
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
        if (rooms.room() != null) {
            Transform t = world().get(hero, Transform.class);
            map.toWorld(rooms.room(), t.position.x, t.position.y, heroWorld);
            mapUi.update(input, raw, heroWorld.x, heroWorld.y);
        }
        if (walker != null) {
            if (!walker.done()) {
                frameMax = Math.max(frameMax, raw);   // real frame time (clamped at 0.25 s)
                if (watchFrames > 0) {
                    changeFrameMax = Math.max(changeFrameMax, raw);
                    roomFrameMax = Math.max(roomFrameMax, raw);
                    if (--watchFrames == 0) {
                        LOG.info(String.format(Locale.ROOT, "MapWorld frames after entering %s: longest %.1f ms; groups %s",
                                rooms.room().name(), roomFrameMax * 1000f, rooms.loadedGroups()));
                        roomFrameMax = 0f;
                    }
                }
                PlatformerBody body = world().get(hero, PlatformerBody.class);
                body.vx = 0f;
                body.vy = 0f;
                if (walker.update(rooms, world(), hero, raw)) {
                    LOG.info(String.format(Locale.ROOT, "MapWorld walk done: %d of %d rooms visited, %d room entries,"
                            + " longest frame after a room change %.1f ms, longest frame %.1f ms",
                            rooms.progress().visited().size(), map.rooms().size(), entries, changeFrameMax * 1000f,
                            frameMax * 1000f));
                    Exploration e = mapUi.exploration();
                    LOG.info(String.format(Locale.ROOT, "Minimap castle walk: %d of %d cells visited, %d icons; %s",
                            e.visitedCount(), filledCells(mapUi.data), mapUi.data.icons().size(), mapUi.drawTimes()));
                    context().scenes().replace(new CaveScene(true));
                    return;
                }
            }
        } else if (!rooms.busy()) {
            world().get(hero, PlatformerBody.class).locked = mapUi.open();
            if (mapUi.open()) {
                // the full map has the arrows and the stick
            } else if (input.justPressed("door") && rooms.doorAtPlayer() != null) {
                rooms.useDoor();
            } else if (input.justPressed("save")) {
                save();
            } else if (input.justPressed("new")) {
                context().saves().delete(DemoMinimapGame.SLOT);
                context().scenes().replace(new CastleScene(false));
                return;
            } else if (input.justPressed("cave")) {
                context().scenes().replace(new CaveScene(false));
                return;
            }
        }
        changeStart = System.nanoTime();   // room changes (edge, door, first load) happen inside rooms.update
        rooms.update(raw);
        cover.getColor().a = rooms.cover();
    }

    static int filledCells(MinimapData data) {
        int n = 0;
        for (int i = 0; i < data.cellCount(); i++) {
            if (data.filled(i)) {
                n++;
            }
        }
        return n;
    }

    private void save() {
        SaveData data = DemoMinimapGame.slotData(context());
        data.put("world", rooms.progress(), WorldProgress.CODEC);
        data.put("map", mapUi.exploration(), Exploration.codec(mapUi.data));
        WorldProgress p = rooms.progress();
        DemoMinimapGame.save(context(), data, "castle", title(p.room()) + ", " + p.visited().size() + " rooms");
        Transform t = world().get(hero, Transform.class);
        debug.setText(String.format(Locale.ROOT, "saved in %s at %.1f, %.1f", p.room(), t.position.x,
                t.position.y));
        LOG.info("MapWorld saved " + p);
    }

    @Override
    protected void exit() {
        rooms.dispose();
        mapUi.dispose();
    }
}
