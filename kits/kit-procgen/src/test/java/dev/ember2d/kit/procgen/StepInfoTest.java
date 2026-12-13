package dev.ember2d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** F-075: every built-in step has a {@link StepInfo} that matches what the step reads. */
class StepInfoTest {

    private static final List<String> RESERVED = List.of("id", "type", "in", "enabled", "label", "editor", "step");

    /** The source file of each built-in step, for the read-keys scan. */
    private static final Map<String, List<String>> SOURCES = Map.ofEntries(
            Map.entry("gen/BasicSteps.java", List.of("fill", "border", "rect", "connect", "mark")),
            Map.entry("gen/CaveStep.java", List.of("cave")),
            Map.entry("gen/BspStep.java", List.of("bsp")),
            Map.entry("gen/WalkStep.java", List.of("walk")),
            Map.entry("gen/NoiseStep.java", List.of("noise")),
            Map.entry("gen/WfcStep.java", List.of("wfc")),
            Map.entry("paint/KindTiles.java", List.of("tiles")),
            Map.entry("paint/PaintSteps.java", List.of("paint", "autotile", "decorate")),
            Map.entry("place/MarkStep.java", List.of("marks")),
            Map.entry("place/PlaceStep.java", List.of("place")),
            Map.entry("check/CheckStep.java", List.of("check")),
            Map.entry("rooms/RoomSteps.java", List.of("rooms_graph", "rooms_grid", "rooms_chain")),
            Map.entry("rooms/ConnectorsStep.java", List.of("connectors")),
            Map.entry("graph/internal/MergeNode.java", List.of("merge")));

    /** Top-level parameter reads: {@code p.getInt("x"}, {@code c.kind("x"}, {@code c.params().getString("x"}, ... */
    private static final Pattern READ = Pattern.compile(
            "(?:\\bp\\.(?:get\\w*|has)|c\\.kind|c\\.params\\(\\)\\.(?:get\\w*|has)|kinds\\(c, p,)\\s*\\(?\\s*\"(\\w+)\"");
    /** The room steps' tile helper: {@code cell(c, x, y, kind, "wallLayer", "wallTile")}. */
    private static final Pattern CELL = Pattern.compile("cell\\(c, [^;]*?\"(\\w+)\", \"(\\w+)\"\\)");

    private static StepRegistry registry() {
        StepRegistry r = new StepRegistry();
        ProcgenKit.register(r);
        return r;
    }

    private static Path repo() {
        Path p = Paths.get("").toAbsolutePath();
        while (p != null && !Files.isDirectory(p.resolve("kits").resolve("kit-procgen"))) {
            p = p.getParent();
        }
        assertThat(p).as("repository root").isNotNull();
        return p;
    }

    @Test
    void everyBuiltInStepIsDescribed() {
        StepRegistry r = registry();
        for (String name : r.names()) {
            StepInfo info = r.info(name);
            assertThat(info).as(name).isNotNull();
            assertThat(info.help()).as(name + " help").isNotBlank();
            assertThat(StepInfo.CATEGORIES).as(name + " category").contains(info.category());
            Set<String> seen = new TreeSet<>();
            for (ParamInfo p : info.params()) {
                assertThat(seen.add(p.name())).as(name + "." + p.name() + " listed once").isTrue();
                assertThat(RESERVED).as(name + "." + p.name() + " is reserved").doesNotContain(p.name());
                assertThat(p.help()).as(name + "." + p.name() + " help").isNotBlank();
            }
        }
        assertThat(r.info("merge").category()).isEqualTo(StepInfo.FLOW);
        assertThat(r.info("output").params()).isEmpty();
        assertThat(r.info("marks").freeFields()).isTrue();
    }

    @Test
    void defaultsAreValid() {
        StepRegistry r = registry();
        for (String name : r.names()) {
            for (ParamInfo p : r.info(name).params()) {
                String at = name + "." + p.name();
                if (p.min() != null && p.max() != null) {
                    assertThat(p.min()).as(at + " range").isLessThanOrEqualTo(p.max());
                }
                String d = p.defaultValue();
                if (d == null) {
                    continue;
                }
                switch (p.type()) {
                    case INT -> {
                        int v = Integer.parseInt(d);
                        inRange(at, v, p);
                    }
                    case FLOAT -> {
                        float v = Float.parseFloat(d);
                        inRange(at, v, p);
                    }
                    case BOOL -> assertThat(d).as(at).isIn("true", "false");
                    case LIST, KIND_LIST -> assertThat(new JsonReader().parse(d).isArray()).as(at).isTrue();
                    case OBJECT -> assertThat(new JsonReader().parse(d).isObject()).as(at).isTrue();
                    default -> assertThat(d).as(at).isNotBlank();
                }
            }
        }
    }

    private static void inRange(String at, float v, ParamInfo p) {
        if (p.min() != null) {
            assertThat(v).as(at + " >= min").isGreaterThanOrEqualTo(p.min());
        }
        if (p.max() != null) {
            assertThat(v).as(at + " <= max").isLessThanOrEqualTo(p.max());
        }
    }

    @Test
    void everyFieldAStepReadsIsDescribed() throws IOException {
        StepRegistry r = registry();
        Path src = repo().resolve("kits/kit-procgen/src/main/java/dev/ember2d/kit/procgen");
        List<String> missing = new ArrayList<>();
        int keys = 0;
        for (Map.Entry<String, List<String>> e : SOURCES.entrySet()) {
            String text = Files.readString(src.resolve(e.getKey()), StandardCharsets.UTF_8);
            Set<String> read = new TreeSet<>();
            Matcher m = READ.matcher(text);
            while (m.find()) {
                read.add(m.group(1));
            }
            Matcher c = CELL.matcher(text);
            while (c.find()) {
                read.add(c.group(1));
                read.add(c.group(2));
            }
            read.remove("step");
            Set<String> described = new TreeSet<>();
            for (String step : e.getValue()) {
                for (ParamInfo p : r.info(step).params()) {
                    described.add(p.name());
                }
            }
            for (String k : read) {
                keys++;
                if (!described.contains(k)) {
                    missing.add(e.getKey() + " reads \"" + k + "\"");
                }
            }
        }
        assertThat(keys).as("keys found by the scan").isGreaterThan(80);
        assertThat(missing).isEmpty();
    }

    @Test
    void everyFieldTheDemosUseIsDescribed() throws IOException {
        StepRegistry r = registry();
        List<Path> files;
        try (Stream<Path> s = Files.walk(repo().resolve("demos"))) {
            files = s.filter(p -> {
                String f = p.getFileName().toString();
                String path = p.toString().replace('\\', '/');
                return (f.endsWith(".gen.json") || f.endsWith(".graph.json")) && path.contains("/core/assets/");
            }).toList();
        }
        assertThat(files.size()).as("demo pipelines and graphs").isGreaterThanOrEqualTo(10);
        List<String> missing = new ArrayList<>();
        for (Path f : files) {
            JsonValue json = new JsonReader().parse(Files.readString(f, StandardCharsets.UTF_8));
            boolean graph = json.has("nodes");
            for (JsonValue n = json.get(graph ? "nodes" : "steps").child; n != null; n = n.next) {
                String type = n.getString(graph ? "type" : "step");
                if (!r.has(type)) {
                    continue;   // a game's own step (demo-graph-preview's lanterns, F-075)
                }
                StepInfo info = r.info(type);
                assertThat(info).as(f.getFileName() + " " + type).isNotNull();
                if (info.freeFields()) {
                    continue;
                }
                for (JsonValue field = n.child; field != null; field = field.next) {
                    if (!RESERVED.contains(field.name) && info.param(field.name) == null) {
                        missing.add(f.getFileName() + " " + type + "." + field.name);
                    }
                }
            }
        }
        assertThat(missing).isEmpty();
    }

    @Test
    void registryKeepsAndDropsInfo() {
        StepRegistry r = new StepRegistry();
        StepInfo info = new StepInfo("Game", "a game's step", List.of(ParamInfo.of("x", ParamInfo.Type.INT, "1", "x")));
        r.step("mine", () -> c -> { }, info);
        assertThat(r.info("mine")).isSameAs(info);
        assertThat(r.info("mine").param("x").defaultValue()).isEqualTo("1");
        r.step("mine", () -> c -> { });
        assertThat(r.info("mine")).as("a replaced step loses its info").isNull();
        r.describe("mine", info);
        assertThat(r.info("mine")).isSameAs(info);
        assertThatThrownBy(() -> r.describe("other", info)).isInstanceOf(IllegalArgumentException.class);
    }
}
