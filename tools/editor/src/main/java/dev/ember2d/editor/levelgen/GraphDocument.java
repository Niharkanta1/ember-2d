package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import com.badlogic.gdx.utils.SerializationException;
import dev.ember2d.editor.io.JsonLayout;
import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.map.MapFiles;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.graph.LevelGraph;
import dev.ember2d.kit.procgen.graph.PipelineGraphs;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A level graph file ({@code *.graph.json}, F-072) as the Level Graph tab edits it (F-075): nodes with their inputs,
 * parameters, bypass and canvas positions (under each node's {@code editor}), and the graph's header and declared
 * parameters. Unknown fields, key order and the file's layout are kept; every edit is one undo step; saving writes a
 * temporary file first and never refuses invalid work in progress (the game's load reports it).
 */
public final class GraphDocument {

    /** The merge node's input ports; every other node has one port, {@link #IN}. */
    public static final List<String> MERGE_PORTS = List.of("a", "b");
    public static final String IN = "in";
    public static final String MERGE = "merge";
    public static final String OUTPUT = "output";
    /** The declared parameter types as written. */
    public static final List<String> PARAM_TYPES = List.of("int", "float", "bool", "string");
    private static final int HISTORY = 200;
    private static final Pattern NODE_AT = Pattern.compile("nodes\\[(\\d+)\\](?: \"([^\"]*)\")?");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_.:\\-]+");

    /** One node as the canvas draws it; {@code inputs} maps a port to the node ID it reads. */
    public record Node(int index, String id, String type, String label, boolean enabled, Map<String, String> inputs,
                       float x, float y) {
        public boolean merge() {
            return MERGE.equals(type);
        }

        /** The input ports in order. */
        public List<String> ports() {
            return merge() ? MERGE_PORTS : List.of(IN);
        }
    }

    /** A declared graph parameter as written (texts as in the file, null when missing). */
    public record Param(String name, String type, String defaultValue, String min, String max) {
    }

    /** A problem of {@link LevelGraph#parse}, with the node it names (or null). */
    public record Problem(String message, String nodeId) {
    }

    private final Path file;
    private JsonTree.Node root;
    private final JsonLayout layout;
    private final Deque<JsonTree.Node> undo = new ArrayDeque<>();
    private final Deque<JsonTree.Node> redo = new ArrayDeque<>();
    private String savedText;
    private int version;

    private GraphDocument(Path file, JsonTree.Node root, JsonLayout layout, String savedText) {
        this.file = file;
        this.root = root;
        this.layout = layout;
        this.savedText = savedText;
    }

    /**
     * Reads a graph.
     *
     * @throws IOException when the file cannot be read or is not a JSON object (the message names the file)
     */
    public static GraphDocument load(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        JsonTree.Node root = JsonTree.parse(text, file.getFileName().toString());
        if (root.type != JsonTree.Type.OBJECT) {
            throw new IOException(file.getFileName() + ": a level graph is a JSON object");
        }
        JsonLayout layout = JsonLayout.of(text, root);
        return new GraphDocument(file, root, layout, layout.write(root));
    }

    /** A new document for text not on disk yet (a template, a converted pipeline); dirty until saved. */
    public static GraphDocument create(Path file, String text) throws IOException {
        JsonTree.Node root = JsonTree.parse(text, file.getFileName().toString());
        if (root.type != JsonTree.Type.OBJECT) {
            throw new IOException(file.getFileName() + ": a level graph is a JSON object");
        }
        return new GraphDocument(file, root, JsonLayout.DEFAULT, null);
    }

    /**
     * The graph text of a pipeline file ({@code *.gen.json}): "Open as Graph" (F-075), by
     * {@link PipelineGraphs#convert} (the level for each seed is the pipeline's).
     *
     * @throws IOException when the file cannot be read, is not JSON, or is not a pipeline
     */
    public static String fromPipeline(Path pipeline) throws IOException {
        String text = Files.readString(pipeline, StandardCharsets.UTF_8);
        JsonValue json;
        try {
            json = new JsonReader().parse(text);
        } catch (SerializationException e) {
            throw new IOException(pipeline.getFileName() + ": not JSON (" + e.getMessage() + ")", e);
        }
        JsonValue graph;
        try {
            graph = PipelineGraphs.convert(json);
        } catch (IllegalArgumentException e) {
            throw new IOException(pipeline.getFileName() + ": " + e.getMessage(), e);
        }
        JsonTree.Node tree = JsonTree.parse(graph.toJson(JsonWriter.OutputType.json), pipeline.getFileName()
                .toString());
        return JsonLayout.DEFAULT.write(tree);
    }

    /** Where Open as Graph saves a pipeline's graph: {@code <name>.graph.json} beside it (2, 3, ... if taken). */
    public static Path graphFileFor(Path pipeline) {
        String name = pipeline.getFileName().toString();
        String base = name.endsWith(".gen.json") ? name.substring(0, name.length() - ".gen.json".length())
                : name.replaceFirst("\\.json$", "");
        Path dir = pipeline.toAbsolutePath().getParent();
        Path out = dir.resolve(base + ".graph.json");
        for (int i = 2; Files.exists(out); i++) {
            out = dir.resolve(base + i + ".graph.json");
        }
        return out;
    }

    public Path file() {
        return file;
    }

    /** Changes with every edit, undo and redo. */
    public int version() {
        return version;
    }

    /** The file's text as it would be saved. */
    public String text() {
        return layout.write(root);
    }

    public boolean dirty() {
        return savedText == null || !text().equals(savedText);
    }

    // ------------------------------------------------------------------ reading

    public List<Node> nodes() {
        List<Node> out = new ArrayList<>();
        JsonTree.Node list = root.get("nodes");
        if (list == null || list.items == null) {
            return out;
        }
        for (int i = 0; i < list.items.size(); i++) {
            JsonTree.Node n = list.items.get(i);
            if (n.type != JsonTree.Type.OBJECT) {
                continue;
            }
            String id = n.string("id", null);
            String type = n.string("type", null);
            Map<String, String> inputs = new LinkedHashMap<>();
            JsonTree.Node in = n.get(IN);
            if (in != null && in.type == JsonTree.Type.STRING) {
                inputs.put(IN, in.text);
            } else if (in != null && in.type == JsonTree.Type.OBJECT) {
                for (Map.Entry<String, JsonTree.Node> e : in.fields.entrySet()) {
                    if (e.getValue().type == JsonTree.Type.STRING) {
                        inputs.put(e.getKey(), e.getValue().text);
                    }
                }
            }
            JsonTree.Node enabled = n.get("enabled");
            JsonTree.Node editor = n.get("editor");
            float x = editor == null || editor.type != JsonTree.Type.OBJECT ? 0f : (float) editor.number("x", 0);
            float y = editor == null || editor.type != JsonTree.Type.OBJECT ? 0f : (float) editor.number("y", 0);
            out.add(new Node(i, id, type, n.string("label", id), enabled == null || enabled.type
                    != JsonTree.Type.BOOLEAN || Boolean.parseBoolean(enabled.text), inputs, x, y));
        }
        return out;
    }

    /** A node by ID, or null. */
    public Node node(String id) {
        for (Node n : nodes()) {
            if (id != null && id.equals(n.id())) {
                return n;
            }
        }
        return null;
    }

    /** A node's own parameters (every field but the reserved ones), as the tree (read only: edit through set). */
    public Map<String, JsonTree.Node> params(String id) {
        Map<String, JsonTree.Node> out = new LinkedHashMap<>();
        JsonTree.Node n = raw(id);
        if (n == null) {
            return out;
        }
        for (Map.Entry<String, JsonTree.Node> e : n.fields.entrySet()) {
            if (!reserved(e.getKey())) {
                out.put(e.getKey(), e.getValue());
            }
        }
        return out;
    }

    /** Whether a node field is one the graph reserves (not a step parameter). */
    public static boolean reserved(String field) {
        return List.of("id", "type", IN, "enabled", "label", "editor").contains(field);
    }

    public int width() {
        JsonTree.Node s = root.get("size");
        return s == null || s.items == null || s.items.size() != 2 ? 0 : (int) Double.parseDouble(s.items.get(0).text);
    }

    public int height() {
        JsonTree.Node s = root.get("size");
        return s == null || s.items == null || s.items.size() != 2 ? 0 : (int) Double.parseDouble(s.items.get(1).text);
    }

    public int tileSize() {
        return (int) root.number("tileSize", 16);
    }

    public int attempts() {
        return (int) root.number("attempts", 10);
    }

    /** The tile source map's asset ID, or null. */
    public String tiles() {
        return root.string("tiles", null);
    }

    public List<String> kinds() {
        List<String> out = new ArrayList<>();
        JsonTree.Node k = root.get("kinds");
        if (k != null && k.items != null) {
            for (JsonTree.Node n : k.items) {
                out.add(n.text);
            }
        }
        return out;
    }

    public List<Param> params() {
        List<Param> out = new ArrayList<>();
        JsonTree.Node list = root.get("params");
        if (list == null || list.items == null) {
            return out;
        }
        for (JsonTree.Node p : list.items) {
            if (p.type == JsonTree.Type.OBJECT) {
                out.add(new Param(p.string("name", null), p.string("type", null), text(p.get("default")),
                        text(p.get("min")), text(p.get("max"))));
            }
        }
        return out;
    }

    /** The view saved under the graph's {@code editor}: {zoom, scrollX, scrollY}, or null. */
    public float[] view() {
        JsonTree.Node e = root.get("editor");
        if (e == null || e.type != JsonTree.Type.OBJECT) {
            return null;
        }
        JsonTree.Node scroll = e.get("scroll");
        float sx = 0f;
        float sy = 0f;
        if (scroll != null && scroll.items != null && scroll.items.size() == 2) {
            sx = Float.parseFloat(scroll.items.get(0).text);
            sy = Float.parseFloat(scroll.items.get(1).text);
        }
        return new float[] {(float) e.number("zoom", 1), sx, sy};
    }

    private static String text(JsonTree.Node n) {
        return n == null ? null : n.text;
    }

    // ------------------------------------------------------------------ problems

    /**
     * A registry for checking this graph in the editor: the built-in steps plus, for each node type the file uses
     * that is not built in (a game's own step), a step that accepts any parameters.
     */
    public StepRegistry registry() {
        return registry(GameSteps.builtIn());
    }

    /**
     * The game's registry ({@link GameSteps#registry()}) plus no-op placeholders for the node types it does not
     * register, so the rest of the graph is still checked (F-075).
     */
    public StepRegistry registry(GameSteps game) {
        StepRegistry r = game.registry();
        for (Node n : nodes()) {
            if (n.type() != null && !r.has(n.type())) {
                r.step(n.type(), () -> c -> { });
            }
        }
        return r;
    }

    /**
     * Why the graph is not a room graph (F-076: Bake to Room needs a {@code connectors} node right before the output),
     * or null when it is.
     */
    public String roomGraphProblem() {
        for (Node n : nodes()) {
            if (OUTPUT.equals(n.type())) {
                Node in = node(n.inputs().get(IN));
                if (in != null && "connectors".equals(in.type()) && in.enabled()) {
                    return null;
                }
                return "Bake to Room needs a connectors node (Rooms) right before the output, so the room has "
                        + "connectors.";
            }
        }
        return "The graph has no output node.";
    }

    /** The node types the file uses that are not built in (a game's own steps, unchecked in the editor). */
    public Set<String> gameTypes() {
        return unknownTypes(GameSteps.builtIn());
    }

    /** The node types the file uses that neither the built-in steps nor the game's setups register. */
    public Set<String> unknownTypes(GameSteps game) {
        StepRegistry r = game.registry();
        Set<String> out = new TreeSet<>();
        for (Node n : nodes()) {
            if (n.type() != null && !r.has(n.type())) {
                out.add(n.type());
            }
        }
        return out;
    }

    /** Every problem {@link LevelGraph#parse} finds in the graph as it is now, then its warnings. */
    public List<Problem> problems() {
        return problems(registry());
    }

    /** {@link #problems()} with a given registry (the game's own, when it is known). */
    public List<Problem> problems(StepRegistry steps) {
        List<Problem> out = new ArrayList<>();
        Map<Integer, String> ids = new HashMap<>();
        for (Node n : nodes()) {
            ids.put(n.index(), n.id());
        }
        try {
            LevelGraph g = parse(steps);
            for (String w : g.warnings()) {
                out.add(problem("warning: " + w, ids));
            }
        } catch (ProcgenDataException e) {
            for (String p : e.problems()) {
                out.add(problem(p, ids));
            }
        }
        return out;
    }

    /**
     * The graph as the game parses it.
     *
     * @throws ProcgenDataException listing every problem
     */
    public LevelGraph parse(StepRegistry steps) {
        String name = file.getFileName().toString();
        String id = name.endsWith(".graph.json") ? name.substring(0, name.length() - ".graph.json".length()) : name;
        return parse(steps, id);
    }

    /** {@link #parse(StepRegistry)} with the graph's asset ID (its manifest ID, recorded in baked maps). */
    public LevelGraph parse(StepRegistry steps, String id) {
        return LevelGraph.parse(new JsonReader().parse(text()), id, file.getFileName().toString(), steps);
    }

    private static Problem problem(String message, Map<Integer, String> ids) {
        Matcher m = NODE_AT.matcher(message);
        String node = null;
        if (m.find()) {
            node = m.group(2) != null ? m.group(2) : ids.get(Integer.parseInt(m.group(1)));
        }
        return new Problem(message, node);
    }

    // ------------------------------------------------------------------ node edits

    /** A free node ID for a type: the type, then type2, type3, ... */
    public String freeId(String base) {
        Set<String> taken = new HashSet<>();
        for (Node n : nodes()) {
            taken.add(n.id());
        }
        String b = base == null || base.isBlank() ? "node" : base.replaceAll("[^A-Za-z0-9_.\\-]", "_");
        if (!taken.contains(b)) {
            return b;
        }
        for (int i = 2;; i++) {
            if (!taken.contains(b + i)) {
                return b + i;
            }
        }
    }

    /** Adds a node of a type at a canvas position; returns its ID. */
    public String addNode(String type, float x, float y) {
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("Pick a node type");
        }
        String id = freeId(type);
        edit(() -> {
            JsonTree.Node n = JsonTree.Node.object();
            n.put("id", JsonTree.Node.string(id));
            n.put("type", JsonTree.Node.string(type));
            n.put("editor", position(x, y));
            nodeList().items.add(n);
        });
        return id;
    }

    /** Removes nodes; inputs that read them are disconnected. */
    public void removeNodes(Collection<String> ids) {
        Set<String> gone = new HashSet<>(ids);
        if (gone.isEmpty()) {
            return;
        }
        edit(() -> {
            nodeList().items.removeIf(n -> n.type == JsonTree.Type.OBJECT && gone.contains(n.string("id", null)));
            for (JsonTree.Node n : nodeList().items) {
                dropInputs(n, gone);
            }
        });
    }

    private static void dropInputs(JsonTree.Node n, Set<String> gone) {
        if (n.type != JsonTree.Type.OBJECT) {
            return;
        }
        JsonTree.Node in = n.get(IN);
        if (in == null) {
            return;
        }
        if (in.type == JsonTree.Type.STRING && gone.contains(in.text)) {
            n.put(IN, null);
        } else if (in.type == JsonTree.Type.OBJECT) {
            in.fields.values().removeIf(v -> v.type == JsonTree.Type.STRING && gone.contains(v.text));
            if (in.fields.isEmpty()) {
                n.put(IN, null);
            }
        }
    }

    /** Moves nodes to canvas positions (one undo step for a whole drag). */
    public void moveNodes(Map<String, float[]> positions) {
        if (positions.isEmpty()) {
            return;
        }
        edit(() -> {
            for (Map.Entry<String, float[]> e : positions.entrySet()) {
                JsonTree.Node n = raw(e.getKey());
                if (n == null) {
                    continue;
                }
                JsonTree.Node editor = n.get("editor");
                if (editor == null || editor.type != JsonTree.Type.OBJECT) {
                    n.put("editor", position(e.getValue()[0], e.getValue()[1]));
                } else {
                    editor.fields.put("x", JsonTree.Node.number(Math.round(e.getValue()[0])));
                    editor.fields.put("y", JsonTree.Node.number(Math.round(e.getValue()[1])));
                }
            }
        });
    }

    /**
     * Connects a node's output to another node's input port ({@link #IN}, or {@code a} / {@code b} of a merge).
     *
     * @throws IllegalArgumentException for an unknown node or port, a node reading itself, or a link that would make
     *     a cycle
     */
    public void connect(String from, String to, String port) {
        Node target = node(to);
        if (node(from) == null || target == null) {
            throw new IllegalArgumentException("No node " + (node(from) == null ? from : to));
        }
        if (!target.ports().contains(port)) {
            throw new IllegalArgumentException(to + " has no input " + port);
        }
        if (from.equals(to) || upstream(from).contains(to)) {
            throw new IllegalArgumentException("That link would make a loop: " + to + " already feeds " + from);
        }
        edit(() -> {
            JsonTree.Node n = raw(to);
            if (target.merge()) {
                JsonTree.Node in = n.get(IN);
                if (in == null || in.type != JsonTree.Type.OBJECT) {
                    in = JsonTree.Node.object();
                    putAfter(n, IN, in, "type");
                }
                in.fields.put(port, JsonTree.Node.string(from));
                if (in.fields.containsKey("a") && in.fields.containsKey("b")) {
                    // a before b, as written by hand
                    JsonTree.Node a = in.fields.remove("a");
                    JsonTree.Node b = in.fields.remove("b");
                    LinkedHashMap<String, JsonTree.Node> rest = new LinkedHashMap<>(in.fields);
                    in.fields.clear();
                    in.fields.put("a", a);
                    in.fields.put("b", b);
                    in.fields.putAll(rest);
                }
            } else if (n.get(IN) != null) {
                n.fields.put(IN, JsonTree.Node.string(from));
            } else {
                putAfter(n, IN, JsonTree.Node.string(from), "type");
            }
        });
    }

    /** The IDs of the nodes a node reads, directly or not. */
    public Set<String> upstream(String id) {
        Map<String, Node> byId = new HashMap<>();
        for (Node n : nodes()) {
            byId.put(n.id(), n);
        }
        Set<String> out = new LinkedHashSet<>();
        Deque<String> todo = new ArrayDeque<>();
        todo.push(id);
        while (!todo.isEmpty()) {
            Node n = byId.get(todo.pop());
            if (n == null) {
                continue;
            }
            for (String in : n.inputs().values()) {
                if (out.add(in)) {
                    todo.push(in);
                }
            }
        }
        return out;
    }

    /** Disconnects a node's input port. */
    public void disconnect(String to, String port) {
        Node target = node(to);
        if (target == null || !target.inputs().containsKey(port)) {
            return;
        }
        edit(() -> {
            JsonTree.Node n = raw(to);
            JsonTree.Node in = n.get(IN);
            if (in.type == JsonTree.Type.OBJECT) {
                in.fields.remove(port);
                if (in.fields.isEmpty()) {
                    n.put(IN, null);
                }
            } else {
                n.put(IN, null);
            }
        });
    }

    /** Bypasses a node (its first input passes through) or turns it back on. */
    public void setEnabled(String id, boolean enabled) {
        JsonTree.Node n0 = raw(id);
        if (n0 == null) {
            return;
        }
        edit(() -> {
            JsonTree.Node n = raw(id);
            if (enabled) {
                n.put("enabled", null);
            } else if (n.get("enabled") != null) {
                n.fields.put("enabled", JsonTree.Node.bool(false));
            } else {
                putAfter(n, "enabled", JsonTree.Node.bool(false), IN, "type");
            }
        });
    }

    /** Sets a node's label (blank: none, the ID is shown). */
    public void setLabel(String id, String label) {
        if (raw(id) == null) {
            return;
        }
        edit(() -> {
            JsonTree.Node n = raw(id);
            if (label == null || label.isBlank()) {
                n.put("label", null);
            } else if (n.get("label") != null) {
                n.fields.put("label", JsonTree.Node.string(label.trim()));
            } else {
                putAfter(n, "label", JsonTree.Node.string(label.trim()), "enabled", IN, "type");
            }
        });
    }

    /**
     * Renames a node; inputs that read it follow.
     *
     * @throws IllegalArgumentException for an ID that is taken or not letters, digits, {@code _ - . :}
     */
    public void renameNode(String id, String newId) {
        if (raw(id) == null || id.equals(newId)) {
            return;
        }
        if (newId == null || !ID.matcher(newId).matches()) {
            throw new IllegalArgumentException("An ID is letters, digits, _, -, . or : only");
        }
        if (raw(newId) != null) {
            throw new IllegalArgumentException("There is already a node " + newId);
        }
        edit(() -> {
            raw(id).fields.put("id", JsonTree.Node.string(newId));
            for (JsonTree.Node n : nodeList().items) {
                if (n.type != JsonTree.Type.OBJECT) {
                    continue;
                }
                JsonTree.Node in = n.get(IN);
                if (in != null && in.type == JsonTree.Type.STRING && in.text.equals(id)) {
                    n.fields.put(IN, JsonTree.Node.string(newId));
                } else if (in != null && in.type == JsonTree.Type.OBJECT) {
                    for (Map.Entry<String, JsonTree.Node> e : in.fields.entrySet()) {
                        if (e.getValue().type == JsonTree.Type.STRING && e.getValue().text.equals(id)) {
                            e.setValue(JsonTree.Node.string(newId));
                        }
                    }
                }
            }
        });
    }

    /**
     * Sets a node's parameter, or removes it (value null). A changed field keeps its place; a new one goes before
     * {@code editor}.
     *
     * @throws IllegalArgumentException for a reserved field
     */
    public void setParam(String id, String field, JsonTree.Node value) {
        if (reserved(field) || "step".equals(field)) {
            throw new IllegalArgumentException(field + " is not a parameter");
        }
        JsonTree.Node n0 = raw(id);
        if (n0 == null) {
            return;
        }
        JsonTree.Node old = n0.get(field);
        if (old == null && value == null || old != null && value != null && old.sameAs(value)) {
            return;
        }
        edit(() -> {
            JsonTree.Node n = raw(id);
            if (value == null) {
                n.put(field, null);
            } else if (n.get(field) != null) {
                n.fields.put(field, value);
            } else {
                putAtEndBefore(n, field, value, "editor");
            }
        });
    }

    // ------------------------------------------------------------------ copy, paste, duplicate

    /** The nodes as JSON text (an array) for the clipboard. */
    public String copy(Collection<String> ids) {
        JsonTree.Node arr = JsonTree.Node.array();
        for (String id : ids) {
            JsonTree.Node n = raw(id);
            if (n != null) {
                arr.items.add(n.copy());
            }
        }
        return JsonLayout.DEFAULT.write(arr);
    }

    /**
     * Pastes nodes copied by {@link #copy}, moved by (dx, dy), with new IDs where taken; links among the pasted nodes
     * follow their new IDs, links to nodes that are not in the graph are dropped. Returns the new IDs (empty when the
     * text holds no nodes).
     */
    public List<String> paste(String text, float dx, float dy) {
        JsonTree.Node arr;
        try {
            arr = JsonTree.parse(text, "clipboard");
        } catch (IOException e) {
            return List.of();
        }
        List<JsonTree.Node> items = new ArrayList<>();
        if (arr.type == JsonTree.Type.ARRAY) {
            for (JsonTree.Node n : arr.items) {
                if (n.type == JsonTree.Type.OBJECT && n.string("type", null) != null) {
                    items.add(n);
                }
            }
        }
        if (items.isEmpty()) {
            return List.of();
        }
        Set<String> taken = new HashSet<>();
        for (Node n : nodes()) {
            taken.add(n.id());
        }
        Map<String, String> renamed = new LinkedHashMap<>();
        for (JsonTree.Node n : items) {
            String old = n.string("id", n.string("type", "node"));
            String id = old;
            for (int i = 2; taken.contains(id) || renamed.containsValue(id); i++) {
                id = old.replaceAll("\\d+$", "") + i;
            }
            renamed.put(old, id);
            taken.add(id);
        }
        List<String> out = new ArrayList<>(renamed.values());
        edit(() -> {
            Set<String> existing = new HashSet<>();
            for (Node n : nodes()) {
                existing.add(n.id());
            }
            for (JsonTree.Node n : items) {
                JsonTree.Node c = n.copy();
                String old = c.string("id", c.string("type", "node"));
                c.fields.put("id", JsonTree.Node.string(renamed.get(old)));
                JsonTree.Node in = c.get(IN);
                if (in != null && in.type == JsonTree.Type.STRING) {
                    String to = renamed.getOrDefault(in.text, existing.contains(in.text) ? in.text : null);
                    if (to == null) {
                        c.put(IN, null);
                    } else {
                        c.fields.put(IN, JsonTree.Node.string(to));
                    }
                } else if (in != null && in.type == JsonTree.Type.OBJECT) {
                    for (String port : new ArrayList<>(in.fields.keySet())) {
                        JsonTree.Node v = in.fields.get(port);
                        String to = v.type != JsonTree.Type.STRING ? null
                                : renamed.getOrDefault(v.text, existing.contains(v.text) ? v.text : null);
                        if (to == null) {
                            in.fields.remove(port);
                        } else {
                            in.fields.put(port, JsonTree.Node.string(to));
                        }
                    }
                    if (in.fields.isEmpty()) {
                        c.put(IN, null);
                    }
                }
                JsonTree.Node editor = c.get("editor");
                float x = editor == null || editor.type != JsonTree.Type.OBJECT ? 0f : (float) editor.number("x", 0);
                float y = editor == null || editor.type != JsonTree.Type.OBJECT ? 0f : (float) editor.number("y", 0);
                if (editor != null && editor.type == JsonTree.Type.OBJECT) {
                    editor.fields.put("x", JsonTree.Node.number(Math.round(x + dx)));
                    editor.fields.put("y", JsonTree.Node.number(Math.round(y + dy)));
                } else {
                    c.put("editor", position(x + dx, y + dy));
                }
                nodeList().items.add(c);
            }
        });
        return out;
    }

    /** Duplicates nodes 40 units down and right; returns the new IDs. */
    public List<String> duplicate(Collection<String> ids) {
        return paste(copy(ids), 40f, 40f);
    }

    // ------------------------------------------------------------------ header edits

    public void setSize(int w, int h) {
        edit(() -> {
            JsonTree.Node s = JsonTree.Node.array();
            s.items.add(JsonTree.Node.number(w));
            s.items.add(JsonTree.Node.number(h));
            JsonTree.Node old = root.get("size");
            if (old != null) {
                s.inline = old.inline;
                root.fields.put("size", s);
            } else {
                putBefore(root, "size", s, "tileSize", "kinds", "tiles", "attempts", "params", "nodes");
            }
        });
    }

    public void setTileSize(int size) {
        setHeaderNumber("tileSize", Integer.toString(size), "kinds", "tiles", "attempts", "params", "nodes");
    }

    public void setAttempts(int attempts) {
        setHeaderNumber("attempts", Integer.toString(attempts), "params", "nodes");
    }

    private void setHeaderNumber(String key, String literal, String... before) {
        JsonTree.Node old = root.get(key);
        if (old != null && literal.equals(old.text)) {
            return;
        }
        edit(() -> {
            if (root.get(key) != null) {
                root.fields.put(key, JsonTree.Node.number(literal));
            } else {
                putBefore(root, key, JsonTree.Node.number(literal), before);
            }
        });
    }

    /** Sets the tile source map's asset ID, or removes it (null or blank). */
    public void setTiles(String mapId) {
        String v = mapId == null || mapId.isBlank() ? null : mapId.trim();
        if (java.util.Objects.equals(v, tiles())) {
            return;
        }
        edit(() -> {
            if (v == null) {
                root.put("tiles", null);
            } else if (root.get("tiles") != null) {
                root.fields.put("tiles", JsonTree.Node.string(v));
            } else {
                putBefore(root, "tiles", JsonTree.Node.string(v), "attempts", "params", "nodes");
            }
        });
    }

    /** Replaces the kinds (the first is id 0). */
    public void setKinds(List<String> kinds) {
        if (kinds.equals(kinds())) {
            return;
        }
        edit(() -> {
            JsonTree.Node k = JsonTree.Node.array();
            for (String s : kinds) {
                k.items.add(JsonTree.Node.string(s));
            }
            JsonTree.Node old = root.get("kinds");
            if (old != null) {
                k.inline = old.inline;
                root.fields.put("kinds", k);
            } else {
                putBefore(root, "kinds", k, "tiles", "attempts", "params", "nodes");
            }
        });
    }

    /** Declares a parameter (type int, default 0); returns its index. */
    public int addParam(String name) {
        String n = name == null || name.isBlank() ? "param" : name.trim();
        Set<String> taken = new HashSet<>();
        for (Param p : params()) {
            taken.add(p.name());
        }
        String free = n;
        for (int i = 2; taken.contains(free); i++) {
            free = n + i;
        }
        String chosen = free;
        edit(() -> {
            JsonTree.Node list = root.get("params");
            if (list == null || list.type != JsonTree.Type.ARRAY) {
                list = JsonTree.Node.array();
                putBefore(root, "params", list, "nodes");
            }
            JsonTree.Node p = JsonTree.Node.object();
            p.put("name", JsonTree.Node.string(chosen));
            p.put("type", JsonTree.Node.string("int"));
            p.put("default", JsonTree.Node.number(0));
            list.items.add(p);
        });
        return params().size() - 1;
    }

    public void removeParam(int index) {
        JsonTree.Node list = root.get("params");
        if (list == null || list.items == null || index < 0 || index >= list.items.size()) {
            return;
        }
        edit(() -> {
            JsonTree.Node l = root.get("params");
            l.items.remove(index);
            if (l.items.isEmpty()) {
                root.put("params", null);
            }
        });
    }

    /**
     * Sets a declared parameter's field ({@code name}, {@code type}, {@code default}, {@code min}, {@code max}) from
     * text; blank removes {@code min} and {@code max}. Numbers and booleans are written as JSON values when the text
     * is one.
     */
    public void setParamField(int index, String key, String value) {
        JsonTree.Node list = root.get("params");
        if (list == null || list.items == null || index < 0 || index >= list.items.size()
                || !List.of("name", "type", "default", "min", "max").contains(key)) {
            throw new IllegalArgumentException("No parameter field " + key);
        }
        JsonTree.Node v = value == null || value.isBlank() ? null
                : key.equals("name") || key.equals("type") ? JsonTree.Node.string(value.trim()) : literal(value);
        if (v == null && (key.equals("name") || key.equals("type") || key.equals("default"))) {
            throw new IllegalArgumentException(key + " is required");
        }
        JsonTree.Node old = list.items.get(index).get(key);
        if (old == null && v == null || old != null && v != null && old.sameAs(v)) {
            return;
        }
        edit(() -> {
            JsonTree.Node p = root.get("params").items.get(index);
            if (v == null) {
                p.put(key, null);
            } else {
                p.put(key, v);
            }
        });
    }

    /** A number, true/false or else a string value from text. */
    static JsonTree.Node literal(String text) {
        String t = text.trim();
        if (t.equals("true") || t.equals("false")) {
            return JsonTree.Node.bool(Boolean.parseBoolean(t));
        }
        try {
            double d = Double.parseDouble(t);
            if (!Double.isNaN(d) && !Double.isInfinite(d) && t.matches("-?\\d+(\\.\\d+)?([eE][-+]?\\d+)?")) {
                return JsonTree.Node.number(t);
            }
        } catch (NumberFormatException ignored) {
            // a string
        }
        return JsonTree.Node.string(text);
    }

    // ------------------------------------------------------------------ helpers

    private JsonTree.Node nodeList() {
        JsonTree.Node list = root.get("nodes");
        if (list == null || list.type != JsonTree.Type.ARRAY) {
            list = JsonTree.Node.array();
            root.put("nodes", list);
        }
        return list;
    }

    private JsonTree.Node raw(String id) {
        JsonTree.Node list = root.get("nodes");
        if (list == null || list.items == null || id == null) {
            return null;
        }
        for (JsonTree.Node n : list.items) {
            if (n.type == JsonTree.Type.OBJECT && id.equals(n.string("id", null))) {
                return n;
            }
        }
        return null;
    }

    private static JsonTree.Node position(float x, float y) {
        JsonTree.Node e = JsonTree.Node.object();
        e.put("x", JsonTree.Node.number(Math.round(x)));
        e.put("y", JsonTree.Node.number(Math.round(y)));
        return e;
    }

    /** Puts a new key right after the first of {@code after} the object has, else first. */
    private static void putAfter(JsonTree.Node obj, String key, JsonTree.Node value, String... after) {
        String anchor = null;
        for (String a : after) {
            if (obj.fields.containsKey(a)) {
                anchor = a;
                break;
            }
        }
        LinkedHashMap<String, JsonTree.Node> copy = new LinkedHashMap<>(obj.fields);
        obj.fields.clear();
        if (anchor == null) {
            obj.fields.put(key, value);
        }
        for (Map.Entry<String, JsonTree.Node> e : copy.entrySet()) {
            obj.fields.put(e.getKey(), e.getValue());
            if (e.getKey().equals(anchor)) {
                obj.fields.put(key, value);
            }
        }
    }

    /** Puts a new key right before the first key of {@code before} the object has, else last. */
    private static void putBefore(JsonTree.Node obj, String key, JsonTree.Node value, String... before) {
        for (String b : before) {
            if (obj.fields.containsKey(b)) {
                putAtEndBefore(obj, key, value, b);
                return;
            }
        }
        obj.fields.put(key, value);
    }

    /** Puts a new key last, but before {@code before} when the object has it. */
    private static void putAtEndBefore(JsonTree.Node obj, String key, JsonTree.Node value, String before) {
        if (!obj.fields.containsKey(before)) {
            obj.fields.put(key, value);
            return;
        }
        LinkedHashMap<String, JsonTree.Node> copy = new LinkedHashMap<>(obj.fields);
        obj.fields.clear();
        for (Map.Entry<String, JsonTree.Node> e : copy.entrySet()) {
            if (e.getKey().equals(before)) {
                obj.fields.put(key, value);
            }
            obj.fields.put(e.getKey(), e.getValue());
        }
    }

    private void edit(Runnable change) {
        JsonTree.Node before = root.copy();
        change.run();
        undo.push(before);
        while (undo.size() > HISTORY) {
            undo.removeLast();
        }
        redo.clear();
        version++;
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public boolean undo() {
        if (undo.isEmpty()) {
            return false;
        }
        redo.push(root);
        root = undo.pop();
        version++;
        return true;
    }

    public boolean redo() {
        if (redo.isEmpty()) {
            return false;
        }
        undo.push(root);
        root = redo.pop();
        version++;
        return true;
    }

    /**
     * Writes the file (a temporary file first, then replaced) with the canvas view under the graph's {@code editor}
     * (zoom and scroll; null leaves it as it is). The view is not an undo step and does not make the graph dirty.
     */
    public void save(float[] view) throws IOException {
        if (view != null) {
            float[] old = view();
            if (old == null || old[0] != view[0] || old[1] != view[1] || old[2] != view[2]) {
                JsonTree.Node e = root.get("editor");
                if (e == null || e.type != JsonTree.Type.OBJECT) {
                    e = JsonTree.Node.object();
                    putBefore(root, "editor", e, "nodes");
                }
                e.put("zoom", JsonTree.Node.number(RoomSetDocument.format(view[0])));
                JsonTree.Node scroll = JsonTree.Node.array();
                scroll.items.add(JsonTree.Node.number(Math.round(view[1])));
                scroll.items.add(JsonTree.Node.number(Math.round(view[2])));
                e.put("scroll", scroll);
            }
        }
        String text = text();
        MapFiles.writeAll(Map.of(file, text.getBytes(StandardCharsets.UTF_8)));
        savedText = text;
    }
}
