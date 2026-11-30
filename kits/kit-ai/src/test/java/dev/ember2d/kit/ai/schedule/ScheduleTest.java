package dev.ember2d.kit.ai.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.climate.Calendar;
import dev.ember2d.climate.GameClock;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.kit.ai.AiDataException;
import dev.ember2d.kit.ai.AiKit;
import dev.ember2d.kit.ai.AiLibrary;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.kit.ai.ThinkSystem;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import dev.ember2d.kit.ai.tree.Behaviour;
import dev.ember2d.kit.ai.tree.BehaviourSystem;
import dev.ember2d.kit.ai.tree.Mover;
import dev.ember2d.kit.ai.tree.TreeLibrary;
import dev.ember2d.save.SaveData;
import dev.ember2d.save.WorldFlags;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Schedules: routines, conditions, places, the schedule system, off-screen residents, saves (F-038, I-1060). */
class ScheduleTest {

    static final class FakeAssets implements Assets {
        final Map<String, JsonValue> files = new LinkedHashMap<>();

        void put(String id, String json) {
            files.put(id, new JsonReader().parse(json));
        }

        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(files.get(id));
        }

        @Override
        public TextureRegion region(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return files.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return files.containsKey(id);
        }

        @Override
        public int generation() {
            return 0;
        }

        @Override
        public String path(String id) {
            return id + ".json";
        }
    }

    /** Moves agents only when told to: {@link #finish} puts each at its target. */
    static final class StepMover implements Mover {
        final World world;
        final Map<Integer, Vector2> targets = new HashMap<>();

        StepMover(World world) {
            this.world = world;
        }

        @Override
        public void moveTo(int agent, float x, float y, float speedScale) {
            targets.put(agent, new Vector2(x, y));
        }

        @Override
        public boolean arrived(int agent) {
            Vector2 t = targets.get(agent);
            return t == null || world.get(agent, Transform.class).position.dst(t) < 0.1f;
        }

        @Override
        public void stop(int agent) {
            targets.remove(agent);
        }

        void finish(int agent) {
            Vector2 t = targets.get(agent);
            if (t != null) {
                world.get(agent, Transform.class).teleport(t.x, t.y);
            }
        }
    }

    static final String CALENDAR = """
            {"version": 1, "minutesPerSecond": 6,
             "seasons": [{"name": "spring", "days": 7, "sunrise": "06:00", "sunset": "20:00"},
                         {"name": "summer", "days": 7, "sunrise": "05:30", "sunset": "21:00"}],
             "weekdays": ["mon", "tue", "wed", "thu", "fri", "sat", "sun"],
             "start": {"year": 1, "season": "spring", "day": 1, "time": "06:00"},
             "special": [{"id": "market", "season": "spring", "day": 3}]}
            """;

    static final String ROBIN = """
            {"version": 1, "character": "robin", "home": "town", "speed": 2,
             "routines": [
               {"when": {"festival": "market"}, "entries": [
                  {"at": "08:00", "do": "sell", "place": "town/square"},
                  {"at": "20:00", "do": "sleep", "place": "home/bed"}]},
               {"when": {"weather": ["rain", "storm"]}, "entries": [
                  {"at": "07:00", "do": "read", "place": "home/chair"},
                  {"at": "21:00", "do": "sleep", "place": "home/bed"}]},
               {"when": {"weekday": "sun", "notFlag": "busy"}, "entries": [
                  {"at": "10:00", "do": "walk", "place": "town/square", "tree": "ai/stroll", "radius": 3},
                  {"at": "20:00", "do": "sleep", "place": "home/bed"}]},
               {"when": "default", "entries": [
                  {"at": "06:00", "do": "wake", "place": "home/bed"},
                  {"at": "09:00", "do": "work", "place": "town/shop", "anim": "sweep"},
                  {"at": "18:00", "do": "visit", "place": "farm/barn"},
                  {"at": "22:00", "do": "sleep", "place": "home/bed"}]}],
             "interrupts": [{"when": {"condition": "check", "slot": "talk", "is": true}, "tree": "ai/talk"}]}
            """;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(1f / 60f);
    final FakeAssets assets = new FakeAssets();
    final ActionRegistry registry = new ActionRegistry();
    final GameClock clock = new GameClock(Calendar.parse(new JsonReader().parse(CALENDAR), "calendar.json"), events);
    final WorldFlags flags = new WorldFlags(events);
    String weather = "clear";
    final ScheduleClock day = new ScheduleClock(clock, () -> weather, flags);
    final ScheduleLibrary routines = new ScheduleLibrary(assets, registry);
    final Places places = new Places();
    final AiLibrary layouts = new AiLibrary(assets);
    final List<Object> seen = new ArrayList<>();

    ScheduleTest() {
        assets.put("ai/robin.routine", ROBIN);
        assets.put("ai/villager.board", """
                {"version": 1, "slots": {"place_point": "point", "place_radius": "float", "talk": "bool"}}
                """);
        assets.put("ai/stroll", "{\"version\": 1, \"root\": {\"action\": \"wait\", \"seconds\": 1}}");
        assets.put("ai/talk", "{\"version\": 1, \"root\": {\"action\": \"wait\", \"seconds\": 2}}");
        places.add("home/bed", "town", 2f, 2f, 0f)
                .add("home/chair", "town", 3f, 2f, 0f)
                .add("town/shop", "town", 12f, 2f, 0f)
                .add("town/square", "town", 6f, 8f, 4f)
                .add("town/door", "town", 20f, 5f, 0f)
                .add("farm/door", "farm", 0f, 5f, 0f)
                .add("farm/barn", "farm", 10f, 5f, 0f);
        events.onGlobal(RoutineActivity.class, seen::add);
        events.onGlobal(ResidentLeft.class, seen::add);
        events.beginFrame();
    }

    /** Monday of the first week (day 1 of spring is a Monday), at a time. */
    void at(int dayOfSeason, int hour, int minute) {
        clock.set(1, 0, dayOfSeason, hour * 60 + minute);
    }

    @Test
    void routinesParseAndReportEveryProblemWithItsPath() {
        RoutineSet set = routines.routine("ai/robin.routine");
        assertThat(set.character()).isEqualTo("robin");
        assertThat(set.routineCount()).isEqualTo(4);
        assertThat(set.routine(3).entry(1).time()).isEqualTo("09:00");
        assertThat(set.places()).containsExactly("town/square", "home/bed", "home/chair", "town/shop", "farm/barn");
        routines.checkPlaces("ai/robin.routine", places);

        assets.put("ai/bad.routine", """
                {"version": 1, "speed": -1,
                 "routines": [{"when": {"moon": "full"}, "entries": [
                    {"at": "09:00", "do": "a", "place": "x"}, {"at": "08:00", "do": "b"}, {"at": "25:00", "place": "y",
                     "colour": 1}]},
                  {"when": "always", "entries": []}],
                 "interrupts": [{"when": {"condition": "nope"}, "tree": "t"}]}
                """);
        AiDataException e = catchThrowableOfType(AiDataException.class, () -> routines.routine("ai/bad.routine"));
        assertThat(e.problems()).contains(
                "character: required, the character's ID",
                "speed: must be > 0",
                "routines[0].when.moon: unknown condition (conditions: [festival, weather, season, weekday, flag, "
                        + "notFlag])",
                "routines[0].entries[1].at: times must be in order (08:00 is not after the entry before)",
                "routines[0].entries[1].place: required, a place ID",
                "routines[0].entries[2].colour: unknown field (fields: [at, do, place, tree, anim, radius])",
                "routines[0].entries[2].at: must be a time \"HH:MM\" (00:00 to 23:59)",
                "routines[0].entries[2].do: required, the activity's name",
                "routines[1].when: the only word allowed is \"default\"",
                "routines[1].entries: must be a non-empty array");
        assertThat(e.problems()).anyMatch(p -> p.startsWith("interrupts[0].when: must be {\"condition\": name"));
        assertThat(e).hasMessageContaining("ai/bad.routine.json");

        Places none = new Places();
        assertThat(catchThrowableOfType(AiDataException.class, () -> routines.checkPlaces("ai/robin.routine", none))
                .problems()).contains("routines[0].entries[0].place: unknown place \"town/square\"");
    }

    @Test
    void theRoutineFollowsFestivalWeatherWeekdayFlagsAndDefault() {
        RoutineSet set = routines.routine("ai/robin.routine");
        at(1, 10, 0);   // Monday
        assertThat(set.pick(day)).isEqualTo(3);
        weather = "rain";
        assertThat(set.pick(day)).as("rain beats the weekday").isEqualTo(1);
        weather = "clear";
        at(3, 10, 0);
        assertThat(set.pick(day)).as("market day").isEqualTo(0);
        at(7, 10, 0);
        assertThat(clock.weekday()).isEqualTo("sun");
        assertThat(set.pick(day)).isEqualTo(2);
        flags.set("busy", true);
        assertThat(set.pick(day)).as("a busy Sunday is a normal day").isEqualTo(3);

        RoutineSet.Routine normal = set.routine(3);
        assertThat(normal.entryAt(5 * 60)).as("before the first entry: last night's").isEqualTo(3);
        assertThat(normal.entryAt(6 * 60)).isZero();
        assertThat(normal.entryAt(17 * 60 + 59)).isEqualTo(1);
        assertThat(normal.entryAt(23 * 60)).isEqualTo(3);
    }

    @Test
    void residentsAreWhereTheirDaySaysOnAndOffTheMap() {
        clock.setSpeed(6f);   // 6 game minutes a second: 2 units a second is a unit every 3 minutes
        Residents residents = new Residents(routines, places, day);
        residents.add("robin", "ai/robin.routine", "town");
        Where w = new Where();
        at(1, 8, 0);
        assertThat(residents.where("robin", w).activity).isEqualTo("wake");
        assertThat(w.map).isEqualTo("town");
        assertThat(w.x).isEqualTo(2f);
        assertThat(w.moving).isFalse();

        at(1, 9, 3);   // left the bed at 9:00 for the shop 10 units away: 3 minutes is 1 unit
        residents.where("robin", w);
        assertThat(w.activity).isEqualTo("work");
        assertThat(w.moving).isTrue();
        assertThat(w.x).isCloseTo(3f, within(1e-3f));
        at(1, 9, 45);
        assertThat(residents.where("robin", w).moving).isFalse();
        assertThat(w.x).isEqualTo(12f);

        at(1, 18, 12);   // to the barn on the farm: shop to the town door is 8.5 units (25.6 minutes)
        residents.where("robin", w);
        assertThat(w.map).isEqualTo("town");
        assertThat(w.moving).isTrue();
        at(1, 18, 40);   // through the farm's door, 10 units to the barn
        residents.where("robin", w);
        assertThat(w.map).isEqualTo("farm");
        assertThat(w.x).isBetween(0f, 10f);
        at(1, 19, 30);
        assertThat(residents.where("robin", w).x).isEqualTo(10f);
        assertThat(w.map).isEqualTo("farm");
    }

    /** A world with a villager running the schedule (the think rate set high, so one step thinks). */
    final class Village {
        final StepMover mover = new StepMover(world);
        final ScheduleSystem schedule = new ScheduleSystem(world, routines, places, day, events);
        final ThinkSystem think = new ThinkSystem(world, layouts, time, events);
        final TreeLibrary trees = new TreeLibrary(assets, registry);
        final BehaviourSystem behaviours = new BehaviourSystem(world, trees, layouts, time, events);
        final Residents residents = new Residents(routines, places, day);
        final PrefabLibrary prefabs;

        Village() {
            assets.put("villager", """
                    {"version": 1, "components": {"Transform": {}, "Blackboard": {"layout": "ai/villager.board"},
                                                  "Brain": {"thinkHz": 60}}}
                    """);
            ComponentRegistry components = new ComponentRegistry();
            AiKit.register(components);

            prefabs = new PrefabLibrary(components, assets, events);
            schedule.setMover(mover);
            schedule.setResidents(residents);
            behaviours.setMover(mover);
            think.addThinker(schedule);
            world.addSystem(think);
            world.addSystem(schedule);
            world.addSystem(behaviours);
            residents.add("robin", "ai/robin.routine", "town", "villager");
        }

        void steps(int n) {
            for (int i = 0; i < n; i++) {
                world.runPhase(Phase.FIXED, time);
                events.flush();
            }
        }
    }

    @Test
    void aVillagerWalksToEachPlaceAndDoesItsActivity() {
        clock.setSpeed(6f);
        Village v = new Village();
        v.schedule.setMap("town");
        at(1, 8, 0);
        IntArray spawned = v.residents.spawnFor("town", world, v.prefabs);
        assertThat(spawned.size).isEqualTo(1);
        int robin = spawned.first();
        assertThat(world.get(robin, Transform.class).position).isEqualTo(new Vector2(2f, 2f));
        assertThat(v.residents.spawnFor("town", world, v.prefabs).size).as("spawned once").isZero();
        v.steps(2);
        Schedule s = world.get(robin, Schedule.class);
        assertThat(s.character).isEqualTo("robin");
        assertThat(s.activity).isEqualTo("wake");
        assertThat(s.phase).isEqualTo(Schedule.Phase.ACTIVITY);
        assertThat(seen).containsExactly(new RoutineActivity(robin, "robin", "wake", "home/bed", null));

        at(1, 9, 0);
        v.steps(2);
        assertThat(s.phase).isEqualTo(Schedule.Phase.GOING);
        assertThat(v.mover.targets.get(robin)).isEqualTo(new Vector2(12f, 2f));
        Blackboard board = world.get(robin, Blackboard.class);
        assertThat(board.getPoint(board.key("place_point"), new Vector2())).isEqualTo(new Vector2(12f, 2f));
        v.mover.finish(robin);
        v.steps(1);
        assertThat(s.phase).isEqualTo(Schedule.Phase.ACTIVITY);
        assertThat(seen.get(seen.size() - 1)).isEqualTo(new RoutineActivity(robin, "robin", "work", "town/shop",
                "sweep"));

        weather = "rain";   // the rainy-day routine takes over at once: reading at home
        v.steps(2);
        assertThat(s.activity).isEqualTo("read");
        assertThat(v.mover.targets.get(robin)).isEqualTo(new Vector2(3f, 2f));
        weather = "clear";

        at(7, 10, 0);   // Sunday stroll: the entry's tree runs at the square, with its radius
        v.steps(2);
        v.mover.finish(robin);
        v.steps(2);
        assertThat(world.get(robin, Behaviour.class).tree).isEqualTo("ai/stroll");
        assertThat(board.getFloat(board.key("place_radius"))).isEqualTo(3f);
    }

    @Test
    void anInterruptSuspendsTheRoutineAndItResumesWhereTheDayIs() {
        Village v = new Village();
        v.schedule.setMap("town");
        at(1, 9, 30);
        int robin = v.residents.spawnFor("town", world, v.prefabs).first();
        v.steps(2);
        v.mover.finish(robin);
        v.steps(1);
        Schedule s = world.get(robin, Schedule.class);
        assertThat(s.activity).isEqualTo("work");
        Blackboard board = world.get(robin, Blackboard.class);
        board.set(board.key("talk"), true);   // the player talks to robin
        v.steps(2);
        assertThat(s.phase).isEqualTo(Schedule.Phase.INTERRUPTED);
        assertThat(world.get(robin, Behaviour.class).tree).isEqualTo("ai/talk");
        board.set(board.key("talk"), false);
        at(1, 18, 30);   // talked for hours
        v.steps(60 * 2 + 5);   // the talk tree waits 2 s
        assertThat(s.phase).isNotEqualTo(Schedule.Phase.INTERRUPTED);
        assertThat(s.activity).as("resumes with the evening's entry").startsWith("visit");

        v.schedule.interrupt(robin, "ai/talk");
        assertThat(s.phase).isEqualTo(Schedule.Phase.INTERRUPTED);
        v.schedule.resume(robin);
        v.steps(2);
        assertThat(s.phase).isEqualTo(Schedule.Phase.LEAVING);
    }

    @Test
    void aVillagerLeavesThroughTheDoorAndIsNotSpawnedAgainThatEntry() {
        clock.setSpeed(6f);
        Village v = new Village();
        v.schedule.setMap("town");
        at(1, 17, 50);
        int robin = v.residents.spawnFor("town", world, v.prefabs).first();
        v.steps(2);
        v.mover.finish(robin);
        at(1, 18, 0);
        v.steps(2);
        Schedule s = world.get(robin, Schedule.class);
        assertThat(s.phase).isEqualTo(Schedule.Phase.LEAVING);
        assertThat(v.mover.targets.get(robin)).as("the town's door").isEqualTo(new Vector2(20f, 5f));
        v.mover.finish(robin);
        v.steps(2);
        assertThat(world.isAlive(robin)).isFalse();
        assertThat(seen.get(seen.size() - 1)).isEqualTo(new ResidentLeft(robin, "robin", "farm"));
        assertThat(v.residents.spawnFor("town", world, v.prefabs).size).as("gone for this entry").isZero();
        at(1, 18, 30);
        assertThat(v.residents.spawnFor("farm", world, v.prefabs).size).as("arrives on the farm").isEqualTo(1);
    }

    @Test
    void residentsSaveAndLoadTheirPositions() {
        Village v = new Village();
        v.schedule.setMap("town");
        at(1, 9, 30);
        int robin = v.residents.spawnFor("town", world, v.prefabs).first();
        world.get(robin, Transform.class).teleport(7f, 3f);   // somewhere on the way
        SaveData save = new SaveData();
        v.residents.save(save, world);
        assertThat(save.getInt("version", 0)).isEqualTo(Residents.SAVE_VERSION);
        SaveData r = save.child("robin");
        assertThat(r.getString("map", null)).isEqualTo("town");
        assertThat(r.getFloat("x", 0f)).isEqualTo(7f);
        assertThat(r.getInt("entry", -1)).isEqualTo(1);

        Residents loaded = new Residents(routines, places, day);
        loaded.add("robin", "ai/robin.routine", "town", "villager");
        loaded.load(SaveData.parse(save.toJson()));
        Where w = loaded.where("robin", new Where());
        assertThat(w.x).as("the saved spot while the saved entry runs").isEqualTo(7f);
        at(1, 18, 30);
        assertThat(loaded.where("robin", w).activity).isEqualTo("visit");
        assertThat(w.x).as("then the routine again").isNotEqualTo(7f);
    }

    @Test
    void wanderWalksToRandomSpotsAroundThePlace() {
        Village v = new Village();
        assets.put("ai/wander", "{\"version\": 1, \"root\": {\"action\": \"wander\", \"pause\": 1}}");
        int e = world.create();
        world.add(e, new Transform()).teleport(6f, 8f);
        Blackboard board = world.add(e, new Blackboard());
        board.layout = "ai/villager.board";
        layouts.bind(board);
        board.setPoint(board.key("place_point"), 6f, 8f);
        board.set(board.key("place_radius"), 4f);
        Behaviour b = world.add(e, new Behaviour());
        b.tree = "ai/wander";
        b.loop = false;
        v.steps(1);
        Vector2 target = v.mover.targets.get(e);
        assertThat(target).isNotNull();
        assertThat(target.dst(6f, 8f)).isLessThanOrEqualTo(4f);
        v.mover.finish(e);
        v.steps(70);   // a one second pause
        assertThat(b.isDone()).isTrue();
        assertThat(b.lastStatus()).isEqualTo(dev.ember2d.kit.ai.tree.Status.SUCCESS);
    }
}
