package dev.ember2d.demo.climate;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.climate.Climate;
import dev.ember2d.climate.ClimateSettings;
import dev.ember2d.climate.DayPhase;
import dev.ember2d.climate.DayPhaseChanged;
import dev.ember2d.climate.Seasonal;
import dev.ember2d.climate.Sky;
import dev.ember2d.climate.Weather;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.light.Light;
import dev.ember2d.light.LightOccluder;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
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
 * The climate demo's data, headless (F-039, I-1150): the calendar, sky and weather load against the manifest, a few
 * days run through every part of the day, the map's prefabs spawn with their seasonal looks and lights, the seasonal
 * tileset variants match the tileset, and the tour only names real seasons and weather.
 */
class ClimateDataSmokeTest {

    static final Path ASSETS = Path.of("assets");

    final Map<String, String> manifest = new HashMap<>();
    final DefaultEventBus events = new DefaultEventBus(false);
    final Assets assets;

    ClimateDataSmokeTest() {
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
    }

    static JsonValue json(String path) {
        try {
            return new JsonReader().parse(Files.readString(ASSETS.resolve(path)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void theClimateRunsThroughDaysOfEveryPart() {
        Climate climate = new Climate(ClimateSettings.fromPrefix("climate"), assets, events, new TimeState(1f / 60f));
        Sky sky = climate.sky();
        Weather weather = climate.weather();
        List<DayPhase> phases = new ArrayList<>();
        events.onGlobal(DayPhaseChanged.class, e -> phases.add(e.to));
        climate.clock().setSpeed(60f);   // a game hour per second
        float darkest = 1f;
        float brightest = 0f;
        events.beginFrame();
        for (int i = 0; i < 3 * 24 * 10; i++) {   // three days in tenths of an hour
            climate.update(0.1f);
            events.flush();
            darkest = Math.min(darkest, sky.ambientIntensity());
            brightest = Math.max(brightest, sky.ambientIntensity());
        }
        assertThat(phases).containsSubsequence(DayPhase.DUSK, DayPhase.NIGHT, DayPhase.DAWN, DayPhase.DAY,
                DayPhase.DUSK, DayPhase.NIGHT);
        assertThat(darkest).isLessThan(0.35f);
        assertThat(brightest).isGreaterThan(0.6f);
        assertThat(climate.clock().dayIndex()).isEqualTo(3);
        for (String type : tourWeathers()) {
            assertThat(weather.type(type)).as(type).isNotNull();
        }
        assertThat(weather.forecast(climate.clock().calendar().dayIndexOf(1, 2, 4)))
                .as("the harvest fair is never rainy").isEqualTo("clear");
    }

    List<String> tourWeathers() {
        List<String> out = new ArrayList<>();
        for (Tour.Stop s : Tour.STOPS) {
            if (s.weather() != null) {
                out.add(s.weather());
            }
            assertThat(s.season()).isBetween(0, 3);
        }
        for (String w : MeadowScene.WEATHERS) {
            if (w != null) {
                out.add(w);
            }
        }
        return out;
    }

    @Test
    void theMapsPrefabsSpawnWithTheirSeasonsAndLights() throws IOException {
        ComponentRegistry registry = new ComponentRegistry();
        new DemoClimateComponents().register(registry);
        PrefabLibrary prefabs = new PrefabLibrary(registry, assets, events);
        World world = new World(false);
        String tmx = Files.readString(ASSETS.resolve("maps/meadow.tmx"));
        Matcher m = Pattern.compile("type=\"([a-z]+)\"").matcher(tmx);
        int count = 0;
        while (m.find()) {
            int e = prefabs.spawn(world, m.group(1), 0f, 0f);
            count++;
            if (m.group(1).equals("tree")) {
                assertThat(world.get(e, Seasonal.class).regions.get("winter")).isEqualTo("tex.tree_bare");
                assertThat(world.get(e, Seasonal.class).palettes.get("autumn")).isEqualTo("tex.palette_autumn");
                assertThat(world.has(e, LightOccluder.class)).isTrue();
            }
            if (m.group(1).equals("lamp")) {
                assertThat(world.get(e, Light.class).radius).isEqualTo(3.5f);
            }
        }
        assertThat(count).isEqualTo(17);
    }

    @Test
    void theSeasonalTilesetsVariantsMatchItsImage() throws IOException {
        String tsx = Files.readString(ASSETS.resolve("maps/terrain.tsx"));
        assertThat(tsx).contains("<property name=\"seasonal\" type=\"bool\" value=\"true\"/>").contains("name=\"terrain\"");
        int[] base = pngSize(ASSETS.resolve("maps/terrain.png"));
        for (String season : new String[] {"winter", "autumn"}) {
            assertThat(manifest).containsEntry("terrain_" + season, "maps/terrain_" + season + ".png");
            assertThat(pngSize(ASSETS.resolve("maps/terrain_" + season + ".png"))).isEqualTo(base);
        }
    }

    static int[] pngSize(Path png) throws IOException {
        try (InputStream in = Files.newInputStream(png); DataInputStream data = new DataInputStream(in)) {
            data.skipNBytes(16);   // signature, IHDR length and type
            return new int[] {data.readInt(), data.readInt()};
        }
    }
}
