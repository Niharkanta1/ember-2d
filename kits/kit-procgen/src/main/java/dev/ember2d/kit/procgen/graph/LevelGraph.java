package dev.ember2d.kit.procgen.graph;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.graph.internal.GraphAccess;
import dev.ember2d.kit.procgen.graph.internal.MergeNode;
import dev.ember2d.kit.procgen.graph.internal.OutputNode;
import dev.ember2d.kit.procgen.graph.internal.ParamRefs;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * A parsed, validated level graph (F-072, ADR-030), from {@code levelgen/<id>.graph.json}: the pipeline header
 * ({@code version}, {@code size}, {@code tileSize}, {@code kinds}, {@code tiles}, {@code attempts}), declared
 * {@code params}, and {@code nodes}, each with an ID, a type (a step name, {@code merge} or {@code output}), inputs
 * ({@code in}) and the step's own parameters. Immutable. Only nodes that lead to {@code output} run, in a topological
 * order with ties broken by file order; each node draws its random numbers from a stream keyed by its ID.
 */
@PublicApi
public final class LevelGraph {

    private static final Log LOG = Log.get("procgen");

    /** The graph's fields; {@code editor} holds the editor's view (zoom, scroll, F-075) and is ignored. */
    private static final List<String> FIELDS = List.of("version", "size", "tileSize", "kinds", "tiles", "attempts",
            "params", "nodes", "editor", "room");
    /** The room header's fields (F-076), written as the baked room map's properties. */
    public static final List<String> ROOM_FIELDS = List.of("tags", "weight", "min", "max", "difficulty", "empty");
    /** Node fields the graph reserves; every other field is the step's parameter. */
    static final List<String> RESERVED = List.of("id", "type", "in", "enabled", "label", "editor");
    private static final List<String> PARAM_FIELDS = List.of("name", "type", "default", "min", "max");
    /** Parameters every graph can refer to without declaring them. */
    private static final List<String> BUILT_IN = List.of("depth", "difficulty");

    static {
        GraphAccess.set(new GraphAccess.Bridge() {
            @Override
            public Step step(GraphNode node) {
                return node.step;
            }

            @Override
            public JsonValue stepParams(GraphNode node) {
                return node.stepParams;
            }

            @Override
            public boolean hasReferences(GraphNode node) {
                return node.references;
            }

            @Override
            public int index(GraphNode node) {
                return node.index;
            }

            @Override
            public String file(LevelGraph graph) {
                return graph.file;
            }

            @Override
            public boolean keepStates(GraphRun run) {
                return run.keepStates;
            }

            @Override
            public int attempts(GraphRun run) {
                return run.attempts;
            }

            @Override
            public NodeState nodeState(IntGrid grid, TileLayers layers, PlacedObjects objects, long nanos,
                    long checksum) {
                return new NodeState(grid, layers, objects, nanos, checksum);
            }

            @Override
            public ObjectMap<String, JsonValue> values(LevelGraph graph, GenParams params) {
                return graph.values(params);
            }

            @Override
            public Object plan(LevelGraph graph) {
                return graph.plan;
            }

            @Override
            public void plan(LevelGraph graph, Object plan) {
                graph.plan = plan;
            }
        });
    }

    private final String id;
    private final String file;
    private final int width;
    private final int height;
    private final int tileSize;
    private final CellKinds kinds;
    private final String tiles;
    private final int attempts;
    private final List<GraphParam> params;
    private final List<GraphNode> nodes;
    private final Map<String, GraphNode> byId;
    private final List<String> runOrder;
    private final String output;
    private final List<String> warnings;
    private final Map<String, String> room;
    /** The generator's evaluation plan, built on first use (immutable; a race builds it twice, harmlessly). */
    private volatile Object plan;

    private LevelGraph(String id, String file, int width, int height, int tileSize, CellKinds kinds, String tiles,
            int attempts, List<GraphParam> params, List<GraphNode> nodes, List<String> runOrder, String output,
            List<String> warnings, Map<String, String> room) {
        this.room = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(room));
        this.id = id;
        this.file = file;
        this.width = width;
        this.height = height;
        this.tileSize = tileSize;
        this.kinds = kinds;
        this.tiles = tiles;
        this.attempts = attempts;
        this.params = List.copyOf(params);
        this.nodes = List.copyOf(nodes);
        Map<String, GraphNode> map = new HashMap<>();
        for (GraphNode n : nodes) {
            map.put(n.id, n);
        }
        byId = map;
        this.runOrder = List.copyOf(runOrder);
        this.output = output;
        this.warnings = List.copyOf(warnings);
    }

    public String id() {
        return id;
    }

    /** The file the graph came from (for messages). */
    public String file() {
        return file;
    }

    /** Width in cells. */
    public int width() {
        return width;
    }

    /** Height in cells. */
    public int height() {
        return height;
    }

    /**
     * This graph at another size (F-078: a {@code subgraph} node runs its graph at the size of each region); the
     * nodes and the evaluation plan are shared. Returns this graph when the size is the same.
     */
    public LevelGraph resized(int newWidth, int newHeight) {
        if (newWidth == width && newHeight == height) {
            return this;
        }
        LevelGraph g = new LevelGraph(id, file, newWidth, newHeight, tileSize, kinds, tiles, attempts, params, nodes,
                runOrder, output, warnings, room);
        g.plan = plan;
        return g;
    }

    /** Tile size in pixels. */
    public int tileSize() {
        return tileSize;
    }

    public CellKinds kinds() {
        return kinds;
    }

    /**
     * The room header (F-076: a room graph's {@code "room": {"tags": [...], "weight": 2, ...}}) as map property text:
     * tags joined with commas, numbers as written. Empty without a header.
     */
    public Map<String, String> room() {
        return room;
    }

    /** The tile source map asset ID, as in pipelines, or null. */
    public String tiles() {
        return tiles;
    }

    public int attempts() {
        return attempts;
    }

    /** The declared parameters in file order. */
    public List<GraphParam> params() {
        return params;
    }

    /** A declared parameter by name, or null. */
    public GraphParam param(String name) {
        for (GraphParam p : params) {
            if (p.name().equals(name)) {
                return p;
            }
        }
        return null;
    }

    /** Every node in file order. */
    public List<GraphNode> nodes() {
        return nodes;
    }

    /** A node by ID, or null. */
    public GraphNode node(String nodeId) {
        return byId.get(nodeId);
    }

    /** The IDs of the nodes that lead to {@code output}, in evaluation order (ends with the output node). */
    public List<String> runOrder() {
        return runOrder;
    }

    /** The output node's ID. */
    public String output() {
        return output;
    }

    /** Nodes that do not lead to {@code output} (not run), one message each. */
    public List<String> warnings() {
        return warnings;
    }

    /**
     * Parses a graph.
     *
     * @param steps the node types: its step names, plus {@code merge} and {@code output} (built in)
     * @throws ProcgenDataException listing every problem, each with the node's index and ID
     */
    public static LevelGraph parse(JsonValue json, String id, String file, StepRegistry steps) {
        if (json == null || !json.isObject()) {
            throw new ProcgenDataException(file, List.of("must hold a JSON object"));
        }
        List<String> problems = new ArrayList<>();
        for (JsonValue f = json.child; f != null; f = f.next) {
            if (!FIELDS.contains(f.name)) {
                problems.add(f.name + ": unknown field (fields: " + FIELDS + ")");
            }
        }
        int version = json.getInt("version", 0);
        if (version > 1) {
            problems.add("version: " + version + " is newer than this Ember2D reads (1)");
        } else if (version != 1) {
            problems.add("version: must be 1");
        }
        JsonValue size = json.get("size");
        int w = 0;
        int h = 0;
        if (size == null || !size.isArray() || size.size != 2) {
            problems.add("size: required, [width, height] in cells");
        } else {
            w = size.getInt(0);
            h = size.getInt(1);
            if (w < 2 || h < 2 || w > 4096 || h > 4096) {
                problems.add("size: 2 to 4096 cells each way (was " + w + " x " + h + ")");
            }
        }
        int tileSize = json.getInt("tileSize", 16);
        if (tileSize <= 0) {
            problems.add("tileSize: must be > 0");
        }
        CellKinds kinds = null;
        JsonValue k = json.get("kinds");
        if (k == null || !k.isArray() || k.size == 0) {
            problems.add("kinds: required, a list of cell kind names (the first is id 0)");
        } else {
            List<String> names = new ArrayList<>();
            for (JsonValue c = k.child; c != null; c = c.next) {
                names.add(c.asString());
            }
            try {
                kinds = new CellKinds(names);
            } catch (IllegalArgumentException e) {
                problems.add("kinds: " + e.getMessage());
            }
        }
        int attempts = json.getInt("attempts", 10);
        if (attempts < 1) {
            problems.add("attempts: must be at least 1");
        }
        List<GraphParam> params = parseParams(json.get("params"), problems);
        Map<String, String> room = parseRoom(json.get("room"), problems);
        Map<String, GraphParam> declared = new LinkedHashMap<>();
        for (GraphParam p : params) {
            declared.put(p.name(), p);
        }

        // nodes
        List<GraphNode> nodes = new ArrayList<>();
        Map<String, Integer> ids = new HashMap<>();
        List<String> labels = new ArrayList<>();   // "nodes[i] \"id\"" per node, for messages
        JsonValue list = json.get("nodes");
        if (list == null || !list.isArray() || list.size == 0) {
            problems.add("nodes: must be a non-empty array");
        } else {
            int i = 0;
            for (JsonValue n = list.child; n != null; n = n.next, i++) {
                GraphNode node = parseNode(n, i, kinds, steps, declared, ids, problems);
                if (node != null) {
                    nodes.add(node);
                    labels.add(where(i, node.id));
                }
            }
        }

        // links, output, cycles
        Map<String, GraphNode> byId = new HashMap<>();
        for (GraphNode n : nodes) {
            byId.putIfAbsent(n.id, n);
        }
        List<GraphNode> outputs = new ArrayList<>();
        for (GraphNode n : nodes) {
            for (String in : n.inputs) {
                if (!byId.containsKey(in)) {
                    problems.add(where(n.index, n.id) + ": in: unknown node \"" + in + "\"");
                }
            }
            if (OutputNode.TYPE.equals(n.type)) {
                outputs.add(n);
            }
        }
        if (list != null && list.isArray() && list.size > 0) {
            if (outputs.isEmpty()) {
                problems.add("nodes: no output node (exactly one node of type \"output\")");
            } else if (outputs.size() > 1) {
                List<String> outIds = new ArrayList<>();
                for (GraphNode o : outputs) {
                    outIds.add(o.id);
                }
                problems.add("nodes: more than one output node " + outIds + " (exactly one)");
            }
        }
        problems.addAll(cycles(nodes, byId));
        if (!problems.isEmpty()) {
            throw new ProcgenDataException(file, problems);
        }

        String out = outputs.get(0).id;
        List<String> order = runOrder(nodes, byId, out);
        List<String> warnings = new ArrayList<>();
        TreeSet<String> run = new TreeSet<>(order);
        for (GraphNode n : nodes) {
            if (!run.contains(n.id)) {
                warnings.add(file + ": " + where(n.index, n.id) + ": does not lead to output (not run)");
            }
        }
        for (String warning : warnings) {
            LOG.warn(warning);
        }
        return new LevelGraph(id, file, w, h, tileSize, kinds, json.getString("tiles", null), attempts, params, nodes,
                order, out, warnings, room);
    }

    private static Map<String, String> parseRoom(JsonValue room, List<String> problems) {
        Map<String, String> out = new LinkedHashMap<>();
        if (room == null) {
            return out;
        }
        if (!room.isObject()) {
            problems.add("room: must be an object {\"tags\": [...], \"weight\": 1, ...}");
            return out;
        }
        for (JsonValue f = room.child; f != null; f = f.next) {
            if (!ROOM_FIELDS.contains(f.name)) {
                problems.add("room: unknown field \"" + f.name + "\" (known: " + ROOM_FIELDS + ")");
                continue;
            }
            if (f.isArray()) {
                List<String> parts = new ArrayList<>();
                for (JsonValue t = f.child; t != null; t = t.next) {
                    parts.add(t.asString());
                }
                out.put(f.name, String.join(",", parts));
            } else if (f.isNumber() || f.isString() || f.isBoolean()) {
                out.put(f.name, f.isNumber() && f.asDouble() == Math.rint(f.asDouble()) && !f.name.equals("weight")
                        && !f.name.equals("difficulty") ? Long.toString(f.asLong()) : f.asString());
            } else {
                problems.add("room: " + f.name + " must be a value or a list");
            }
        }
        return out;
    }

    private static String where(int index, String nodeId) {
        return "nodes[" + index + "]" + (nodeId == null ? "" : " \"" + nodeId + "\"");
    }

    private static boolean validId(String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_'
                    || c == '-' || c == '.' || c == ':';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static boolean validName(String s) {
        if (s.isEmpty() || (s.charAt(0) >= '0' && s.charAt(0) <= '9')) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_')) {
                return false;
            }
        }
        return true;
    }

    private static List<GraphParam> parseParams(JsonValue list, List<String> problems) {
        List<GraphParam> out = new ArrayList<>();
        if (list == null) {
            return out;
        }
        if (!list.isArray()) {
            problems.add("params: a list of {\"name\", \"type\", \"default\", \"min\", \"max\"}");
            return out;
        }
        int i = 0;
        TreeSet<String> names = new TreeSet<>();
        for (JsonValue p = list.child; p != null; p = p.next, i++) {
            String path = "params[" + i + "]";
            if (!p.isObject()) {
                problems.add(path + ": must be an object");
                continue;
            }
            int before = problems.size();
            for (JsonValue f = p.child; f != null; f = f.next) {
                if (!PARAM_FIELDS.contains(f.name)) {
                    problems.add(path + "." + f.name + ": unknown field (fields: " + PARAM_FIELDS + ")");
                }
            }
            String name = p.getString("name", null);
            if (name == null || !validName(name)) {
                problems.add(path + ".name: required, letters, digits and _ (not starting with a digit)");
                continue;
            }
            path = path + " \"" + name + "\"";
            if (!names.add(name)) {
                problems.add(path + ": declared twice");
            }
            String typeName = p.getString("type", null);
            GraphParam.Type type = null;
            if (typeName != null) {
                for (GraphParam.Type t : GraphParam.Type.values()) {
                    if (t.name().toLowerCase(java.util.Locale.ROOT).equals(typeName)) {
                        type = t;
                    }
                }
            }
            if (type == null) {
                problems.add(path + ".type: one of int, float, bool, string (was " + typeName + ")");
                continue;
            }
            boolean number = type == GraphParam.Type.INT || type == GraphParam.Type.FLOAT;
            Float min = null;
            Float max = null;
            for (String bound : List.of("min", "max")) {
                JsonValue b = p.get(bound);
                if (b == null) {
                    continue;
                }
                if (!number) {
                    problems.add(path + "." + bound + ": only for int and float parameters");
                } else if (!b.isNumber()) {
                    problems.add(path + "." + bound + ": must be a number");
                } else if (bound.equals("min")) {
                    min = b.asFloat();
                } else {
                    max = b.asFloat();
                }
            }
            if (min != null && max != null && min > max) {
                problems.add(path + ": min is above max");
            }
            JsonValue d = p.get("default");
            String text = null;
            if (d == null) {
                problems.add(path + ".default: required");
            } else if (type == GraphParam.Type.STRING && !d.isString()) {
                problems.add(path + ".default: must be a string");
            } else if (type == GraphParam.Type.BOOL && !d.isBoolean()) {
                problems.add(path + ".default: must be true or false");
            } else if (number && !d.isNumber()) {
                problems.add(path + ".default: must be a number");
            } else if (type == GraphParam.Type.INT && d.isDouble() && d.asDouble() != Math.rint(d.asDouble())) {
                problems.add(path + ".default: " + d.asString() + " is not an int");
            } else {
                text = type == GraphParam.Type.INT ? Long.toString(d.asLong()) : d.asString();
                GraphParam check = new GraphParam(name, type, text, min, max);
                String problem = check.problem(text);
                if (problem != null) {
                    problems.add(path + ".default: " + problem);
                }
            }
            if (problems.size() == before) {
                out.add(new GraphParam(name, type, text, min, max));
            }
        }
        return out;
    }

    private static GraphNode parseNode(JsonValue n, int i, CellKinds kinds, StepRegistry steps,
            Map<String, GraphParam> declared, Map<String, Integer> ids, List<String> problems) {
        if (!n.isObject()) {
            problems.add(where(i, null) + ": must be an object");
            return null;
        }
        JsonValue idValue = n.get("id");
        String nodeId = idValue != null && idValue.isString() ? idValue.asString() : null;
        String at = where(i, nodeId);
        if (nodeId == null) {
            problems.add(at + ": id: required, letters, digits, _, -, . or :");
        } else if (!validId(nodeId)) {
            problems.add(at + ": id: letters, digits, _, -, . or : only (never /)");
        } else if (ids.containsKey(nodeId)) {
            problems.add(at + ": duplicate ID (also nodes[" + ids.get(nodeId) + "])");
        } else {
            ids.put(nodeId, i);
        }
        String type = n.getString("type", null);
        Step step = null;
        if (type == null) {
            problems.add(at + ": type: required, a node type");
        } else if (MergeNode.TYPE.equals(type) && !steps.has(type)) {
            step = new MergeNode();
        } else if (OutputNode.TYPE.equals(type) && !steps.has(type)) {
            step = new OutputNode();
        } else {
            step = steps.create(type);
            if (step == null) {
                TreeSet<String> known = new TreeSet<>(steps.names());
                known.add(MergeNode.TYPE);
                known.add(OutputNode.TYPE);
                problems.add(at + ": type: unknown node type \"" + type + "\"; types: " + known);
            }
        }

        // inputs
        List<String> inputs = new ArrayList<>();
        JsonValue in = n.get("in");
        if (MergeNode.TYPE.equals(type)) {
            if (in == null || !in.isObject() || !in.has("a") || !in.has("b")) {
                problems.add(at + ": in: merge needs inputs a and b: \"in\": {\"a\": \"<node>\", \"b\": \"<node>\"}");
            } else {
                for (JsonValue port = in.child; port != null; port = port.next) {
                    if (!port.name.equals("a") && !port.name.equals("b")) {
                        problems.add(at + ": in." + port.name + ": merge has inputs a and b only");
                    }
                }
                for (String port : List.of("a", "b")) {
                    JsonValue v = in.get(port);
                    if (!v.isString()) {
                        problems.add(at + ": in." + port + ": a node ID");
                    } else {
                        inputs.add(v.asString());
                    }
                }
            }
        } else if (in != null) {
            if (!in.isString()) {
                problems.add(at + ": in: a node ID (only merge has ports a and b)");
            } else {
                inputs.add(in.asString());
            }
        } else if (OutputNode.TYPE.equals(type)) {
            problems.add(at + ": in: output needs an input");
        }

        JsonValue enabledValue = n.get("enabled");
        if (enabledValue != null && !enabledValue.isBoolean()) {
            problems.add(at + ": enabled: true or false");
        }
        boolean enabled = enabledValue == null || !enabledValue.isBoolean() || enabledValue.asBoolean();
        String label = n.getString("label", nodeId);
        float ex = 0f;
        float ey = 0f;
        JsonValue editor = n.get("editor");
        if (editor != null) {
            if (!editor.isObject()) {
                problems.add(at + ": editor: {\"x\": ..., \"y\": ...}");
            } else {
                ex = editor.getFloat("x", 0f);
                ey = editor.getFloat("y", 0f);
            }
        }

        // the step's own parameters
        JsonValue own = new JsonValue(JsonValue.ValueType.object);
        JsonValue stepParams = new JsonValue(JsonValue.ValueType.object);
        stepParams.addChild("step", new JsonValue(type == null ? "" : type));
        for (JsonValue f = n.child; f != null; f = f.next) {
            if (RESERVED.contains(f.name)) {
                continue;
            }
            if ("step".equals(f.name)) {
                problems.add(at + ": step: not a node field (the node's type is its step)");
                continue;
            }
            own.addChild(f.name, ParamRefs.copy(f));
            stepParams.addChild(f.name, ParamRefs.copy(f));
        }
        List<String> refs = new ArrayList<>();
        ParamRefs.collect(own, refs);
        boolean refsOk = true;
        for (String ref : refs) {
            if (ref.isEmpty()) {
                problems.add(at + ": a reference is {\"$\": \"<parameter name>\"} and nothing else");
                refsOk = false;
            } else if (!declared.containsKey(ref) && !BUILT_IN.contains(ref)) {
                problems.add(at + ": \"$\": \"" + ref + "\" is not a declared parameter (params: "
                        + declared.keySet() + ")");
                refsOk = false;
            }
        }
        if (step != null && kinds != null && refsOk) {
            JsonValue resolved = ParamRefs.resolve(stepParams, name -> defaultValue(declared.get(name), name));
            List<String> found = new ArrayList<>();
            try {
                step.validate(resolved, kinds, found);
            } catch (IllegalArgumentException e) {
                found.add(e.getMessage());
            }
            for (String p : found) {
                problems.add(at + " (" + type + "): " + p);
            }
        }
        if (nodeId == null || type == null) {
            return null;
        }
        return new GraphNode(nodeId, type, label, inputs, enabled, own, ex, ey, i, stepParams, step,
                !refs.isEmpty());
    }

    /** A node's value for a declared parameter's default, or 0 for {@code depth} and {@code difficulty}. */
    private static JsonValue defaultValue(GraphParam p, String name) {
        if (p == null) {
            return "difficulty".equals(name) ? new JsonValue(0.0) : new JsonValue(0L);
        }
        return value(p, p.defaultValue());
    }

    private static JsonValue value(GraphParam p, String text) {
        String t = text.trim();
        switch (p.type()) {
            case INT:
                return new JsonValue(Integer.parseInt(t));
            case FLOAT:
                return new JsonValue((double) Float.parseFloat(t));
            case BOOL:
                return new JsonValue(Boolean.parseBoolean(t));
            default:
                return new JsonValue(text);
        }
    }

    private ObjectMap<String, JsonValue> values(GenParams gen) {
        ObjectMap<String, JsonValue> out = new ObjectMap<>();
        List<String> problems = new ArrayList<>();
        for (GraphParam p : params) {
            String text = gen == null ? null : gen.values.get(p.name());
            if (text == null) {
                text = p.defaultValue();
            } else {
                String problem = p.problem(text);
                if (problem != null) {
                    problems.add("params \"" + p.name() + "\": " + problem);
                    continue;
                }
            }
            out.put(p.name(), value(p, text));
        }
        if (!problems.isEmpty()) {
            throw new ProcgenDataException(file, problems);
        }
        if (!out.containsKey("depth")) {
            out.put("depth", new JsonValue(gen == null ? 0L : gen.depth));
        }
        if (!out.containsKey("difficulty")) {
            out.put("difficulty", new JsonValue(gen == null ? 0.0 : gen.difficulty));
        }
        return out;
    }

    /** The cycles among the nodes, one message each ({@code a -> b -> a}). */
    private static List<String> cycles(List<GraphNode> nodes, Map<String, GraphNode> byId) {
        List<String> out = new ArrayList<>();
        Map<String, Integer> color = new HashMap<>();   // absent: new, 1: on the path, 2: done
        for (GraphNode start : nodes) {
            if (color.containsKey(start.id)) {
                continue;
            }
            List<String> path = new ArrayList<>();
            visit(start, byId, color, path, out);
        }
        return out;
    }

    private static void visit(GraphNode n, Map<String, GraphNode> byId, Map<String, Integer> color, List<String> path,
            List<String> out) {
        color.put(n.id, 1);
        path.add(n.id);
        for (String in : n.inputs) {
            GraphNode next = byId.get(in);
            if (next == null) {
                continue;
            }
            Integer c = color.get(next.id);
            if (c == null) {
                visit(next, byId, color, path, out);
            } else if (c == 1) {
                List<String> cycle = new ArrayList<>(path.subList(path.indexOf(next.id), path.size()));
                Collections.reverse(cycle);   // in data-flow order
                int first = 0;                // start at the node that comes first in the file
                for (int k = 1; k < cycle.size(); k++) {
                    if (byId.get(cycle.get(k)).index < byId.get(cycle.get(first)).index) {
                        first = k;
                    }
                }
                Collections.rotate(cycle, -first);
                cycle.add(cycle.get(0));
                out.add("nodes: cycle " + String.join(" -> ", cycle));
            }
        }
        path.remove(path.size() - 1);
        color.put(n.id, 2);
    }

    /** The nodes that lead to {@code out}, topologically, ties broken by file order. */
    private static List<String> runOrder(List<GraphNode> nodes, Map<String, GraphNode> byId, String out) {
        TreeSet<String> needed = new TreeSet<>();
        List<String> stack = new ArrayList<>();
        stack.add(out);
        while (!stack.isEmpty()) {
            String id = stack.remove(stack.size() - 1);
            if (needed.add(id)) {
                stack.addAll(byId.get(id).inputs);
            }
        }
        List<String> order = new ArrayList<>();
        TreeSet<String> done = new TreeSet<>();
        while (order.size() < needed.size()) {
            for (GraphNode n : nodes) {   // file order: the first ready node runs next
                if (!needed.contains(n.id) || done.contains(n.id) || !done.containsAll(n.inputs)) {
                    continue;
                }
                order.add(n.id);
                done.add(n.id);
                break;
            }
        }
        return order;
    }
}
