package dev.ember2d.demo.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.climate.Calendar;
import dev.ember2d.climate.GameClock;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.input.Input;
import dev.ember2d.kit.ai.schedule.Places;
import dev.ember2d.kit.ai.schedule.RoutineEntry;
import dev.ember2d.kit.ai.schedule.RoutineSet;
import dev.ember2d.kit.ai.schedule.Schedule;
import dev.ember2d.kit.ai.schedule.ScheduleClock;
import dev.ember2d.kit.ai.schedule.Where;
import dev.ember2d.save.WorldFlags;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The village's eight villagers, headless (F-038 acceptance 2, I-1070): the shipped routines, maps and calendar. Off
 * the shown map they are simulated from their routines; on the town map they walk there; a rainy day, the Saturday
 * market and the spring fair change their day; leaving the map and coming back puts them where their day says.
 */
class VillageScenarioTest {

    static final Path ASSETS = Path.of("assets");
    static final float STEP = 1f / 60f;

    final Map<String, String> manifest = new HashMap<>();
    final DefaultEventBus events = new DefaultEventBus(false);
    final Assets assets;
    final TimeState time = new TimeState(STEP);
    final GameClock clock;
    final WorldFlags flags = new WorldFlags(events);
    String weather = "clear";
    final Places places = new Places();
    final Map<String, TileGrid> grids = new HashMap<>();
    final Village village;
    final Input input;

    VillageScenarioTest() {
        for (JsonValue e = json("manifest.json").get("assets").child; e != null; e = e.next) {
            manifest.put(e.getString("id"), e.getString("path"));
        }
        assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> json(manifest.get((String) args[0]));
                    case "contains", "isLoaded" -> manifest.containsKey((String) args[0]);
                    case "path" -> manifest.getOrDefault((String) args[0], (String) args[0]);
                    case "generation" -> 0;
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
        input = (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
                (proxy, method, args) -> method.getName().equals("axis2") ? ((Vector2) args[1]).setZero()
                        : method.getReturnType() == boolean.class ? false
                        : method.getReturnType() == float.class ? 0f : null);
        clock = new GameClock(Calendar.parse(json("climate/calendar.json"), "climate/calendar.json"), events);
        for (String map : Village.MAPS) {
            readMap(map);
        }
        village = new Village(assets, new ScheduleClock(clock, () -> weather, flags), places);
        events.beginFrame();
    }

    static JsonValue json(String path) {
        try {
            return new JsonReader().parse(Files.readString(ASSETS.resolve(path)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A shipped map's walls (row 0 of the CSV is the top) and its place objects, as the loader would read them. */
    void readMap(String map) {
        try {
            String tmx = Files.readString(ASSETS.resolve("maps/" + map + ".tmx"));
            Matcher size = Pattern.compile("<map [^>]*width=\"(\\d+)\" height=\"(\\d+)\"").matcher(tmx);
            assertThat(size.find()).isTrue();
            int w = Integer.parseInt(size.group(1));
            int h = Integer.parseInt(size.group(2));
            Matcher walls = Pattern.compile("name=\"walls\".*?<data encoding=\"csv\">(.*?)</data>", Pattern.DOTALL)
                    .matcher(tmx);
            assertThat(walls.find()).isTrue();
            String[] cells = walls.group(1).trim().split("[,\\s]+");
            TileGrid g = new TileGrid(w, h, 1f, 1f);
            for (int i = 0; i < cells.length; i++) {
                if (!cells[i].equals("0")) {
                    g.setSolid(i % w, h - 1 - i / w, true);
                }
            }
            grids.put(map, g);
            Matcher m = Pattern.compile("name=\"([^\"]+)\" type=\"place\" x=\"(\\d+)\" y=\"(\\d+)\">"
                    + "(?:<properties><property name=\"radius\" type=\"float\" value=\"([0-9.]+)\"/>)?").matcher(tmx);
            while (m.find()) {
                places.add(m.group(1), map, Integer.parseInt(m.group(2)) / 16f,
                        h - Integer.parseInt(m.group(3)) / 16f, m.group(4) == null ? 0f : Float.parseFloat(m.group(4)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Spring of year 1: day 1 is a Monday, day 4 the fair, day 6 a Saturday. */
    void at(int day, int hour, int minute) {
        clock.set(1, 0, day, hour * 60 + minute);
    }

    RoutineSet routine(String villager) {
        return village.routines.routine("ai/" + villager + ".routine");
    }

    Vector2 place(String id) {
        return places.find(id, new Vector2());
    }

    @Test
    void theVillageDataLoads() {
        assertThat(places.ids()).hasSize(32);
        for (String v : Village.VILLAGERS) {
            RoutineSet set = routine(v);
            assertThat(set.routineCount()).as(v).isEqualTo(4);
            village.routines.checkPlaces("ai/" + v + ".routine", places);
        }
        assertThat(clock.weekday()).isEqualTo("mon");
        at(6, 10, 0);
        assertThat(clock.weekday()).isEqualTo("sat");
        at(4, 10, 0);
        assertThat(clock.isSpecialDay("spring_fair")).isTrue();
    }

    @Test
    void offTheMapEveryVillagerIsAtEachEntrysPlaceOnTime() {
        Where w = new Where();
        int checked = 0;
        for (String v : Village.VILLAGERS) {
            RoutineSet.Routine day = routine(v).routine(3);   // the default day
            for (int i = 0; i < day.size(); i++) {
                RoutineEntry e = day.entry(i);
                int minute = Math.round(e.at) + 45;   // walking takes at most half an hour of game time at x2
                clock.setSpeed(2f);
                at(1, minute / 60 % 24, minute % 60);
                village.residents.where(v, w);
                assertThat(w.activity).as(v + " at " + e.time()).isEqualTo(e.activity);
                assertThat(w.moving).as(v + " arrived for " + e.activity).isFalse();
                assertThat(w.map).isEqualTo(places.mapOf(e.place));
                assertThat(new Vector2(w.x, w.y)).as(v + " " + e.activity).isEqualTo(place(e.place));
                checked++;
            }
        }
        assertThat(checked).isEqualTo(64);
    }

    @Test
    void rainSendsOutdoorWorkIndoorsAndTheMarketAndFairChangeTheDay() {
        Where w = new Where();
        at(1, 10, 0);
        assertThat(village.residents.where("ada", w).activity).isEqualTo("work");
        assertThat(new Vector2(w.x, w.y)).isEqualTo(place("farm/field"));
        weather = "rain";
        village.residents.where("ada", w);
        assertThat(new Vector2(w.x, w.y)).as("in the barn").isEqualTo(place("farm/barn"));
        assertThat(village.residents.where("eve", w).map).isEqualTo("town");
        assertThat(new Vector2(w.x, w.y)).as("plays in the inn").isEqualTo(place("town/inn_table4"));
        at(1, 21, 30);
        assertThat(village.residents.where("robin", w).activity).as("early to bed").isEqualTo("sleep");
        weather = "clear";

        at(6, 10, 30);   // Saturday market: three stalls in town, the farmer at one
        assertThat(village.residents.where("robin", w).activity).isEqualTo("market");
        assertThat(new Vector2(w.x, w.y)).isEqualTo(place("town/stall1"));
        village.residents.where("ada", w);
        assertThat(w.map).isEqualTo("town");
        assertThat(new Vector2(w.x, w.y)).isEqualTo(place("town/stall3"));

        at(4, 12, 0);   // the spring fair: all eight on the square
        for (String v : Village.VILLAGERS) {
            village.residents.where(v, w);
            assertThat(w.activity).as(v).isEqualTo("fair");
            assertThat(w.map).as(v).isEqualTo("town");
            assertThat(new Vector2(w.x, w.y)).as(v).isEqualTo(place("town/square"));
        }
    }

    /** The town with its villagers walking; the clock runs with the steps. */
    final class Town {
        final World world = new World(false);
        final VillageMap map;

        Town() {
            ComponentRegistry registry = new ComponentRegistry();
            new DemoAiComponents().register(registry);
            map = new VillageMap(world, "town", village, assets, new PrefabLibrary(registry, assets, events), events,
                    time, grids.get("town"), input);
        }

        void steps(int n) {
            for (int i = 0; i < n; i++) {
                clock.update(STEP);
                world.runPhase(Phase.FIXED, time);
                events.flush();
                if (i % 30 == 0) {
                    map.arrivals();
                }
            }
        }

        /** Town villagers not within 1 tile (or the place's area) of their entry's place, as "name activity". */
        List<String> astray() {
            List<String> out = new ArrayList<>();
            IntArray list = world.family(Schedule.class).entities();
            Where w = new Where();
            for (int i = 0; i < list.size; i++) {
                int e = list.get(i);
                Schedule s = world.get(e, Schedule.class);
                RoutineSet set = routine(s.character);
                village.residents.where(s.character, w);
                RoutineEntry entry = set.routine(w.routine).entry(w.entry);
                if (!"town".equals(places.mapOf(entry.place))) {
                    continue;   // on the way out
                }
                float slack = 1f + Math.max(entry.radius, places.radius(entry.place));
                Vector2 p = world.get(e, Transform.class).position;
                if (p.dst(place(entry.place)) > slack) {
                    out.add(s.character + " " + entry.activity + " at " + p + ", place " + place(entry.place));
                }
            }
            return out;
        }
    }

    @Test
    void aFullDayInTownWalksEveryoneToTheirPlaces() {
        clock.setSpeed(2f);   // a game hour in 30 seconds
        at(1, 5, 0);
        Town town = new Town();
        town.map.arrivals();
        int[] checks = {6 * 60 + 40, 8 * 60 + 40, 11 * 60, 12 * 60 + 40, 15 * 60, 18 * 60 + 40, 20 * 60 + 40,
            23 * 60};
        List<String> problems = new ArrayList<>();
        int seen = 0;
        for (int check : checks) {
            while (clock.minuteOfDay() < check) {
                town.steps(60);
            }
            problems.addAll(town.astray());
            seen = Math.max(seen, town.world.family(Schedule.class).size());
        }
        assertThat(problems).as("everyone where their day says").isEmpty();
        assertThat(seen).as("the town's five plus visitors").isGreaterThanOrEqualTo(6);
    }

    @Test
    void leavingTheMapAndComingBackPutsVillagersWhereTheirDaySays() {
        clock.setSpeed(2f);
        at(1, 11, 30);
        Town town = new Town();
        town.map.arrivals();
        town.steps(60 * 60);   // an hour of game time
        town.map.leave();

        at(1, 15, 0);   // three hours later, back in town
        Town again = new Town();
        IntArray back = again.map.arrivals();
        assertThat(back.size).isEqualTo(5);
        assertThat(again.astray()).isEmpty();
        Where w = new Where();
        for (int i = 0; i < back.size; i++) {
            int e = back.get(i);
            String who = again.world.get(e, Schedule.class).character;
            village.residents.where(who, w);
            assertThat(again.world.get(e, Transform.class).position.dst(w.x, w.y)).as(who).isLessThan(1f);
        }
    }
}
