package dev.ember2d.demo.editorfeatures;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.animation.AnimationLibrary;
import dev.ember2d.animation.AnimationStateMachine;
import dev.ember2d.animation.AnimationSystem;
import dev.ember2d.animation.Animator;
import dev.ember2d.animation.AsmLibrary;
import dev.ember2d.animation.AsmSystem;
import dev.ember2d.assets.internal.AssetManifest;
import dev.ember2d.assets.internal.GdxAssets;
import dev.ember2d.core.Phase;
import dev.ember2d.core.Time;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import dev.ember2d.render.Sprite;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The editor samples, headless: every map loads, every painted layer is what the game's own {@link TerrainPainter}
 * paints from the map's terrain layer, every autotile table is accepted, and the clip sets and state machines load
 * through the game's own libraries and behave as their comments say.
 */
class SamplesTest {

    static final Path ASSETS = Path.of("assets");
    static GdxAssets assets;
    static AnimationLibrary clips;

    @BeforeAll
    static void install() throws IOException {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        GL20 gl = stub(GL20.class);
        Gdx.gl = gl;
        Gdx.gl20 = gl;
        Gdx.app = stub(Application.class);
        // the game's manifest without the font and the maps, which the animation checks do not need
        String manifest;
        try (Stream<String> lines = Files.lines(ASSETS.resolve("manifest.json"), StandardCharsets.UTF_8)) {
            manifest = lines.filter(l -> !l.contains("\"type\": \"freetype\"") && !l.contains("\"type\": \"map\""))
                    .collect(Collectors.joining("\n"));
        }
        assets = new GdxAssets(AssetManifest.parse(manifest, "manifest.json"),
                path -> Gdx.files.absolute(ASSETS.resolve(path).toAbsolutePath().toString()));
        assets.loadGroup("global").finish();
        clips = new AnimationLibrary(assets);
    }

    @AfterAll
    static void uninstall() {
        assets.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    // ------------------------------------------------------------------ maps and autotile

    @Test
    void everyMapLoads() throws IOException {
        try (Stream<Path> maps = Files.list(ASSETS.resolve("maps"))) {
            for (Path p : maps.filter(f -> f.toString().endsWith(".tmx")).toList()) {
                TiledMap map = new TmxMapLoader().load("assets/maps/" + p.getFileName());
                assertThat(map.getLayers().getCount()).as(p.toString()).isGreaterThan(0);
                map.dispose();
            }
        }
    }

    @Test
    void theAutotileTablesAreAcceptedByTheGame() {
        TerrainPainter edge = table("edge16");
        TerrainPainter blob = table("blob47");
        TerrainPainter simple = table("simple13");
        assertThat(edge.terrains()).containsExactly("path");
        assertThat(blob.terrains()).containsExactly("water");
        assertThat(simple.terrains()).containsExactly("grass");
        assertThat(json("tiles/edge16.autotile.json").get("tiles").size).isEqualTo(16);
        assertThat(json("tiles/blob47.autotile.json").get("tiles").size).isEqualTo(47);
        JsonValue simpleJson = json("tiles/simple13.autotile.json");
        assertThat(simpleJson.getInt("fill")).isEqualTo(29);
        assertThat(simpleJson.get("tiles").size).as("masks with a block tile; the rest use the fill").isLessThan(47);
    }

    @Test
    void theWang16MapIsWhatTheGamePaintsAndUsesEveryTile() {
        Set<Integer> used = checkPainted("edge16", table("edge16"), "ground", Set.of());
        assertThat(used).containsExactlyInAnyOrderElementsOf(range(0, 16));
    }

    @Test
    void theCornerMapIsWhatTheGamesWangSetPaints() throws IOException {
        String tsx = Files.readString(ASSETS.resolve("maps/corner15.tsx"), StandardCharsets.UTF_8);
        TerrainPainter meadow = TerrainPainter.fromWangSet(tsx, "meadow", "maps/corner15.tsx");
        assertThat(meadow.terrains()).containsExactly("dirt", "grass");
        Set<Integer> used = checkPainted("corner15", meadow, "ground", Set.of());
        assertThat(used).as("all 16 corner tiles appear").containsExactlyInAnyOrderElementsOf(range(0, 16));
    }

    @Test
    void theBlob47MapIsWhatTheGamePaints() {
        // tile 46 is the full mask; 47 and 48 are its variants, chosen at random
        Set<Integer> used = checkPainted("blob47", table("blob47"), "water", Set.of(46, 47, 48));
        assertThat(used).contains(46, 47, 48).hasSizeGreaterThan(30);
    }

    @Test
    void theSimpleMapIsWhatTheGamePaints() {
        Set<Integer> used = checkPainted("simple13", table("simple13"), "ground", Set.of());
        assertThat(used).containsExactlyInAnyOrder(6, 7, 8, 28, 29, 30, 50, 51, 52);
    }

    @Test
    void theShowcaseHasItsLayers() {
        TiledMap map = new TmxMapLoader().load("assets/maps/showcase.tmx");
        try {
            assertThat(names(map)).containsExactly("sky", "hills", "ground", "front", "objects");
            assertThat(map.getLayers().get("hills").getParallaxX()).isEqualTo(0.5f);
            assertThat(map.getLayers().get("hills").getOpacity()).isEqualTo(0.5f);
            assertThat(map.getLayers().get("front").getProperties().get("renderLayer")).isEqualTo("front");
            assertThat(map.getLayers().get("objects").getObjects().getCount()).isEqualTo(6);
        } finally {
            map.dispose();
        }
    }

    /**
     * Paints the map's hidden "terrain" layer with the painter into a new layer and compares it with the stored one.
     * Cells whose stored tile is in {@code anyOf} only need a tile from that set (random variants).
     *
     * @return the local tile ids the stored layer uses
     */
    static Set<Integer> checkPainted(String name, TerrainPainter painter, String layer, Set<Integer> anyOf) {
        TiledMap map = new TmxMapLoader().load("assets/maps/" + name + ".tmx");
        try {
            TiledMapTileLayer stored = (TiledMapTileLayer) map.getLayers().get(layer);
            painter.autotile(map, "terrain", "check", 1, new RandomXS(7));
            TiledMapTileLayer painted = (TiledMapTileLayer) map.getLayers().get("check");
            Set<Integer> used = new TreeSet<>();
            for (int y = 0; y < stored.getHeight(); y++) {
                for (int x = 0; x < stored.getWidth(); x++) {
                    int want = id(stored.getCell(x, y));
                    int got = id(painted.getCell(x, y));
                    if (want >= 0) {
                        used.add(want);
                    }
                    if (anyOf.contains(want)) {
                        assertThat(got).as(name + " cell " + x + "," + y).isIn(anyOf);
                    } else {
                        assertThat(got).as(name + " cell " + x + "," + y).isEqualTo(want);
                    }
                }
            }
            return used;
        } finally {
            map.dispose();
        }
    }

    static int id(TiledMapTileLayer.Cell cell) {
        return cell == null || cell.getTile() == null ? -1 : cell.getTile().getId() - 1;
    }

    static List<String> names(TiledMap map) {
        List<String> out = new java.util.ArrayList<>();
        for (MapLayer l : map.getLayers()) {
            out.add(l.getName());
        }
        return out;
    }

    static List<Integer> range(int from, int to) {
        return java.util.stream.IntStream.range(from, to).boxed().toList();
    }

    static TerrainPainter table(String name) {
        return TerrainPainter.fromBitmaskTable(json("tiles/" + name + ".autotile.json"), name);
    }

    static JsonValue json(String path) {
        try {
            return new JsonReader().parse(Files.readString(ASSETS.resolve(path), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ animation

    @Test
    void everyClipSetAndStateMachineLoads() {
        assertThat(clips.clipSet("anim.frog").names()).contains("idle", "run", "double_jump", "wall_jump");
        assertThat(clips.clipSet("anim.items").names()).containsExactlyInAnyOrder("apple", "cherries", "melon",
                "collected");
        assertThat(clips.clipSet("anim.items").clip("apple").frameCount()).isEqualTo(17);
        assertThat(clips.clipSet("anim.torch").clip("burn").frameCount()).isEqualTo(4);
        assertThat(clips.clipSet("anim.chest").clip("opening").frameCount()).isEqualTo(4);
        AsmLibrary machines = new AsmLibrary(assets, clips);
        assertThat(machines.definition("asm.frog")).isNotNull();
        assertThat(machines.definition("asm.chest")).isNotNull();
    }

    @Test
    void aLockedChestRattlesAndAnUnlockedOneOpens() {
        Rig chest = new Rig("asm.chest");
        chest.run(5, m -> { });
        assertThat(chest.m.currentState()).isEqualTo("closed");
        chest.m.setBool("locked", true);
        chest.m.trigger("open");
        chest.run(1, m -> { });
        assertThat(chest.m.currentState()).isEqualTo("rattle");
        chest.run(30, m -> { });
        assertThat(chest.m.currentState()).as("exitOnFinish goes back to the initial state").isEqualTo("closed");
        chest.m.setBool("locked", false);
        chest.m.trigger("open");
        chest.run(1, m -> { });
        assertThat(chest.m.currentState()).isEqualTo("opening");
        chest.run(60, m -> { });
        assertThat(chest.m.currentState()).as("exitTime 1: after the clip").isEqualTo("open");
    }

    @Test
    void theFrogRunsJumpsTwiceAndGetsHit() {
        Rig frog = new Rig("asm.frog");
        frog.m.setBool("grounded", true);
        frog.m.setFloat("speedX", 2f);
        frog.run(3, m -> { });
        assertThat(frog.m.currentState()).isEqualTo("run");
        frog.m.setBool("grounded", false);
        frog.m.setFloat("velY", 4f);
        frog.m.setInt("jumps", 1);
        frog.run(2, m -> { });
        assertThat(frog.m.currentState()).isEqualTo("jump");
        frog.m.setInt("jumps", 2);
        frog.run(2, m -> { });
        assertThat(frog.m.currentState()).isEqualTo("double_jump");
        frog.m.setFloat("velY", -1f);
        frog.run(60, m -> { });
        assertThat(frog.m.currentState()).as("after the double jump clip").isEqualTo("fall");
        frog.m.trigger("hit");
        frog.run(1, m -> { });
        assertThat(frog.m.currentState()).isEqualTo("hit");
        frog.m.setBool("grounded", true);
        frog.m.setFloat("velY", 0f);
        frog.run(90, m -> { });
        assertThat(frog.m.currentState()).isIn("idle", "run");
    }

    /** One entity with a state machine, updated as the game updates it. */
    static final class Rig {
        final World world = new World(false);
        final DefaultEventBus events = new DefaultEventBus(false);
        final AnimationStateMachine m;
        final FixedTime time = new FixedTime();

        Rig(String definition) {
            world.addSystem(new AsmSystem(world, new AsmLibrary(assets, clips), events));
            world.addSystem(new AnimationSystem(world, clips, events));
            int e = world.create();
            world.add(e, new Transform());
            world.add(e, new Sprite());
            world.add(e, new Animator());
            m = world.add(e, new AnimationStateMachine());
            m.definition = definition;
        }

        void run(int steps, Consumer<AnimationStateMachine> each) {
            for (int i = 0; i < steps; i++) {
                each.accept(m);
                world.runPhase(Phase.UPDATE, time);
                events.flush();
                time.elapsed += FixedTime.STEP;
            }
        }
    }

    /** 1/60 s per update. */
    static final class FixedTime implements Time {
        static final float STEP = 1f / 60f;
        double elapsed;

        @Override
        public float delta() {
            return STEP;
        }

        @Override
        public float unscaledDelta() {
            return STEP;
        }

        @Override
        public float fixedDelta() {
            return STEP;
        }

        @Override
        public float alpha() {
            return 0f;
        }

        @Override
        public double elapsed() {
            return elapsed;
        }

        @Override
        public double unscaledElapsed() {
            return elapsed;
        }

        @Override
        public long fixedTick() {
            return 0L;
        }

        @Override
        public float timeScale() {
            return 1f;
        }

        @Override
        public void setTimeScale(float scale) {
            // fixed
        }

        @Override
        public boolean paused() {
            return false;
        }

        @Override
        public void setPaused(boolean paused) {
            // never paused
        }

        @Override
        public void step() {
            // not paused
        }

        @Override
        public long droppedFixedSteps() {
            return 0L;
        }
    }

    @SuppressWarnings("unchecked")
    static <T> T stub(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            if (r == boolean.class) {
                return false;
            } else if (r == int.class) {
                return 0;
            } else if (r == long.class) {
                return 0L;
            } else if (r == float.class) {
                return 0f;
            } else if (r == double.class) {
                return 0d;
            } else if (r == String.class) {
                return "";
            } else if (r == Application.ApplicationType.class) {
                return Application.ApplicationType.HeadlessDesktop;
            }
            return null;
        });
    }
}
