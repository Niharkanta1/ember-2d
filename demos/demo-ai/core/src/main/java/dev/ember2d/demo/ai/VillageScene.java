package dev.ember2d.demo.ai;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.climate.Climate;
import dev.ember2d.climate.GameClock;
import dev.ember2d.climate.PrecipitationLayer;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.debug.AiDebugSystem;
import dev.ember2d.kit.ai.schedule.Schedule;
import dev.ember2d.kit.ai.tree.Say;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.Text;
import dev.ember2d.render.TextAlign;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.HashMap;
import java.util.Map;

/**
 * The village (F-038, I-1070): eight villagers live their day on three maps (town, farm, mill) from their routines in
 * {@code assets/ai/*.routine.json}: wake, breakfast, work, lunch at the inn, visits, dinner and sleep; on rainy days
 * the farmer and the fisher work indoors and everyone turns in early; the Saturday market fills the town's stalls;
 * the spring fair (a special day of the calendar) gathers everyone on the square. Only the shown map's villagers are
 * entities: the others are simulated from their routines and walk in through the door when their day brings them. The
 * buttons switch maps (leaving one and coming back puts everyone where their day says), change the clock's speed,
 * bring rain, skip to the next day or the fair, and talk to a villager (an interrupt; the routine then resumes).
 */
final class VillageScene extends Scene {

    static final float[] SPEEDS = {2f, 10f, 30f, 60f};
    private static int speed = 1;

    private final String mapId;
    private World world;
    private Input input;
    private Climate climate;
    private Village village;
    private VillageMap here;
    private Family people;
    private Label status;
    private Label note;
    private float noteTime;
    private float arrivalsIn;
    private final Map<Integer, Float> talking = new HashMap<>();
    private final StringBuilder line = new StringBuilder();
    /** The fixed-step phase (schedules, trees, steering, movement) averaged over a second, for the status line. */
    private long fixedNanos;
    private int fixedFrames;
    private float fixedMillis;
    private float fixedClock;

    VillageScene(String mapId) {
        this.mapId = mapId;
    }

    @Override
    protected String assetGroup() {
        return "village";
    }

    @Override
    protected void enter(EngineContext context) {
        world = world();
        input = context.input();
        climate = context.climate();
        float ppu = context.renderer().pixelsPerUnit();
        village = Village.of(context, context.assets(), climate, context.flags(), ppu);
        climate.clock().setSpeed(SPEEDS[speed]);
        context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT),
                new RenderLayer("labels", SortMode.NONE), new RenderLayer("weather", SortMode.NONE));
        TileMap map = TileMap.load(context.assets(), "map." + mapId, ppu);
        here = new VillageMap(world, mapId, village, context.assets(), context.prefabs(), context.events(),
                context.time(), map.collision(), input);
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TileMapRenderer(map, context.renderer(), context.time()).attachTo(sprites);
        new TextRenderer(world, context.renderer(), context.assets(), context.time()).attachTo(sprites);
        boolean android = Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android;
        sprites.addLayerContent(new PrecipitationLayer(climate, context.assets(), "weather",
                android ? PrecipitationLayer.MOBILE_LIMIT / 2 : 1200));
        world.addSystem(new AiDebugSystem(world, context.debug()));
        context.renderer().camera().position.set(map.worldWidth() / 2f, map.worldHeight() / 2f);
        people = world.family(Schedule.class);
        context.events().on(Say.class, e -> {
            Text t = world.get(e.agent(), Text.class);
            if (t != null) {
                t.text = e.text();
                talking.put(e.agent(), e.seconds());
            }
        });
        buildUi(context);
        arrive();
    }

    /** Spawns the villagers due here and dresses them: their own sprite and a label. */
    private void arrive() {
        IntArray spawned = here.arrivals();
        for (int i = 0; i < spawned.size; i++) {
            int e = spawned.get(i);
            String who = world.get(e, Schedule.class).character;
            world.get(e, Sprite.class).regionId = "atlas.ai/" + who;
            Text label = world.add(e, new Text());
            label.font = "font.pixel";
            label.align = TextAlign.CENTER;
            label.layer = "labels";
            label.offset.set(0f, 1.4f);
            label.color.set(1f, 0.9f, 0.6f, 1f);
        }
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        Table top = new Table();
        status = new Label("", ui.skin());
        note = new Label("", ui.skin());
        top.add(status).left().row();
        top.add(note).left();
        ui.root().top().left().pad(4f);
        ui.root().add(top).expand().top().left().row();
        Table buttons = new Table();
        for (String m : Village.MAPS) {
            button(buttons, Character.toUpperCase(m.charAt(0)) + m.substring(1), () -> go(m));
        }
        button(buttons, "Speed", this::nextSpeed);
        button(buttons, "Rain", this::toggleRain);
        button(buttons, "Day+", () -> climate.clock().advanceDays(1));
        button(buttons, "Fair", this::fairDay);
        button(buttons, "Talk", this::talk);
        button(buttons, "AI", () -> context().debug().toggle());
        button(buttons, "Menu", () -> context().scenes().replace(new MenuScene(), Transition.fade(0.3f)));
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

    private void show(String text) {
        note.setText(text);
        noteTime = 3f;
    }

    private void go(String map) {
        if (!map.equals(mapId)) {
            context().scenes().replace(new VillageScene(map), Transition.fade(0.3f));
        }
    }

    private void nextSpeed() {
        speed = (speed + 1) % SPEEDS.length;
        climate.clock().setSpeed(SPEEDS[speed]);
        show("Clock: " + (int) SPEEDS[speed] + " game minutes a second");
    }

    private void toggleRain() {
        if ("rain".equals(climate.weather().forced())) {
            climate.weather().release();
            show("Weather: the forecast");
        } else {
            climate.weather().force("rain", 10f);
            show("Rain: outdoor work moves indoors");
        }
    }

    private void fairDay() {
        GameClock clock = climate.clock();
        int year = clock.year() + (clock.seasonIndex() > 0 || clock.day() >= 4 ? 1 : 0);
        clock.set(year, 0, 4, 9 * 60 + 30);
        show("The spring fair: everyone to the square");
    }

    /** Talks to the villager nearest the middle of the map: an interrupt; its routine resumes afterwards. */
    private void talk() {
        IntArray list = people.entities();
        int best = World.NONE;
        float bestD = Float.MAX_VALUE;
        Vector2 middle = context().renderer().camera().position;
        for (int i = 0; i < list.size; i++) {
            float d = world.get(list.get(i), Transform.class).position.dst2(middle);
            if (d < bestD) {
                bestD = d;
                best = list.get(i);
            }
        }
        if (best == World.NONE) {
            show("Nobody here to talk to");
            return;
        }
        Blackboard board = world.get(best, Blackboard.class);
        board.set(board.key("talk"), true);
        show("Talking to " + world.get(best, Schedule.class).character);
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            context().scenes().replace(new MenuScene(), Transition.fade(0.3f));
            return;
        }
        if ((arrivalsIn -= delta) <= 0f) {
            arrivalsIn = 0.5f;
            arrive();
        }
        IntArray list = people.entities();
        for (int i = 0; i < list.size; i++) {
            int e = list.get(i);
            Text t = world.get(e, Text.class);
            if (t == null) {
                continue;
            }
            Float left = talking.get(e);
            if (left != null) {
                if (left - delta > 0f) {
                    talking.put(e, left - delta);
                    continue;
                }
                talking.remove(e);
            }
            Schedule s = world.get(e, Schedule.class);
            t.text = s.character + ": " + (s.activity == null ? "" : s.activity);
        }
        noteTime -= delta;
        if (noteTime <= 0f) {
            note.setText("");
        }
        fixedNanos += world.phaseNanos(dev.ember2d.core.Phase.FIXED);
        fixedFrames++;
        if ((fixedClock += delta) >= 1f) {
            fixedMillis = fixedNanos / 1e6f / fixedFrames;
            fixedNanos = 0;
            fixedFrames = 0;
            fixedClock = 0f;
        }
        GameClock clock = climate.clock();
        line.setLength(0);
        line.append(Character.toUpperCase(mapId.charAt(0))).append(mapId, 1, mapId.length()).append("  ")
                .append(clock.weekday()).append(' ');
        if (clock.hour() < 10) {
            line.append('0');
        }
        line.append(clock.hour()).append(':');
        if (clock.minute() < 10) {
            line.append('0');
        }
        line.append(clock.minute()).append("  ").append(clock.season()).append(' ').append(clock.day())
                .append("  ").append(climate.weather().current()).append("  x").append((int) SPEEDS[speed])
                .append("  ").append(list.size).append(" here  AI ")
                .append(Math.round(fixedMillis * 100f) / 100f).append(" ms");
        status.setText(line);
    }

    @Override
    protected void exit() {
        here.leave();
    }
}
