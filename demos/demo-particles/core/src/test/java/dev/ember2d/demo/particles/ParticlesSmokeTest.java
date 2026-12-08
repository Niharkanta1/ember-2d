package dev.ember2d.demo.particles;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g2d.ParticleEmitter;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.data.SceneSpawner;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.particles.ParticleSource;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

/**
 * The particles sample, headless (F-061): the scene file places the four presets as particle sources, the effects
 * the scene and the burst name are particle assets whose emitters parse and whose images sit next to them, and the
 * comet's circle and the count line are right. Drawing is checked by running the demo and the editor's screenshot run.
 */
class ParticlesSmokeTest {

    static final Path ASSETS = Path.of("assets");

    final Map<String, String> paths = new HashMap<>();
    final Map<String, String> types = new HashMap<>();
    final Assets assets;

    ParticlesSmokeTest() {
        for (JsonValue e = json("manifest.json").get("assets").child; e != null; e = e.next) {
            paths.put(e.getString("id"), e.getString("path"));
            types.put(e.getString("id"), e.getString("type"));
        }
        assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> json(paths.get((String) args[0]));
                    case "contains", "isLoaded" -> paths.containsKey((String) args[0]);
                    case "path" -> paths.getOrDefault((String) args[0], (String) args[0]);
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

    World spawnScene() {
        ComponentRegistry registry = new ComponentRegistry();
        new DemoParticlesComponents().register(registry);
        SceneSpawner spawner = new SceneSpawner(new PrefabLibrary(registry, assets, new DefaultEventBus(false)), assets);
        World world = new World(false);
        IntArray entities = spawner.spawn(world, MainScene.SCENE);
        assertThat(entities.size).isEqualTo(5);
        return world;
    }

    /** The emitters of a particle asset, read the way libGDX reads them, with their image files checked. */
    List<ParticleEmitter> emitters(String id) throws IOException {
        Path file = ASSETS.resolve(paths.get(id));
        List<ParticleEmitter> emitters = new ArrayList<>();
        try (BufferedReader reader = Files.newBufferedReader(file)) {
            while (true) {
                emitters.add(new ParticleEmitter(reader));
                if (reader.readLine() == null) {
                    break;
                }
            }
        }
        for (ParticleEmitter emitter : emitters) {
            assertThat(emitter.getImagePaths()).as(id).isNotEmpty();
            for (String image : emitter.getImagePaths()) {
                assertThat(file.resolveSibling(Path.of(image.replace('\\', '/')).getFileName())).as(id + " " + image)
                        .exists();
            }
            assertThat(emitter.getTransparency().getHighMax()).as(id + " transparency").isGreaterThan(0f);
        }
        return emitters;
    }

    @Test
    void theScenePlacesTheFourPresetsAsParticleSources() throws IOException {
        World world = spawnScene();
        List<String> effects = new ArrayList<>();
        for (String name : List.of("Rain", "Chimney smoke", "Spark fountain", "Dust puff", MainScene.COMET)) {
            int e = world.findByName(name);
            assertThat(e).as(name).isNotEqualTo(World.NONE);
            ParticleSource source = world.get(e, ParticleSource.class);
            assertThat(source).as(name).isNotNull();
            assertThat(types.get(source.effect)).as(source.effect).isEqualTo("particle");
            assertThat(emitters(source.effect)).isNotEmpty();
            effects.add(source.effect);
        }
        assertThat(effects).contains("fx.rain", "fx.smoke", "fx.sparks", "fx.dust");
        for (String name : MainScene.REPEATED) {
            assertThat(world.findByName(name)).as(name).isNotEqualTo(World.NONE);
        }
    }

    @Test
    void theRepeatedEffectsAreOneShotAndTheTrailIsContinuous() throws IOException {
        World world = spawnScene();
        for (String name : MainScene.REPEATED) {
            String effect = world.get(world.findByName(name), ParticleSource.class).effect;
            assertThat(emitters(effect)).as(effect).noneMatch(ParticleEmitter::isContinuous);
        }
        String trail = world.get(world.findByName(MainScene.COMET), ParticleSource.class).effect;
        assertThat(emitters(trail)).as(trail).allMatch(ParticleEmitter::isContinuous);
        assertThat(types.get(MainScene.BURST)).isEqualTo("particle");
        assertThat(emitters(MainScene.BURST)).noneMatch(ParticleEmitter::isContinuous);
    }

    @Test
    void theCometCirclesFromItsSavedPosition() {
        Vector2 centre = new Vector2(10f, 6.5f);
        Vector2 out = new Vector2();
        assertThat(MainScene.cometAt(centre, 0f, out).x).isCloseTo(13f, Offset.offset(1e-4f));
        assertThat(out.y).isCloseTo(6.5f, Offset.offset(1e-4f));
        MainScene.cometAt(centre, MainScene.COMET_SECONDS / 4f, out);
        assertThat(out.x).isCloseTo(10f, Offset.offset(1e-4f));
        assertThat(out.y).isCloseTo(9.5f, Offset.offset(1e-4f));
        for (float s = 0f; s < 10f; s += 0.1f) {
            assertThat(MainScene.cometAt(centre, s, out).dst(centre)).isCloseTo(MainScene.COMET_RADIUS,
                    Offset.offset(1e-3f));
        }
    }

    @Test
    void theCountLineSaysHowManyEffectsRun() {
        assertThat(MainScene.countLine(0)).isEqualTo("0 effects running");
        assertThat(MainScene.countLine(1)).isEqualTo("1 effect running");
        assertThat(MainScene.countLine(7)).isEqualTo("7 effects running");
    }
}
