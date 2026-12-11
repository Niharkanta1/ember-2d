package dev.ember2d.demo.metroidvaniagen;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.scenes.scene2d.Touchable;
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
import dev.ember2d.kit.common.world.ExitBlocked;
import dev.ember2d.kit.common.world.Gates;
import dev.ember2d.kit.common.world.Granted;
import dev.ember2d.kit.common.world.RoomListener;
import dev.ember2d.kit.common.world.RoomRunner;
import dev.ember2d.kit.common.world.WorldProgress;
import dev.ember2d.kit.platformer.PlatformerBody;
import dev.ember2d.kit.platformer.PlatformerSystem;
import dev.ember2d.kit.procgen.state.LevelWorld;
import dev.ember2d.kit.procgen.world.GeneratedWorld;
import dev.ember2d.kit.procgen.world.RoomObject;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.save.LoadResult;
import dev.ember2d.save.SaveData;
import dev.ember2d.save.SlotMeta;
import dev.ember2d.save.WorldFlags;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.tilemap.WorldRoom;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A generated world played with kit-platformer (F-080). The world of a seed is generated and checked when the scene
 * starts; its rooms come to the {@link RoomRunner} through the {@code RoomMaps} hook (maps built from the generated
 * grids), and the runner's {@link Gates} hold the hero back at locked edges ("Locked: red key") until the pickup is
 * taken: the boots give the double jump (the raised ledge), the key opens the red lock, the orb gives the dash (the
 * pit). L lists the check's order of discovery; F5 saves the run ({@link LevelWorld}: the seed, the room and position,
 * visited rooms and the flags); N generates a new world.
 */
final class GenScene extends Scene {

    private static final Log LOG = Log.get("demo");
    private static final float MESSAGE_SECONDS = 2.5f;

    private final boolean walk;
    private final Long newSeed;
    private Input input;
    private GeneratedWorld generated;
    private MapWorld map;
    private RoomRunner rooms;
    private Gates gates;
    private WorldFlags flags;
    private int hero;
    private SpriteRenderSystem sprites;
    private final IdentityMap<TileMap, TileMapRenderer> renderers = new IdentityMap<>();
    private final Map<String, TileMap> built = new HashMap<>();
    private TiledMap tiles;
    private Label status;
    private Label items;
    private Label message;
    private Label list;
    private Image cover;
    private float messageLeft;
    private boolean goalReached;
    private GenWalk walker;
    private float frameMax;

    /**
     * @param newSeed the seed of a new world, or null to continue the saved run (or start the first world)
     */
    GenScene(boolean walk, Long newSeed) {
        this.walk = walk;
        this.newSeed = newSeed;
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

        if (walk) {
            GenWorlds.Sweep sweep = GenWorlds.sweep(1, 1000);
            LOG.info("Gen sweep 1000 seeds: " + sweep.line());
        }

        LevelWorld saved = walk || newSeed != null ? null : savedRun(context);
        long seed = newSeed != null ? newSeed : saved != null ? saved.seed() : GenWorlds.FIRST_SEED;
        long start = System.nanoTime();
        generated = GenWorlds.generate(seed);
        float ppu = r.pixelsPerUnit();
        map = generated.world(ppu);
        tiles = context.assets().get("map.gen_tiles", TiledMap.class);
        long mapsStart = System.nanoTime();
        for (WorldRoom room : map.rooms()) {
            roomMap(room);
        }
        long end = System.nanoTime();
        LOG.info(String.format(Locale.ROOT, "Gen world seed %d: %d rooms, %d attempts, checksum %016x;"
                + " generated and checked in %.2f ms, maps built in %.2f ms", seed, generated.rooms().size(),
                generated.attempts(), generated.checksum(), (mapsStart - start) / 1e6, (end - mapsStart) / 1e6));
        LOG.info("Gen order: " + String.join(" > ", generated.progression().order()));

        hero = context.prefabs().spawn(world, "hero", 0f, 0f);
        world.setName(hero, "hero");
        int camera = world.create();
        CameraFollow follow = world.add(camera, new CameraFollow());
        follow.target = world.ref(hero);
        follow.deadZone.set(0f, 0f, 2f, 2f);

        flags = new WorldFlags(context.events());
        gates = new Gates(flags);
        rooms = new RoomRunner(context, world, collision, map, hero, new Listener(r, context))
                .maps(this::roomMap).manageGroups(false).gates(gates).camera(r.camera(), follow);

        buildUi(context);
        WorldProgress progress = saved != null ? saved.progress().get("world", WorldProgress.CODEC, null) : null;
        if (saved != null && progress != null && map.room(progress.room()) != null) {
            if (saved.progress().has("flags")) {
                flags.load(saved.progress().child("flags"));
            }
            rooms.restore(progress);
            rooms.enter(progress.room(), progress.x(), progress.y());
            LOG.info("Gen continue seed " + seed + " in " + progress.room() + ", flags " + flags.keys());
        } else {
            rooms.enter(generated.startRoom(), generated.params().screenWidth / 2f + 0.5f, 3f);
        }
        abilities();
        if (walk) {
            walker = new GenWalk(generated);
            world.get(hero, PlatformerBody.class).locked = true;
            LOG.info("Gen walk started: " + walker.steps().size() + " steps");
        }
    }

    /** The saved run, or null (none, or unreadable). */
    private static LevelWorld savedRun(EngineContext context) {
        LoadResult loaded = context.saves().load(DemoMetroidvaniaGenGame.SLOT);
        if (!loaded.ok()) {
            return null;
        }
        try {
            return loaded.data().get("run", LevelWorld.CODEC, null);
        } catch (IllegalArgumentException e) {
            LOG.warn("Gen save: " + e.getMessage() + "; starting the first world");
            return null;
        }
    }

    /** A room's map, built once from the generated grid (the RoomMaps hook). */
    private TileMap roomMap(WorldRoom room) {
        return built.computeIfAbsent(room.name(), name -> TileMap.of(generated.tiledMap(name, tiles,
                GenWorlds.WALL_TILE, GenWorlds.PLATFORM_TILE), "gen." + name, map.pixelsPerUnit()));
    }

    private final class Listener implements RoomListener {
        private final Renderer renderer;
        private final EngineContext context;

        Listener(Renderer renderer, EngineContext context) {
            this.renderer = renderer;
            this.context = context;
        }

        @Override
        public void roomEntered(WorldRoom room, TileMap tileMap) {
            renderers.put(tileMap, new TileMapRenderer(tileMap, renderer, context.time()).attachTo(sprites));
            status();
            LOG.info("Gen enter " + room.name() + " (" + rooms.progress().visited().size() + " of "
                    + map.rooms().size() + " visited)");
        }

        @Override
        public void roomLeft(WorldRoom room, TileMap tileMap) {
            TileMapRenderer old = renderers.remove(tileMap);
            if (old != null) {
                sprites.removeLayerContent(old);
            }
        }

        @Override
        public void exitBlocked(ExitBlocked blocked) {
            StringBuilder sb = new StringBuilder("Locked: ");
            for (int i = 0; i < blocked.missing().size(); i++) {
                sb.append(i > 0 ? ", " : "").append(GenWorlds.describe(blocked.missing().get(i)));
            }
            show(sb.toString());
            LOG.info("Gen blocked in " + blocked.room() + ": " + blocked.missing());
        }

        @Override
        public void granted(Granted granted) {
            show("Got " + GenWorlds.describe(granted.grants()) + "!");
            abilities();
            LOG.info("Gen granted " + granted.grants() + " in " + granted.room());
        }
    }

    /** The hero's body follows the flags: air jump with the boots, dash with the orb. */
    private void abilities() {
        PlatformerBody body = world().get(hero, PlatformerBody.class);
        body.airJumps = gates.open(GenWorlds.DOUBLE_JUMP) ? 1 : 0;
        body.dash = gates.open(GenWorlds.DASH);
        StringBuilder sb = new StringBuilder();
        if (body.airJumps > 0) {
            sb.append("Jump x2  ");
        }
        if (body.dash) {
            sb.append("Dash  ");
        }
        int keys = gates.keys(GenWorlds.RED_KEY);
        if (keys > 0) {
            sb.append("Key x").append(keys);
        }
        items.setText(sb.length() == 0 ? "No items" : sb.toString().trim());
    }

    private void show(String text) {
        message.setText(text);
        messageLeft = MESSAGE_SECONDS;
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        cover = new Image(ui.skin().newDrawable("white", Color.BLACK));
        cover.setFillParent(true);
        cover.getColor().a = 0f;
        cover.setTouchable(Touchable.disabled);
        ui.stage().addActor(cover);
        Table root = ui.root();
        root.top().left().pad(4f);
        status = new Label("", ui.skin());
        root.add(status).left().row();
        items = new Label("", ui.skin());
        items.setColor(0.7f, 0.9f, 1f, 1f);
        root.add(items).left().row();
        message = new Label("", ui.skin());
        message.setColor(1f, 0.85f, 0.4f, 1f);
        root.add(message).left().row();
        list = new Label(orderText(), ui.skin());
        list.setColor(1f, 1f, 1f, 0.8f);
        list.setVisible(false);
        root.add(list).left().row();
        boolean android = Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = walk ? "Scripted run" : android ? "A jump  B dash  S save  L list  N new"
                : "Arrows Space X  F5 save  L list  N new";
        root.add(new Label(hint, ui.skin())).expand().bottom().left();
    }

    /** The check's order of discovery, shortened for the screen. */
    private String orderText() {
        List<String> order = generated.progression().order();
        StringBuilder sb = new StringBuilder("Order of discovery:\n");
        for (String o : order) {
            if (o.startsWith("take ")) {
                int in = o.lastIndexOf(" in ");
                sb.append(" take ").append(GenWorlds.describe(o.substring(5, in))).append(" in ")
                        .append(o.substring(in + 4)).append('\n');
            } else if (o.startsWith("open ")) {
                int colon = o.indexOf(": ");
                sb.append(" open ").append(GenWorlds.describe(o.substring(5, colon < 0 ? o.length() : colon)))
                        .append('\n');
            }
        }
        return sb.append(" goal in ").append(generated.goalRoom()).append(" - finishable").toString();
    }

    private void status() {
        WorldProgress p = rooms.progress();
        status.setText(String.format(Locale.ROOT, "Seed %d  %s  %d/%d%s", generated.seed(), p.room(),
                p.visited().size(), map.rooms().size(), goalReached ? "  GOAL!" : ""));
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
            return;
        }
        float raw = context().time().unscaledDelta();
        if (walker != null) {
            if (!walker.done()) {
                frameMax = Math.max(frameMax, raw);
                PlatformerBody body = world().get(hero, PlatformerBody.class);
                body.vx = 0f;
                body.vy = 0f;
                walker.update(rooms, gates, world(), hero);
            }
        } else if (!rooms.busy()) {
            if (input.justPressed("save")) {
                save();
            } else if (input.justPressed("list")) {
                list.setVisible(!list.isVisible());
            } else if (input.justPressed("new")) {
                context().saves().delete(DemoMetroidvaniaGenGame.SLOT);
                context().scenes().replace(new GenScene(false, System.nanoTime() & 0xFFFFFFL));
                return;
            }
        }
        rooms.update(raw);
        cover.getColor().a = rooms.cover();
        checkGoal();
        if (messageLeft > 0f && (messageLeft -= raw) <= 0f) {
            message.setText("");
        }
    }

    private void checkGoal() {
        if (goalReached || rooms.busy() || rooms.room() == null
                || !rooms.room().name().equals(generated.goalRoom())) {
            return;
        }
        Transform t = world().get(hero, Transform.class);
        for (RoomObject o : generated.objects(rooms.room())) {
            if ("goal".equals(o.name()) && Math.abs(t.position.x - o.x()) < 1f && Math.abs(t.position.y - o.y()) < 1.5f) {
                goalReached = true;
                show("Goal reached!");
                status();
                LOG.info(String.format(Locale.ROOT, "Gen goal reached in %s: %d of %d rooms visited, flags %s%s",
                        rooms.room().name(), rooms.progress().visited().size(), map.rooms().size(), flags.keys(),
                        walker != null ? String.format(Locale.ROOT, ", longest frame %.1f ms", frameMax * 1000f)
                                : ""));
            }
        }
    }

    private void save() {
        LevelWorld run = new LevelWorld("rooms_world", generated.seed());
        run.progress().put("world", rooms.progress(), WorldProgress.CODEC);
        SaveData f = new SaveData();
        flags.save(f);
        run.progress().set("flags", f);
        SaveData data = new SaveData();
        data.put("run", run, LevelWorld.CODEC);
        WorldProgress p = rooms.progress();
        context().saves().save(DemoMetroidvaniaGenGame.SLOT, new SlotMeta("gen", 0f, "Seed " + generated.seed()
                + ", " + p.room()), data);
        show("Saved");
        LOG.info("Gen saved seed " + generated.seed() + " in " + p.room() + ", flags " + flags.keys());
    }

    @Override
    protected void exit() {
        rooms.dispose();
    }
}
