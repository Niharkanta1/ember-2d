package dev.ember2d.kit.procgen.graph;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.graph.internal.ParamRefs;
import java.util.ArrayList;
import java.util.List;

/**
 * Turns a pipeline ({@code *.gen.json}) into a level graph with the same results (F-072): each step becomes a node
 * with ID {@code "<index>:<step>"} (the random-number salt pipelines use, so the level for a seed is identical), its
 * input the previous node, laid out left to right; an {@code output} node {@code "out"} ends the chain. The editor's
 * "Open as Graph" uses it.
 */
@PublicApi
public final class PipelineGraphs {

    /** Horizontal distance between converted nodes in the editor's canvas. */
    public static final float SPACING = 220f;

    private static final List<String> HEADER = List.of("version", "size", "tileSize", "kinds", "tiles", "attempts");

    private PipelineGraphs() {
    }

    /**
     * The graph JSON of a pipeline.
     *
     * @throws IllegalArgumentException when the pipeline is not an object with a {@code steps} list, a step has no
     *     {@code step} name, or a step has a field the graph reserves ({@code id}, {@code type}, {@code in},
     *     {@code enabled}, {@code label}, {@code editor})
     */
    public static JsonValue convert(JsonValue pipeline) {
        if (pipeline == null || !pipeline.isObject() || pipeline.get("steps") == null
                || !pipeline.get("steps").isArray()) {
            throw new IllegalArgumentException("a pipeline is an object with a \"steps\" list");
        }
        List<String> problems = new ArrayList<>();
        JsonValue graph = new JsonValue(JsonValue.ValueType.object);
        for (JsonValue f = pipeline.child; f != null; f = f.next) {
            if (HEADER.contains(f.name)) {
                graph.addChild(f.name, ParamRefs.copy(f));
            }
        }
        JsonValue nodes = new JsonValue(JsonValue.ValueType.array);
        String previous = null;
        int i = 0;
        for (JsonValue s = pipeline.get("steps").child; s != null; s = s.next, i++) {
            String name = s.isObject() ? s.getString("step", null) : null;
            if (name == null) {
                problems.add("steps[" + i + "]: no \"step\" name");
                continue;
            }
            String id = i + ":" + name;
            JsonValue node = new JsonValue(JsonValue.ValueType.object);
            node.addChild("id", new JsonValue(id));
            node.addChild("type", new JsonValue(name));
            if (previous != null) {
                node.addChild("in", new JsonValue(previous));
            }
            for (JsonValue f = s.child; f != null; f = f.next) {
                if ("step".equals(f.name)) {
                    continue;
                }
                if (LevelGraph.RESERVED.contains(f.name)) {
                    problems.add("steps[" + i + "]." + f.name + ": a field name level graphs reserve");
                    continue;
                }
                node.addChild(f.name, ParamRefs.copy(f));
            }
            node.addChild("editor", editor(SPACING * i));
            nodes.addChild(node);
            previous = id;
        }
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException("cannot convert the pipeline: " + String.join("; ", problems));
        }
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("id", new JsonValue("out"));
        out.addChild("type", new JsonValue("output"));
        if (previous != null) {
            out.addChild("in", new JsonValue(previous));
        }
        out.addChild("editor", editor(SPACING * i));
        nodes.addChild(out);
        graph.addChild("nodes", nodes);
        return graph;
    }

    private static JsonValue editor(float x) {
        JsonValue e = new JsonValue(JsonValue.ValueType.object);
        e.addChild("x", new JsonValue((long) x));
        e.addChild("y", new JsonValue(0L));
        return e;
    }
}
