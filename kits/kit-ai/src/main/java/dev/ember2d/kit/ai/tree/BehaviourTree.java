package dev.ember2d.kit.ai.tree;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.ai.AiDataException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A behaviour tree definition (F-038), parsed from JSON and shared by every agent that runs it; per-agent state lives
 * in the agent's {@link Behaviour}.
 *
 * <pre>
 * {"version": 1, "root": {"sequence": [
 *    {"action": "move_to", "target": "cover_point"},
 *    {"repeat": "forever", "child": {"selector": [
 *       {"guard": "check", "slot": "under_fire", "above": 0.5, "child": {"action": "wait", "seconds": 1.5}},
 *       {"action": "emit", "name": "shoot"}]}}]}}
 * </pre>
 *
 * <ul>
 *   <li>{@code sequence}: children in order until one fails; {@code selector}: until one succeeds;
 *       {@code random}: a selector in a shuffled order (seeded per agent);</li>
 *   <li>{@code parallel} with {@code "policy": "one"} (succeeds when one child succeeds) or {@code "all"} (the default:
 *       succeeds when all do, fails when one fails); the children still running are aborted when it ends;</li>
 *   <li>{@code invert}: success and failure swapped; {@code succeed}: always succeeds once the child ends;</li>
 *   <li>{@code repeat} n times or {@code "forever"} while the child succeeds; {@code retry} up to n times while it
 *       fails (at most one finished run of the child per tick);</li>
 *   <li>{@code cooldown} seconds: fails without running the child until that long after the child last ended;</li>
 *   <li>{@code timeout} seconds: aborts the child and fails when it runs longer;</li>
 *   <li>{@code guard}: a condition (by name, with the node's other fields as its parameters) checked every tick; when
 *       false the child is aborted and the guard fails;</li>
 *   <li>{@code action} and {@code condition}: leaves by name, the node's other fields are their parameters.</li>
 * </ul>
 */
@PublicApi
public final class BehaviourTree {

    static final int SEQUENCE = 0;
    static final int SELECTOR = 1;
    static final int PARALLEL_ALL = 2;
    static final int PARALLEL_ONE = 3;
    static final int RANDOM = 4;
    static final int INVERT = 5;
    static final int REPEAT = 6;
    static final int RETRY = 7;
    static final int COOLDOWN = 8;
    static final int TIMEOUT = 9;
    static final int GUARD = 10;
    static final int SUCCEED = 11;
    static final int ACTION = 12;
    static final int CONDITION = 13;
    private static final String[] KINDS = {"sequence", "selector", "parallel", "parallel", "random", "invert", "repeat",
        "retry", "cooldown", "timeout", "guard", "succeed", "action", "condition"};
    private static final Set<String> KIND_KEYS = Set.of("sequence", "selector", "parallel", "random", "invert",
            "repeat", "retry", "cooldown", "timeout", "guard", "succeed", "action", "condition");

    private final String id;
    final int[] type;
    final int[][] children;
    final Action[] actions;
    final Condition[] conditions;
    final Params[] params;
    final float[] amount;       // repeat/retry count (-1 forever), cooldown/timeout seconds
    final String[] names;       // leaf or guard condition names, for the debugger
    final int[] runSlot;        // per node: its "running" int
    final int[] intBase;        // per node: its own ints (after the running flag)
    final int[] floatBase;
    final int intCount;
    final int floatCount;

    private BehaviourTree(String id, List<Node> nodes) {
        this.id = id;
        int n = nodes.size();
        type = new int[n];
        children = new int[n][];
        actions = new Action[n];
        conditions = new Condition[n];
        params = new Params[n];
        amount = new float[n];
        names = new String[n];
        runSlot = new int[n];
        intBase = new int[n];
        floatBase = new int[n];
        int ints = 0;
        int floats = 0;
        for (int i = 0; i < n; i++) {
            Node node = nodes.get(i);
            type[i] = node.type;
            children[i] = node.children.stream().mapToInt(Integer::intValue).toArray();
            actions[i] = node.action;
            conditions[i] = node.condition;
            params[i] = node.params;
            amount[i] = node.amount;
            names[i] = node.name;
            runSlot[i] = ints++;
            intBase[i] = ints;
            floatBase[i] = floats;
            int c = children[i].length;
            switch (node.type) {
                case SEQUENCE, SELECTOR, REPEAT, RETRY -> ints += 1;
                case RANDOM -> ints += 1 + c;
                case PARALLEL_ALL, PARALLEL_ONE -> ints += c;
                case COOLDOWN, TIMEOUT -> floats += 1;
                case ACTION -> {
                    ints += node.action.intSlots();
                    floats += node.action.floatSlots();
                }
                default -> {
                }
            }
        }
        intCount = ints;
        floatCount = floats;
    }

    public String id() {
        return id;
    }

    /** Number of nodes. */
    public int size() {
        return type.length;
    }

    /** A node's kind as written in JSON, with the leaf name ("sequence", "action move_to"). */
    public String describe(int node) {
        return names[node] == null ? KINDS[type[node]] : KINDS[type[node]] + " " + names[node];
    }

    // ---- running -------------------------------------------------------------------------------

    /** Ticks node {@code n} for the agent in {@code c} (state arrays already set). */
    Status tick(int n, AiContext c, float delta) {
        int[] ints = c.ints;
        boolean entering = ints[runSlot[n]] == 0;
        if (entering) {
            ints[runSlot[n]] = 1;
            enter(n, c);
        }
        Status s = run(n, c, delta);
        if (s != Status.RUNNING) {
            ints[runSlot[n]] = 0;
        }
        return s;
    }

    private void enter(int n, AiContext c) {
        int[] ints = c.ints;
        int base = intBase[n];
        int[] kids = children[n];
        switch (type[n]) {
            case SEQUENCE, SELECTOR, REPEAT, RETRY -> ints[base] = 0;
            case RANDOM -> {
                ints[base] = 0;
                for (int i = 0; i < kids.length; i++) {
                    ints[base + 1 + i] = i;
                }
                for (int i = kids.length - 1; i > 0; i--) {   // Fisher-Yates with the agent's random
                    int j = c.random.nextInt(i + 1);
                    int t = ints[base + 1 + i];
                    ints[base + 1 + i] = ints[base + 1 + j];
                    ints[base + 1 + j] = t;
                }
            }
            case PARALLEL_ALL, PARALLEL_ONE -> {
                for (int i = 0; i < kids.length; i++) {
                    ints[base + i] = 0;
                }
            }
            case TIMEOUT -> c.floats[floatBase[n]] = 0f;
            case ACTION -> {
                leaf(n, c);
                actions[n].start(c);
            }
            default -> {
            }
        }
    }

    private Status run(int n, AiContext c, float delta) {
        int[] ints = c.ints;
        int base = intBase[n];
        int[] kids = children[n];
        switch (type[n]) {
            case SEQUENCE, SELECTOR -> {
                Status stop = type[n] == SEQUENCE ? Status.FAILURE : Status.SUCCESS;
                while (ints[base] < kids.length) {
                    Status s = tick(kids[ints[base]], c, delta);
                    if (s == Status.RUNNING) {
                        return Status.RUNNING;
                    }
                    if (s == stop) {
                        return stop;
                    }
                    ints[base]++;
                }
                return type[n] == SEQUENCE ? Status.SUCCESS : Status.FAILURE;
            }
            case RANDOM -> {
                while (ints[base] < kids.length) {
                    Status s = tick(kids[ints[base + 1 + ints[base]]], c, delta);
                    if (s != Status.FAILURE) {
                        return s;
                    }
                    ints[base]++;
                }
                return Status.FAILURE;
            }
            case PARALLEL_ALL, PARALLEL_ONE -> {
                boolean one = type[n] == PARALLEL_ONE;
                int succeeded = 0;
                int failed = 0;
                for (int i = 0; i < kids.length; i++) {
                    if (ints[base + i] == 0) {
                        Status s = tick(kids[i], c, delta);
                        ints[base + i] = s == Status.RUNNING ? 0 : s == Status.SUCCESS ? 1 : 2;
                    }
                    succeeded += ints[base + i] == 1 ? 1 : 0;
                    failed += ints[base + i] == 2 ? 1 : 0;
                }
                Status result = Status.RUNNING;
                if (one) {
                    result = succeeded > 0 ? Status.SUCCESS : failed == kids.length ? Status.FAILURE : Status.RUNNING;
                } else {
                    result = failed > 0 ? Status.FAILURE : succeeded == kids.length ? Status.SUCCESS : Status.RUNNING;
                }
                if (result != Status.RUNNING) {
                    for (int i = 0; i < kids.length; i++) {
                        abort(kids[i], c);
                    }
                }
                return result;
            }
            case INVERT -> {
                Status s = tick(kids[0], c, delta);
                return s == Status.SUCCESS ? Status.FAILURE : s == Status.FAILURE ? Status.SUCCESS : s;
            }
            case SUCCEED -> {
                Status s = tick(kids[0], c, delta);
                return s == Status.RUNNING ? s : Status.SUCCESS;
            }
            case REPEAT, RETRY -> {
                Status s = tick(kids[0], c, delta);
                if (s == Status.RUNNING) {
                    return s;
                }
                Status goOn = type[n] == REPEAT ? Status.SUCCESS : Status.FAILURE;
                if (s != goOn) {
                    return s;
                }
                ints[base]++;
                if (amount[n] >= 0f && ints[base] >= amount[n]) {
                    return s;
                }
                return Status.RUNNING;   // the next run of the child starts on the next tick
            }
            case COOLDOWN -> {
                int f = floatBase[n];
                if (ints[runSlot[kids[0]]] == 0 && c.clock < c.floats[f]) {
                    return Status.FAILURE;
                }
                Status s = tick(kids[0], c, delta);
                if (s != Status.RUNNING) {
                    c.floats[f] = c.clock + amount[n];
                }
                return s;
            }
            case TIMEOUT -> {
                int f = floatBase[n];
                c.floats[f] += delta;
                if (c.floats[f] > amount[n]) {
                    abort(kids[0], c);
                    return Status.FAILURE;
                }
                return tick(kids[0], c, delta);
            }
            case GUARD -> {
                leaf(n, c);
                if (!conditions[n].test(c)) {
                    abort(kids[0], c);
                    return Status.FAILURE;
                }
                return tick(kids[0], c, delta);
            }
            case ACTION -> {
                leaf(n, c);
                return actions[n].update(c, delta);
            }
            case CONDITION -> {
                leaf(n, c);
                return conditions[n].test(c) ? Status.SUCCESS : Status.FAILURE;
            }
            default -> throw new IllegalStateException("node type " + type[n]);
        }
    }

    /** Stops node {@code n} and everything running below it, calling running actions' {@code abort}. */
    void abort(int n, AiContext c) {
        if (c.ints[runSlot[n]] == 0) {
            return;
        }
        for (int child : children[n]) {
            abort(child, c);
        }
        if (type[n] == ACTION) {
            leaf(n, c);
            actions[n].abort(c);
        }
        c.ints[runSlot[n]] = 0;
    }

    /** Whether node {@code n} is running for the agent in {@code c}. */
    boolean running(int n, AiContext c) {
        return c.ints[runSlot[n]] != 0;
    }

    private void leaf(int n, AiContext c) {
        c.params = params[n];
        c.intBase = intBase[n];
        c.floatBase = floatBase[n];
    }

    // ---- parsing -------------------------------------------------------------------------------

    private static final class Node {
        int type;
        final List<Integer> children = new ArrayList<>();
        Action action;
        Condition condition;
        Params params = new Params();
        float amount;
        String name;
    }

    /**
     * Parses and validates a tree; leaves are made from the registry.
     *
     * @throws AiDataException listing every problem with its JSON path
     */
    public static BehaviourTree parse(JsonValue json, String id, String file, ActionRegistry registry) {
        if (json == null || !json.isObject()) {
            throw new AiDataException(file, List.of("the file must hold a JSON object"));
        }
        List<String> problems = new ArrayList<>();
        if (json.getInt("version", 0) != 1) {
            problems.add("version: must be 1");
        }
        List<Node> nodes = new ArrayList<>();
        JsonValue root = json.get("root");
        if (root == null) {
            problems.add("root: is missing");
        } else {
            node(root, "root", nodes, registry, problems);
        }
        if (!problems.isEmpty()) {
            throw new AiDataException(file, problems);
        }
        return new BehaviourTree(id, nodes);
    }

    private static int node(JsonValue v, String path, List<Node> nodes, ActionRegistry registry, List<String> problems) {
        Node node = new Node();
        int index = nodes.size();
        nodes.add(node);
        if (!v.isObject()) {
            problems.add(path + ": must be an object such as {\"sequence\": [...]} or {\"action\": \"wait\"}");
            node.type = SUCCEED;
            return index;
        }
        String kind = null;
        for (JsonValue f = v.child; f != null; f = f.next) {
            if (KIND_KEYS.contains(f.name)) {
                if (kind != null) {
                    problems.add(path + ": has both \"" + kind + "\" and \"" + f.name + "\"; one kind per node");
                }
                kind = kind == null ? f.name : kind;
            }
        }
        if (kind == null) {
            problems.add(path + ": names no kind (sequence, selector, parallel, random, invert, succeed, repeat, retry, "
                    + "cooldown, timeout, guard, action or condition)");
            node.type = SUCCEED;
            return index;
        }
        JsonValue value = v.get(kind);
        String here = path + "." + kind;
        switch (kind) {
            case "sequence", "selector", "parallel", "random" -> {
                node.type = switch (kind) {
                    case "sequence" -> SEQUENCE;
                    case "selector" -> SELECTOR;
                    case "random" -> RANDOM;
                    default -> "one".equals(v.getString("policy", "all")) ? PARALLEL_ONE : PARALLEL_ALL;
                };
                if (kind.equals("parallel") && !List.of("one", "all").contains(v.getString("policy", "all"))) {
                    problems.add(path + ".policy: must be \"one\" or \"all\"");
                }
                if (!value.isArray() || value.size == 0) {
                    problems.add(here + ": must be a non-empty array of nodes");
                } else {
                    int i = 0;
                    for (JsonValue c = value.child; c != null; c = c.next, i++) {
                        node.children.add(node(c, here + "[" + i + "]", nodes, registry, problems));
                    }
                }
            }
            case "invert", "succeed" -> {
                node.type = kind.equals("invert") ? INVERT : SUCCEED;
                node.children.add(node(value, here, nodes, registry, problems));
            }
            case "repeat", "retry", "cooldown", "timeout" -> {
                node.type = switch (kind) {
                    case "repeat" -> REPEAT;
                    case "retry" -> RETRY;
                    case "cooldown" -> COOLDOWN;
                    default -> TIMEOUT;
                };
                if (kind.equals("repeat") && value.isString() && value.asString().equals("forever")) {
                    node.amount = -1f;
                } else if (value.isNumber() && value.asFloat() > 0f) {
                    node.amount = value.asFloat();
                } else {
                    problems.add(here + ": must be a number > 0" + (kind.equals("repeat") ? " or \"forever\"" : "")
                            + (kind.startsWith("re") ? " (times)" : " (seconds)"));
                }
                child(v, path, node, nodes, registry, problems);
            }
            case "guard" -> {
                node.type = GUARD;
                node.name = value.isString() ? value.asString() : null;
                node.condition = node.name == null ? null : registry.newCondition(node.name);
                if (node.condition == null) {
                    problems.add(here + ": unknown condition " + (node.name == null ? "(not a name)"
                            : "\"" + node.name + "\"") + "; conditions: " + registry.conditionNames());
                }
                readParams(v, node, Set.of("guard", "child"), path, problems);
                if (node.condition != null) {
                    validate(node, path, problems);
                }
                child(v, path, node, nodes, registry, problems);
            }
            case "action", "condition" -> {
                boolean action = kind.equals("action");
                node.type = action ? ACTION : CONDITION;
                node.name = value.isString() ? value.asString() : null;
                if (action) {
                    node.action = node.name == null ? null : registry.newAction(node.name);
                } else {
                    node.condition = node.name == null ? null : registry.newCondition(node.name);
                }
                if (node.action == null && node.condition == null) {
                    problems.add(here + ": unknown " + kind + " " + (node.name == null ? "(not a name)"
                            : "\"" + node.name + "\"") + "; " + kind + "s: "
                            + (action ? registry.actionNames() : registry.conditionNames()));
                    node.type = SUCCEED;   // keep the arrays consistent while collecting problems
                    node.action = null;
                    node.condition = null;
                    return index;
                }
                readParams(v, node, Set.of(kind), path, problems);
                validate(node, path, problems);
            }
            default -> throw new IllegalStateException(kind);
        }
        if (node.type == SUCCEED && node.children.isEmpty()) {
            node.children.add(index);   // never ticked: parse failed and an exception follows
        }
        return index;
    }

    private static void child(JsonValue v, String path, Node node, List<Node> nodes, ActionRegistry registry,
            List<String> problems) {
        JsonValue child = v.get("child");
        if (child == null) {
            problems.add(path + ".child: is missing");
            return;
        }
        node.children.add(node(child, path + ".child", nodes, registry, problems));
    }

    private static void readParams(JsonValue v, Node node, Set<String> skip, String path, List<String> problems) {
        for (JsonValue f = v.child; f != null; f = f.next) {
            if (skip.contains(f.name)) {
                continue;
            }
            if (f.isNumber()) {
                node.params.putNumber(f.name, f.asFloat());
            } else if (f.isBoolean()) {
                node.params.putNumber(f.name, f.asBoolean() ? 1f : 0f);
            } else if (f.isString()) {
                node.params.putString(f.name, f.asString());
            } else {
                problems.add(path + "." + f.name + ": parameters must be numbers, booleans or strings");
            }
        }
    }

    private static void validate(Node node, String path, List<String> problems) {
        List<String> found = new ArrayList<>();
        if (node.action != null) {
            node.action.validate(node.params, found);
        } else if (node.condition != null) {
            node.condition.validate(node.params, found);
        }
        for (String p : found) {
            problems.add(path + ": " + p);
        }
    }
}
