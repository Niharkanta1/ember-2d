package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.assets.internal.GdxAssets;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.graph.NodeState;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * F-075 (I-1431): the Level Graph preview makes the game's levels. Its checksums equal demo-level-graphs' stored
 * checksums (ChecksumTest's checksums.txt) and, with demo-graph-preview's own steps loaded from its classpath as Build
 * loads them, the game's generator over the game's asset loader; it waits 300 ms after an edit, a new edit cancels
 * the run, a failure keeps the last good level and names the node, and a node's own result is kept.
 */
class GraphPreviewTest {

    private static final long MS = 1_000_000L;

    @TempDir
    Path temp;
    private final List<AutoCloseable> closing = new ArrayList<>();

    @BeforeEach
    void setUp() {
        LevelgenTestSupport.installGdx();
    }

    @AfterEach
    void tearDown() throws Exception {
        for (AutoCloseable c : closing) {
            c.close();
        }
        LevelgenTestSupport.clearGdx();
    }

    private GraphPreview preview(Path assets, GameSteps steps) throws IOException {
        GameManifest manifest = GameManifest.read(assets.resolve("manifest.json"));
        GraphPreview p = new GraphPreview(() -> manifest);
        p.steps(steps);
        closing.add(p::dispose);
        return p;
    }

    private static GameSteps demoSteps() throws IOException {
        String file = System.getProperty("ember.graphPreviewClasspathFile");
        assertThat(file).as("set by tools/editor/build.gradle").isNotNull();
        return GameSteps.load(Path.of(file));
    }

    /** demo-level-graphs' stored "id seed checksum" lines for an ID. */
    private static Map<Long, String> stored(String id) throws IOException {
        Map<Long, String> out = new LinkedHashMap<>();
        Path file = LevelgenTestSupport.repoRoot().resolve("demos/demo-level-graphs/core/src/test/resources/checksums.txt");
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String[] f = line.trim().split(" ");
            if (f.length == 3 && f[0].equals(id)) {
                out.put(Long.parseLong(f[1]), f[2]);
            }
        }
        assertThat(out).as(id + " in checksums.txt").isNotEmpty();
        return out;
    }

    private static String run(GraphPreview p, GraphDocument doc, long seed, Map<String, String> values) {
        p.again();
        p.request(doc, seed, values, 0L);
        p.finishNow();
        assertThat(p.problem()).as(doc.file().getFileName() + " seed " + seed).isNull();
        return Checksum.hex(p.result().checksum());
    }

    @Test
    void builtInGraphsGiveTheDemosStoredChecksums() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
        GraphPreview p = preview(assets, GameSteps.builtIn());
        for (String name : List.of("dungeon_graph", "flooded_dungeon")) {
            GraphDocument doc = GraphDocument.load(assets.resolve("levelgen/" + name + ".graph.json"));
            for (Map.Entry<Long, String> e : stored("levelgen/" + name).entrySet()) {
                assertThat(run(p, doc, e.getKey(), Map.of())).as(name + " seed " + e.getKey()).isEqualTo(e.getValue());
            }
        }
    }

    @Test
    void theGamesOwnStepsGiveTheGamesLevels() throws IOException {
        GameSteps steps = demoSteps();
        closing.add(steps);
        assertThat(steps.setups()).containsExactly("dev.ember2d.demo.graphpreview.DemoSteps");
        assertThat(steps.problem()).isNull();
        Path assets = LevelgenTestSupport.copyDemo("demo-graph-preview", temp);
        GraphPreview p = preview(assets, steps);
        // the platformer graph and its assets are demo-level-graphs' files; both games register the same jump check
        GraphDocument platformer = GraphDocument.load(assets.resolve("levelgen/platformer.graph.json"));
        for (Map.Entry<Long, String> e : stored("levelgen/platformer").entrySet()) {
            assertThat(run(p, platformer, e.getKey(), Map.of())).as("platformer seed " + e.getKey())
                    .isEqualTo(e.getValue());
        }
        // the lantern dungeon uses the game's lanterns step: the game's loader and generator make the same levels
        GdxAssets game = LevelgenTestSupport.gameAssets(assets);
        closing.add(game::dispose);
        LevelGenerator generator = new LevelGenerator(game, steps.registry());
        GraphDocument lanterns = GraphDocument.load(assets.resolve("levelgen/lantern_dungeon.graph.json"));
        assertThat(lanterns.unknownTypes(steps)).isEmpty();
        assertThat(lanterns.unknownTypes(GameSteps.builtIn())).containsExactly("lanterns");
        for (long seed : new long[] {0L, 1L, 2L, 0x7F3A21C9L}) {
            for (Map<String, String> values : List.of(Map.<String, String>of(), Map.of("lanterns", "3", "lakes",
                    "0.6"))) {
                GenParams params = new GenParams();
                values.forEach(params.values::put);
                String expected = Checksum.hex(generator.generate("levelgen/lantern_dungeon", seed, params).checksum());
                assertThat(run(p, lanterns, seed, values)).as("lantern_dungeon seed " + seed + " " + values)
                        .isEqualTo(expected);
            }
        }
        assertThat(p.result().level().objects().count("pickup/heart")).as("lanterns placed").isPositive();
        // the level of the scripted Play-this-seed run (TEST_PLAN.md): the demo logs the same checksum
        Map<String, String> play = new LinkedHashMap<>();
        play.put("lanterns", "3");
        play.put("lakes", "0.600");
        System.out.println("Play this seed: levelgen/lantern_dungeon seed 12345 " + play + " checksum "
                + run(p, lanterns, 12345L, play));
    }

    @Test
    void withoutTheGamesStepsThePreviewSaysWhatIsMissing() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-graph-preview", temp);
        GraphPreview p = preview(assets, GameSteps.builtIn());
        GraphDocument doc = GraphDocument.load(assets.resolve("levelgen/lantern_dungeon.graph.json"));
        p.request(doc, 1L, Map.of(), 0L);
        p.finishNow();
        assertThat(p.result()).isNull();
        assertThat(p.problem()).contains("lanterns");
    }

    @Test
    void editsWaitCancelAndKeepTheLastGoodLevel() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
        GraphPreview p = preview(assets, GameSteps.builtIn());
        GraphDocument doc = GraphDocument.load(assets.resolve("levelgen/flooded_dungeon.graph.json"));
        p.request(doc, 7L, Map.of(), 0L);
        p.update(100 * MS);
        assertThat(p.runs()).as("waits 300 ms after the last change").isZero();
        p.update(300 * MS);
        assertThat(p.runs()).isEqualTo(1);
        p.request(doc, 7L, Map.of(), 310 * MS);   // nothing changed: no new run
        p.request(doc, 7L, Map.of("lakes", "0.6"), 320 * MS);   // a change cancels the running job
        p.update(400 * MS);
        assertThat(p.runs()).isEqualTo(1);
        p.update(700 * MS);
        assertThat(p.runs()).isEqualTo(2);
        while (p.busy()) {
            p.update(800 * MS);
        }
        assertThat(p.problem()).isNull();
        long good = p.result().checksum();
        assertThat(Checksum.hex(good)).isNotEqualTo(stored("levelgen/flooded_dungeon").get(7L));

        NodeState caves = p.nodeState("caves");
        assertThat(caves).as("a node's own result is kept").isNotNull();
        assertThat(caves.checksum()).isNotEqualTo(good);
        assertThat(p.nodeState("nope")).isNull();

        // disconnect the output: the graph does not parse; the last good level stays, greyed
        doc.disconnect("out", GraphDocument.IN);
        p.request(doc, 7L, Map.of("lakes", "0.6"), 0L);
        p.finishNow();
        assertThat(p.problem()).contains("not generated");
        assertThat(p.stale()).isTrue();
        assertThat(p.result().checksum()).isEqualTo(good);

        // a check no attempt passes names its node
        doc.undo();
        doc.setParam("playable", "minPath", JsonTree.Node.number(999));
        p.request(doc, 7L, Map.of(), 0L);
        p.finishNow();
        assertThat(p.problem()).contains("No attempt");
        // the last attempt's failing node: the impossible check, or the room graph (some attempts fail there first)
        assertThat(p.failedNode()).isIn("playable", "dungeon");
        assertThat(p.reason()).isNotBlank();
        assertThat(p.stale()).isTrue();
    }
}
