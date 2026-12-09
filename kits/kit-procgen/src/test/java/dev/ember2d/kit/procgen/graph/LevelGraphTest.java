package dev.ember2d.kit.procgen.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.GenerationJob;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Level graphs (F-072): parsing, run order, branches, merge, parameters, bypass, random streams, genId, attempts. */
class LevelGraphTest {

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final StepRegistry steps = new StepRegistry();
    final LevelGenerator generator;

    LevelGraphTest() {
        ProcgenKit.register(steps);
        // test steps: exact edits, so merges can be checked cell by cell
        steps.step("set", () -> c -> {
            JsonValue p = c.params();
            c.grid().fill(p.getInt("x", 0), p.getInt("y", 0), p.getInt("w", 1), p.getInt("h", 1),
                    c.kinds().id(p.getString("kind")));
        });
        steps.step("obj", () -> c -> {
            JsonValue p = c.params();
            c.objects().add(p.getString("prefab", "thing"), p.getInt("x") + 0.5f, p.getInt("y") + 0.5f);
        });
        steps.step("tile", () -> c -> {
            JsonValue p = c.params();
            TileLayers.Layer l = c.layers().layer(p.getString("layer"));
            for (int y = p.getInt("y", 0); y < p.getInt("y", 0) + p.getInt("h", 1); y++) {
                for (int x = p.getInt("x", 0); x < p.getInt("x", 0) + p.getInt("w", 1); x++) {
                    l.set(x, y, p.getInt("gid"));
                }
            }
        });
        steps.step("markAt", () -> c -> c.grid().mark(c.params().getString("name"), c.params().getInt("x"),
                c.params().getInt("y")));
        steps.step("region", () -> c -> {
            JsonValue p = c.params();
            c.grid().region(p.getString("tag"), p.getInt("x"), p.getInt("y"), p.getInt("w"), p.getInt("h"));
        });
        steps.step("share", () -> c -> c.share(c.params().getString("key"), c.params().getString("value")));
        steps.step("echo", () -> c -> c.share("echo", c.params().toJson(com.badlogic.gdx.utils.JsonWriter
                .OutputType.minimal)));
        steps.step("random", () -> c -> {   // random cells, from the node's own stream
            IntGrid g = c.grid();
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    g.set(x, y, c.rng().nextInt(2));
                }
            }
        });
        steps.step("flaky", () -> c -> {
            if (c.rng().nextInt(3) != 0) {
                throw c.fail("unlucky");
            }
        });
        steps.step("never", () -> c -> {
            throw c.fail("never works");
        });
        steps.step("count", () -> new Step() {
            @Override
            public void run(GenContext c) {
            }

            @Override
            public void validate(JsonValue params, dev.ember2d.kit.procgen.grid.CellKinds kinds,
                    List<String> problems) {
                if (params.getInt("n", 0) < 1) {
                    problems.add("n: must be at least 1");
                }
            }
        });
        generator = new LevelGenerator(assets, steps);
    }

    static final String HEADER = "\"version\": 1, \"size\": [10, 10], \"kinds\": [\"empty\", \"floor\", \"wall\", "
            + "\"water\"], ";

    LevelGraph graph(String nodes) {
        return graph("", nodes);
    }

    LevelGraph graph(String extraHeader, String nodes) {
        JsonValue json = new JsonReader().parse("{" + HEADER + extraHeader + "\"nodes\": [" + nodes + "]}");
        return LevelGraph.parse(json, "levelgen/test", "levelgen/test.graph.json", steps);
    }

    GeneratedLevel run(LevelGraph g, long seed, GenParams params) {
        GenerationJob job = generator.generateAsync(g, seed, params, GraphRun.defaults());
        job.finishNow();
        return job.result();
    }

    GeneratedLevel run(String nodes) {
        return run(graph(nodes), 1L, null);
    }

    static int kind(GeneratedLevel l, int x, int y) {
        return l.grid().get(x, y);
    }

    // --- parsing -------------------------------------------------------------------------------------------------

    @Test
    void everyProblemIsReportedAtOnceWithItsNode() {
        String nodes = """
                {"id": "a", "type": "fill", "kind": "floor"},
                {"id": "a", "type": "set", "in": "a", "kind": "floor"},
                {"id": "bad/id", "type": "set", "kind": "floor"},
                {"id": "t", "type": "teleport"},
                {"id": "m", "type": "merge", "in": {"a": "a"}},
                {"id": "m2", "type": "merge", "in": {"a": "a", "b": "a"}, "mode": "sideways", "where": ["lava"]},
                {"id": "r", "type": "set", "in": "ghost", "kind": "floor", "x": {"$": "nope"}},
                {"id": "c", "type": "count", "n": 0},
                {"id": "o1", "type": "output", "in": "a"},
                {"id": "o2", "type": "output"}
                """;
        assertThatThrownBy(() -> graph(nodes))
                .isInstanceOf(ProcgenDataException.class)
                .hasMessageContaining("levelgen/test.graph.json")
                .satisfies(e -> {
                    List<String> p = ((ProcgenDataException) e).problems();
                    assertThat(p).anyMatch(s -> s.startsWith("nodes[1] \"a\": duplicate ID (also nodes[0])"));
                    assertThat(p).anyMatch(s -> s.startsWith("nodes[2] \"bad/id\": id:"));
                    assertThat(p).anyMatch(s -> s.startsWith("nodes[3] \"t\": type: unknown node type \"teleport\"")
                            && s.contains("merge") && s.contains("cave"));
                    assertThat(p).anyMatch(s -> s.startsWith("nodes[4] \"m\": in: merge needs inputs a and b"));
                    assertThat(p).anyMatch(s -> s.startsWith("nodes[5] \"m2\" (merge): mode: one of"));
                    assertThat(p).anyMatch(s -> s.startsWith("nodes[5] \"m2\" (merge): where: unknown cell kind"));
                    assertThat(p).anyMatch(s -> s.startsWith("nodes[6] \"r\": \"$\": \"nope\" is not a declared"));
                    assertThat(p).anyMatch(s -> s.startsWith("nodes[6] \"r\": in: unknown node \"ghost\""));
                    assertThat(p).anyMatch(s -> s.equals("nodes[7] \"c\" (count): n: must be at least 1"));
                    assertThat(p).anyMatch(s -> s.startsWith("nodes[9] \"o2\": in: output needs an input"));
                    assertThat(p).anyMatch(s -> s.startsWith("nodes: more than one output node [o1, o2]"));
                });
    }

    @Test
    void headerAndParameterProblemsAreReported() {
        assertThatThrownBy(() -> graph("\"colour\": 1, \"params\": ["
                + "{\"name\": \"rooms\", \"type\": \"int\", \"default\": 20, \"min\": 3, \"max\": 12},"
                + "{\"name\": \"rooms\", \"type\": \"int\", \"default\": 4},"
                + "{\"name\": \"x\", \"type\": \"colour\", \"default\": 1},"
                + "{\"name\": \"y\", \"type\": \"float\", \"default\": \"wide\"},"
                + "{\"name\": \"z\", \"type\": \"bool\", \"default\": true, \"min\": 0}], ",
                "{\"id\": \"out\", \"type\": \"output\", \"in\": \"out\"}"))
                .isInstanceOf(ProcgenDataException.class)
                .satisfies(e -> {
                    List<String> p = ((ProcgenDataException) e).problems();
                    assertThat(p).anyMatch(s -> s.startsWith("colour: unknown field"));
                    assertThat(p).anyMatch(s -> s.equals("params[0] \"rooms\".default: 20 is above the maximum 12"));
                    assertThat(p).anyMatch(s -> s.equals("params[1] \"rooms\": declared twice"));
                    assertThat(p).anyMatch(s -> s.startsWith("params[2] \"x\".type: one of int, float, bool"));
                    assertThat(p).anyMatch(s -> s.equals("params[3] \"y\".default: must be a number"));
                    assertThat(p).anyMatch(s -> s.equals("params[4] \"z\".min: only for int and float parameters"));
                    assertThat(p).anyMatch(s -> s.equals("nodes: cycle out -> out"));
                });
        assertThatThrownBy(() -> LevelGraph.parse(new JsonReader().parse(
                "{\"version\": 2, \"size\": [10, 10], \"kinds\": [\"empty\"], \"nodes\": []}"), "g", "g.graph.json",
                steps)).hasMessageContaining("version: 2 is newer than this Ember2D reads (1)")
                .hasMessageContaining("nodes: must be a non-empty array");
    }

    @Test
    void cyclesAndMissingOutputAreReported() {
        assertThatThrownBy(() -> graph("""
                {"id": "a", "type": "set", "in": "c", "kind": "floor"},
                {"id": "b", "type": "set", "in": "a", "kind": "floor"},
                {"id": "c", "type": "set", "in": "b", "kind": "floor"}
                """)).satisfies(e -> assertThat(((ProcgenDataException) e).problems()).contains(
                "nodes: no output node (exactly one node of type \"output\")", "nodes: cycle a -> b -> c -> a"));
    }

    @Test
    void onlyNodesLeadingToOutputRunInTopologicalOrderTiesByFileOrder() {
        LevelGraph g = graph("""
                {"id": "late", "type": "set", "in": "early", "kind": "wall"},
                {"id": "side", "type": "set", "kind": "water"},
                {"id": "early", "type": "fill", "kind": "floor"},
                {"id": "unused", "type": "set", "in": "early", "kind": "wall"},
                {"id": "m", "type": "merge", "in": {"a": "late", "b": "side"}},
                {"id": "out", "type": "output", "in": "m"}
                """);
        assertThat(g.runOrder()).containsExactly("side", "early", "late", "m", "out");
        assertThat(g.output()).isEqualTo("out");
        assertThat(g.warnings()).containsExactly(
                "levelgen/test.graph.json: nodes[3] \"unused\": does not lead to output (not run)");
        assertThat(g.node("late").inputs()).containsExactly("early");
        assertThat(g.node("m").inputs()).containsExactly("late", "side");
        assertThat(g.node("late").params().has("in")).isFalse();
        assertThat(g.node("late").params().getString("kind")).isEqualTo("wall");
        assertThat(g.node("late").label()).isEqualTo("late");
        GeneratedLevel level = run(g, 1L, null);
        assertThat(level.stepCount()).isEqualTo(5);
        assertThat(level.stepName(0)).isEqualTo("side");
        assertThat(level.pipeline()).isEqualTo("levelgen/test");
    }

    // --- branches and merge --------------------------------------------------------------------------------------

    @Test
    void aStateUsedByTwoNodesIsCopiedNeverShared() {
        LevelGraph g = graph("""
                {"id": "base", "type": "fill", "kind": "floor"},
                {"id": "left", "type": "set", "in": "base", "kind": "wall", "x": 0, "y": 0, "w": 5, "h": 10},
                {"id": "right", "type": "set", "in": "base", "kind": "water", "x": 5, "y": 0, "w": 5, "h": 10},
                {"id": "m", "type": "merge", "in": {"a": "left", "b": "right"}, "mode": "kinds", "kinds": ["water"]},
                {"id": "out", "type": "output", "in": "m"}
                """);
        GenerationJob job = generator.generateAsync(g, 3L, null, GraphRun.defaults().keepStates());
        job.finishNow();
        assertThat(job.nodeState("left").grid().get(7, 3)).isEqualTo(1);    // left never saw right's water
        assertThat(job.nodeState("right").grid().get(2, 3)).isEqualTo(1);   // right never saw left's wall
        assertThat(job.nodeState("base").grid().count(1)).isEqualTo(100);  // the base kept its own copy
        GeneratedLevel level = job.result();
        assertThat(kind(level, 2, 3)).isEqualTo(2);
        assertThat(kind(level, 7, 3)).isEqualTo(3);
    }

    /** a: floor everywhere, wall column x = 0, tiles "floor" = 1, objects at (1,1) and (8,8), marks, a region. */
    static final String A = """
            {"id": "a0", "type": "fill", "kind": "floor"},
            {"id": "a1", "type": "set", "in": "a0", "kind": "wall", "x": 0, "y": 0, "w": 1, "h": 10},
            {"id": "a2", "type": "tile", "in": "a1", "layer": "ground", "gid": 1, "x": 0, "y": 0, "w": 10, "h": 10},
            {"id": "a3", "type": "obj", "in": "a2", "prefab": "a-near", "x": 1, "y": 1},
            {"id": "a4", "type": "obj", "in": "a3", "prefab": "a-far", "x": 8, "y": 8},
            {"id": "a5", "type": "markAt", "in": "a4", "name": "start", "x": 1, "y": 1},
            {"id": "a6", "type": "markAt", "in": "a5", "name": "exit", "x": 8, "y": 8},
            {"id": "a7", "type": "region", "in": "a6", "tag": "pool", "x": 6, "y": 6, "w": 3, "h": 3},
            {"id": "a", "type": "share", "in": "a7", "key": "who", "value": "a"},
            """;
    /** b: empty except a water square 6..8, tiles "ground" = 9 and "deco" = 5 there, an object, a mark, a region. */
    static final String B = """
            {"id": "b0", "type": "set", "kind": "water", "x": 6, "y": 6, "w": 3, "h": 3},
            {"id": "b1", "type": "tile", "in": "b0", "layer": "ground", "gid": 9, "x": 6, "y": 6, "w": 3, "h": 3},
            {"id": "b2", "type": "tile", "in": "b1", "layer": "deco", "gid": 5, "x": 6, "y": 6, "w": 3, "h": 3},
            {"id": "b3", "type": "obj", "in": "b2", "prefab": "b-fish", "x": 7, "y": 7},
            {"id": "b4", "type": "obj", "in": "b3", "prefab": "b-outside", "x": 2, "y": 2},
            {"id": "b5", "type": "markAt", "in": "b4", "name": "exit", "x": 7, "y": 7},
            {"id": "b6", "type": "markAt", "in": "b5", "name": "start", "x": 2, "y": 2},
            {"id": "b7", "type": "region", "in": "b6", "tag": "lake", "x": 6, "y": 6, "w": 3, "h": 3},
            {"id": "b8", "type": "share", "in": "b7", "key": "who", "value": "b"},
            {"id": "b", "type": "share", "in": "b8", "key": "lake", "value": "yes"},
            """;

    GeneratedLevel merge(String options) {
        return run(A + B + "{\"id\": \"m\", \"type\": \"merge\", \"in\": {\"a\": \"a\", \"b\": \"b\"}" + options
                + "}, {\"id\": \"out\", \"type\": \"output\", \"in\": \"m\"}");
    }

    static List<String> prefabs(GeneratedLevel l) {
        List<String> out = new ArrayList<>();
        for (PlacedObjects.PlacedObject o : l.objects().all()) {
            out.add(o.type);
        }
        return out;
    }

    @Test
    void mergeOverTakesEveryCellOfBThatIsNotSkip() {
        GeneratedLevel l = merge("");
        for (int y = 0; y < 10; y++) {
            for (int x = 0; x < 10; x++) {
                boolean in = x >= 6 && y >= 6 && x <= 8 && y <= 8;
                int expected = in ? 3 : (x == 0 ? 2 : 1);
                assertThat(kind(l, x, y)).as("cell %d,%d", x, y).isEqualTo(expected);
                assertThat(l.layers().find("ground").get(x, y)).isEqualTo(in ? 9 : 1);
                assertThat(l.layers().find("deco").get(x, y)).isEqualTo(in ? 5 : 0);
            }
        }
        assertThat(l.layers().all().get(0).name).isEqualTo("ground");   // a's layers first, then b's new ones
        assertThat(prefabs(l)).containsExactly("a-near", "b-fish");      // split: a's outside, b's inside
        assertThat(l.grid().mark("exit")).isEqualTo(new GridPoint2(7, 7));    // b's mark in a picked cell
        assertThat(l.grid().mark("start")).isEqualTo(new GridPoint2(1, 1));   // b's start is outside: a's kept
        assertThat(l.grid().regions().size).isEqualTo(2);
        assertThat(l.grid().regions().get(0).tag).isEqualTo("pool");
        assertThat(l.grid().regions().get(1).tag).isEqualTo("lake");
        assertThat((String) l.shared("who")).isEqualTo("a");
        assertThat((String) l.shared("lake")).isEqualTo("yes");
    }

    @Test
    void mergeOptions() {
        // skip water instead of empty: every cell but the lake takes b's empty
        GeneratedLevel skip = merge(", \"skip\": \"water\"");
        assertThat(kind(skip, 3, 3)).isEqualTo(0);
        assertThat(kind(skip, 7, 7)).isEqualTo(1);
        // kinds + where + as: b's water only where a is floor, written as wall
        GeneratedLevel as = merge(", \"mode\": \"kinds\", \"kinds\": [\"water\"], \"where\": [\"wall\"], \"as\": \"wall\"");
        assertThat(kind(as, 7, 7)).isEqualTo(1);   // a is floor there, not wall: not picked
        GeneratedLevel as2 = merge(", \"mode\": \"kinds\", \"kinds\": [\"water\"], \"where\": [\"floor\"], "
                + "\"as\": \"wall\"");
        assertThat(kind(as2, 7, 7)).isEqualTo(2);
        // rect: b's empty cells in the rect overwrite a
        GeneratedLevel rect = merge(", \"mode\": \"rect\", \"rect\": [1, 1, 2, 2]");
        assertThat(kind(rect, 1, 1)).isEqualTo(0);
        assertThat(kind(rect, 3, 3)).isEqualTo(1);
        assertThat(kind(rect, 7, 7)).isEqualTo(1);
        assertThat(rect.layers().find("ground").get(1, 1)).isEqualTo(0);   // b has 0 there
        assertThat(prefabs(rect)).containsExactly("a-far", "b-outside");   // a-near was in the rect, b-outside too
        // region: a's "pool" region
        GeneratedLevel region = merge(", \"mode\": \"region\", \"region\": \"pool\", \"tiles\": \"keep\"");
        assertThat(kind(region, 7, 7)).isEqualTo(3);
        assertThat(kind(region, 5, 5)).isEqualTo(1);
        assertThat(region.layers().find("ground").get(7, 7)).isEqualTo(1);   // tiles kept
        assertThat(region.layers().find("deco")).isNull();
        // objects
        assertThat(prefabs(merge(", \"objects\": \"a\""))).containsExactly("a-near", "a-far");
        assertThat(prefabs(merge(", \"objects\": \"b\""))).containsExactly("b-fish", "b-outside");
        assertThat(prefabs(merge(", \"objects\": \"both\""))).containsExactly("a-near", "a-far", "b-fish",
                "b-outside");
    }

    @Test
    void mergeOfANodeWithItselfAndBypass() {
        GeneratedLevel self = run("""
                {"id": "x", "type": "set", "kind": "water", "x": 0, "y": 0, "w": 2, "h": 2},
                {"id": "m", "type": "merge", "in": {"a": "x", "b": "x"}},
                {"id": "out", "type": "output", "in": "m"}
                """);
        assertThat(self.grid().count(3)).isEqualTo(4);
        GeneratedLevel bypassed = run("""
                {"id": "x", "type": "fill", "kind": "floor"},
                {"id": "y", "type": "set", "in": "x", "kind": "wall", "x": 0, "y": 0, "w": 2, "h": 2,
                 "enabled": false},
                {"id": "z", "type": "set", "kind": "water", "enabled": false},
                {"id": "m", "type": "merge", "in": {"a": "y", "b": "z"}, "enabled": false},
                {"id": "out", "type": "output", "in": "m"}
                """);
        assertThat(bypassed.grid().count(1)).isEqualTo(100);   // y passed x through; the merge gave a
        GeneratedLevel source = run("""
                {"id": "x", "type": "fill", "kind": "floor", "enabled": false},
                {"id": "out", "type": "output", "in": "x"}
                """);
        assertThat(source.grid().count(0)).isEqualTo(100);   // a bypassed source gives an empty level
    }

    // --- parameters ----------------------------------------------------------------------------------------------

    static final String PARAMS = "\"params\": [{\"name\": \"rooms\", \"type\": \"int\", \"default\": 7, \"min\": 3, "
            + "\"max\": 12}, {\"name\": \"lakes\", \"type\": \"float\", \"default\": 0.45, \"min\": 0.3, \"max\": 0.6},"
            + "{\"name\": \"wet\", \"type\": \"bool\", \"default\": false},"
            + "{\"name\": \"theme\", \"type\": \"string\", \"default\": \"stone\"}], ";

    LevelGraph echo() {
        return graph(PARAMS, """
                {"id": "e", "type": "echo", "n": {"$": "rooms"}, "f": {"$": "lakes"}, "w": {"$": "wet"},
                 "t": {"$": "theme"}, "d": {"$": "depth"}, "list": [1, {"$": "rooms"}, {"k": {"$": "theme"}}]},
                {"id": "out", "type": "output", "in": "e"}
                """);
    }

    @Test
    void referencesTakeDefaultsGameValuesAndBuiltIns() {
        LevelGraph g = echo();
        assertThat(g.params()).hasSize(4);
        assertThat(g.param("rooms").min()).isEqualTo(3f);
        assertThat(g.param("lakes").defaultValue()).isEqualTo("0.45");
        assertThat(g.node("e").params().get("n").getString("$")).isEqualTo("rooms");   // unresolved in the graph
        String defaults = run(g, 1L, null).shared("echo");
        assertThat(defaults).isEqualTo("{step:echo,n:7,f:0.44999998807907104,w:false,t:stone,d:0,"
                + "list:[1,7,{k:stone}]}");
        GenParams params = new GenParams();
        params.depth = 4;
        params.values.put("rooms", "9");
        params.values.put("lakes", "0.5");
        params.values.put("wet", "true");
        params.values.put("theme", "ice");
        String set = run(g, 1L, params).shared("echo");
        assertThat(set).isEqualTo("{step:echo,n:9,f:0.5,w:true,t:ice,d:4,list:[1,9,{k:ice}]}");
    }

    @Test
    void badGameValuesAreRejectedBeforeAnyNodeRuns() {
        LevelGraph g = echo();
        GenParams params = new GenParams();
        params.values.put("rooms", "20");
        params.values.put("lakes", "deep");
        assertThatThrownBy(() -> generator.generateAsync(g, 1L, params, GraphRun.defaults()))
                .isInstanceOf(ProcgenDataException.class)
                .hasMessageContaining("levelgen/test.graph.json")
                .satisfies(e -> assertThat(((ProcgenDataException) e).problems()).containsExactly(
                        "params \"rooms\": 20 is above the maximum 12",
                        "params \"lakes\": \"deep\" is not a float"));
    }

    // --- random streams, genId, attempts, states ------------------------------------------------------------------

    @Test
    void changingOneNodeLeavesEveryNodeNotDownstreamOfItUnchanged() {
        String before = """
                {"id": "noise", "type": "random"},
                {"id": "caves", "type": "cave", "fill": 0.45, "smooth": 3, "floor": "floor", "wall": "wall"},
                {"id": "m", "type": "merge", "in": {"a": "caves", "b": "noise"}, "mode": "kinds", "kinds": ["floor"]},
                {"id": "out", "type": "output", "in": "m"}
                """;
        String header = "{\"version\": 1, \"size\": [40, 30], \"kinds\": [\"empty\", \"floor\", \"wall\"], "
                + "\"attempts\": 1, \"nodes\": [";
        LevelGraph g1 = LevelGraph.parse(new JsonReader().parse(header + before + "]}"), "g1", "g1", steps);
        LevelGraph g2 = LevelGraph.parse(new JsonReader().parse(header
                + before.replace("\"fill\": 0.45", "\"fill\": 0.55") + "]}"), "g2", "g2", steps);
        int mergeDiffers = 0;
        for (long seed = 0; seed < 100; seed++) {
            GenerationJob j1 = generator.generateAsync(g1, seed, null, GraphRun.defaults().keepStates());
            GenerationJob j2 = generator.generateAsync(g2, seed, null, GraphRun.defaults().keepStates());
            j1.finishNow();
            j2.finishNow();
            assertThat(j2.nodeState("noise").checksum()).isEqualTo(j1.nodeState("noise").checksum());
            NodeState c1 = j1.nodeState("caves");
            NodeState c2 = j2.nodeState("caves");
            if (c1 == null || c2 == null || c1.checksum() != c2.checksum()) {
                mergeDiffers++;
            }
        }
        assertThat(mergeDiffers).isGreaterThan(90);   // the edited node itself does change
    }

    @Test
    void generatedObjectsGetStableUniqueIdsOutsideTheChecksum() {
        String nodes = """
                {"id": "base", "type": "bsp", "minLeaf": 8, "roomMin": 4},
                {"id": "items", "type": "place", "in": "base", "rules": [{"prefab": "coin", "count": 4}]},
                {"id": "more", "type": "obj", "in": "items", "prefab": "door", "x": 1, "y": 1},
                {"id": "out", "type": "output", "in": "more"}
                """;
        LevelGraph g = LevelGraph.parse(new JsonReader().parse(
                "{\"version\": 1, \"size\": [30, 30], \"kinds\": [\"empty\", \"floor\", \"wall\"], \"nodes\": ["
                        + nodes + "]}"), "levelgen/ids", "ids.graph.json", steps);
        GeneratedLevel l1 = run(g, 5L, null);
        GeneratedLevel l2 = run(g, 5L, null);
        Set<String> ids = new HashSet<>();
        List<String> order = new ArrayList<>();
        for (PlacedObjects.PlacedObject o : l1.objects().all()) {
            assertThat(ids.add(o.genId)).as("unique " + o.genId).isTrue();
            order.add(o.genId);
        }
        assertThat(order).containsExactly("items/0", "items/1", "items/2", "items/3", "more/0");
        List<String> again = new ArrayList<>();
        for (PlacedObjects.PlacedObject o : l2.objects().all()) {
            again.add(o.genId);
        }
        assertThat(again).isEqualTo(order);
        long sum = l1.checksum();
        l1.objects().all().get(0).genId = "renamed";
        assertThat(l1.checksum()).isEqualTo(sum);
    }

    @Test
    void attemptsRetryTheWholeGraphAndNameTheFailingNode() {
        LevelGraph flaky = graph("\"attempts\": 30, ", """
                {"id": "x", "type": "fill", "kind": "floor"},
                {"id": "dice", "type": "flaky", "in": "x"},
                {"id": "out", "type": "output", "in": "dice"}
                """);
        int retried = 0;
        for (long seed = 0; seed < 20; seed++) {
            GenerationJob job = generator.generateAsync(flaky, seed, null, GraphRun.defaults());
            job.finishNow();
            GeneratedLevel l = job.result();
            assertThat(l.grid().count(1)).isEqualTo(100);
            if (l.attempts() > 1) {
                retried++;
                assertThat(job.failedNode()).isEqualTo("dice");
                assertThat(job.lastReason()).isEqualTo("dice: unlucky");
                assertThat(l.attemptSeed()).isEqualTo(GenerationJob.attemptSeed(seed, l.attempts() - 1));
            }
        }
        assertThat(retried).isGreaterThan(5);
        LevelGraph never = graph("""
                {"id": "x", "type": "never"},
                {"id": "out", "type": "output", "in": "x"}
                """);
        GenerationJob job = generator.generateAsync(never, 1L, null, GraphRun.defaults().attempts(2));
        job.finishNow();
        assertThatThrownBy(job::result).isInstanceOf(LevelGenerationException.class)
                .hasMessageContaining("2 attempt(s)").hasMessageContaining("x: never works");
        assertThat(job.failedNode()).isEqualTo("x");
    }

    @Test
    void statesAreKeptOnlyWhenAskedWithTimesAndChecksums() {
        LevelGraph g = graph("""
                {"id": "x", "type": "fill", "kind": "floor"},
                {"id": "y", "type": "set", "in": "x", "kind": "wall"},
                {"id": "out", "type": "output", "in": "y"}
                """);
        GenerationJob plain = generator.generateAsync(g, 1L, null, GraphRun.defaults());
        plain.finishNow();
        assertThat(plain.nodeState("x")).isNull();
        GenerationJob kept = generator.generateAsync(g, 1L, null, GraphRun.defaults().keepStates());
        kept.finishNow();
        NodeState x = kept.nodeState("x");
        assertThat(x.grid().count(1)).isEqualTo(100);   // before y changed the shared chain state
        assertThat(kept.nodeState("out").checksum()).isEqualTo(kept.result().checksum());
        assertThat(x.checksum()).isNotEqualTo(kept.result().checksum());
        assertThat(x.nanos()).isGreaterThanOrEqualTo(0L);
        assertThat(kept.nodeState("missing")).isNull();
    }

    // --- generator, hot reload, pipelines ------------------------------------------------------------------------

    @Test
    void theGeneratorRunsGraphIdsAndKeepsTheLastGoodGraphOnReload() {
        String good = "{" + HEADER + "\"nodes\": [{\"id\": \"x\", \"type\": \"fill\", \"kind\": \"floor\"},"
                + "{\"id\": \"out\", \"type\": \"output\", \"in\": \"x\"}]}";
        assets.put("levelgen/g", good);
        assertThat(generator.generate("levelgen/g", 1L, null).grid().count(1)).isEqualTo(100);
        assertThat(generator.graph("levelgen/g").runOrder()).containsExactly("x", "out");
        assets.put("levelgen/g", good.replace("\"output\"", "\"outptu\""));
        assets.generation++;
        assertThat(generator.graph("levelgen/g").runOrder()).containsExactly("x", "out");   // previous kept
        assets.put("levelgen/g", good.replace("\"floor\"}", "\"wall\"}"));
        assets.generation++;
        assertThat(generator.generate("levelgen/g", 1L, null).grid().count(2)).isEqualTo(100);
    }

    @Test
    void pipelinesRejectGraphNodesAndGiveTheirObjectsIds() {
        assets.put("levelgen/p", "{" + HEADER + "\"steps\": [{\"step\": \"merge\"}]}");
        assertThatThrownBy(() -> generator.pipeline("levelgen/p"))
                .hasMessageContaining("steps[0].step: merge is a level graph node");
        assets.put("levelgen/q", "{" + HEADER + "\"steps\": [{\"step\": \"fill\", \"kind\": \"floor\"},"
                + "{\"step\": \"obj\", \"x\": 1, \"y\": 1}]}");
        GeneratedLevel l = generator.generate("levelgen/q", 1L, null);
        assertThat(l.objects().all().get(0).genId).isEqualTo("1:obj/0");
    }
}
