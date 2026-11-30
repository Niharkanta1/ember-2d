package dev.ember2d.demo.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.input.Input;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.kit.ai.utility.Choice;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The AI crowd, headless (F-038, I-1080): the agents think, pick their options and scatter from bangs. */
class CrowdTest {

    static final Path ASSETS = Path.of("assets");

    final Map<String, String> manifest = new HashMap<>();
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(1f / 60f);
    final World world = new World(false);
    final Crowd crowd;

    CrowdTest() {
        for (JsonValue e = json("manifest.json").get("assets").child; e != null; e = e.next) {
            manifest.put(e.getString("id"), e.getString("path"));
        }
        Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> json(manifest.get((String) args[0]));
                    case "contains", "isLoaded" -> manifest.containsKey((String) args[0]);
                    case "path" -> manifest.getOrDefault((String) args[0], (String) args[0]);
                    case "generation" -> 0;
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
        Input input = (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
                (proxy, method, args) -> method.getName().equals("axis2") ? ((Vector2) args[1]).setZero()
                        : method.getReturnType() == boolean.class ? false
                        : method.getReturnType() == float.class ? 0f : null);
        ComponentRegistry registry = new ComponentRegistry();
        new DemoAiComponents().register(registry);
        TileGrid grid = new TileGrid(30, 18, 1f, 1f);
        for (int x = 0; x < 30; x++) {
            grid.setSolid(x, 0, true);
            grid.setSolid(x, 17, true);
        }
        crowd = new Crowd(world, assets, new PrefabLibrary(registry, assets, events), events, time, grid, input);
        events.beginFrame();
    }

    static JsonValue json(String path) {
        try {
            return new JsonReader().parse(Files.readString(ASSETS.resolve(path)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void theCrowdThinksWandersAndScatters() {
        crowd.resize(500);
        IntArray all = world.family(Brain.class).entities();
        Vector2[] from = new Vector2[all.size];
        for (int j = 0; j < all.size; j++) {
            from[j] = new Vector2(world.get(all.get(j), dev.ember2d.ecs.Transform.class).position);
        }
        Set<String> options = new LinkedHashSet<>();
        long worst = 0;
        boolean banged = false;
        for (int i = 0; i < 60 * 8; i++) {
            long start = System.nanoTime();
            banged |= crowd.update(1f / 60f);
            world.runPhase(Phase.FIXED, time);
            events.flush();
            if (i > 120) {
                worst = Math.max(worst, System.nanoTime() - start);
            }
            if (i % 30 == 0) {
                IntArray list = world.family(Brain.class).entities();
                for (int j = 0; j < list.size; j++) {
                    Choice c = world.get(list.get(j), Choice.class);
                    if (c != null && c.current() != null) {
                        options.add(c.current());
                    }
                }
            }
        }
        assertThat(world.family(Brain.class).size()).isEqualTo(500);
        assertThat(banged).isTrue();
        assertThat(options).contains("wander", "rest", "scatter");
        int moved = 0;
        for (int j = 0; j < all.size; j++) {
            if (world.get(all.get(j), dev.ember2d.ecs.Transform.class).position.dst(from[j]) > 0.5f) {
                moved++;
            }
        }
        assertThat(moved).as("most walked somewhere").isGreaterThan(400);
        System.out.println("crowd of 500: worst step after warm-up " + worst / 1e6 + " ms");
        crowd.resize(100);
        steps();
        assertThat(world.family(Brain.class).size()).isEqualTo(100);
    }

    private void steps() {
        world.runPhase(Phase.FIXED, time);
        events.flush();
    }
}
