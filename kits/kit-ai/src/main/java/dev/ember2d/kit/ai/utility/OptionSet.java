package dev.ember2d.kit.ai.utility;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.ai.AiDataException;
import dev.ember2d.kit.ai.BlackboardLayout;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import dev.ember2d.kit.ai.tree.Condition;
import dev.ember2d.kit.ai.tree.Params;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A kind of agent's options (F-038), from JSON:
 *
 * <pre>
 * {"version": 1, "board": "ai/soldier.board", "commitment": 0.1, "minSwitchSeconds": 0.75, "random": 0.05,
 *  "options": {
 *    "take_cover": {"tree": "ai/take_cover", "weight": 1.0,
 *                   "considerations": [{"input": "under_fire", "range": [0, 1], "curve": "linear"},
 *                                      {"input": "health", "range": [0, 1], "curve": {"points": [[0, 1], [1, 0.4]]}}]},
 *    "grenade":    {"tree": "ai/throw", "token": "grenade", "cooldown": 6, "urgent": false,
 *                   "when": {"condition": "check", "slot": "grenades", "above": 0},
 *                   "considerations": [{"input": "threat_distance", "range": [4, 10], "curve": "bell"}]}}}
 * </pre>
 *
 * <ul>
 *   <li>Score = weight x the product of the considerations, compensated for their number so options with more
 *       factors are not punished; the running option gets {@code commitment} on top; the switch waits
 *       {@code minSwitchSeconds} unless the running option's tree ended or an urgent option wins.</li>
 *   <li>A consideration reads its {@code input} (a registered {@link Input}, else the blackboard slot of that name),
 *       maps {@code range} onto 0..1 and applies its {@link Curve}.</li>
 *   <li>{@code cooldown}: seconds the option scores 0 after it ends; {@code when}: a condition (with parameters) that
 *       must hold; {@code token}: needs the token from the {@link TokenGate}; {@code urgent}: checked every fixed step
 *       and preempts at once.</li>
 *   <li>{@code random} (0..1): picks at random, weighted by score, among options within that share of the best.</li>
 * </ul>
 */
@PublicApi
public final class OptionSet {

    final String id;
    final float commitment;
    final float minSwitchSeconds;
    final float random;
    final String[] names;
    final String[] trees;
    final float[] weights;
    final float[] cooldowns;
    final boolean[] urgent;
    final String[] tokens;
    final Condition[] when;
    final Params[] whenParams;
    final String[][] inputs;
    final float[][] mins;
    final float[][] maxes;
    final Curve[][] curves;
    final boolean hasUrgent;

    private OptionSet(String id, float commitment, float minSwitchSeconds, float random, List<Option> options) {
        this.id = id;
        this.commitment = commitment;
        this.minSwitchSeconds = minSwitchSeconds;
        this.random = random;
        int n = options.size();
        names = new String[n];
        trees = new String[n];
        weights = new float[n];
        cooldowns = new float[n];
        urgent = new boolean[n];
        tokens = new String[n];
        when = new Condition[n];
        whenParams = new Params[n];
        inputs = new String[n][];
        mins = new float[n][];
        maxes = new float[n][];
        curves = new Curve[n][];
        boolean any = false;
        for (int i = 0; i < n; i++) {
            Option o = options.get(i);
            names[i] = o.name;
            trees[i] = o.tree;
            weights[i] = o.weight;
            cooldowns[i] = o.cooldown;
            urgent[i] = o.urgent;
            any |= o.urgent;
            tokens[i] = o.token;
            when[i] = o.when;
            whenParams[i] = o.whenParams;
            int c = o.inputs.size();
            inputs[i] = o.inputs.toArray(new String[0]);
            mins[i] = new float[c];
            maxes[i] = new float[c];
            curves[i] = o.curves.toArray(new Curve[0]);
            for (int k = 0; k < c; k++) {
                mins[i][k] = o.ranges.get(k)[0];
                maxes[i][k] = o.ranges.get(k)[1];
            }
        }
        hasUrgent = any;
    }

    public String id() {
        return id;
    }

    public int size() {
        return names.length;
    }

    public String name(int option) {
        return names[option];
    }

    public String tree(int option) {
        return trees[option];
    }

    private static final class Option {
        String name;
        String tree;
        float weight = 1f;
        float cooldown;
        boolean urgent;
        String token;
        Condition when;
        Params whenParams = Params.NONE;
        final List<String> inputs = new ArrayList<>();
        final List<float[]> ranges = new ArrayList<>();
        final List<Curve> curves = new ArrayList<>();
    }

    /**
     * Parses and validates an option set.
     *
     * @param layout   the blackboard layout to check slot inputs against, or null
     * @param inputs   the names of registered custom inputs
     * @throws AiDataException listing every problem with its JSON path
     */
    public static OptionSet parse(JsonValue json, String id, String file, ActionRegistry conditions,
            Set<String> inputs, BlackboardLayout layout) {
        if (json == null || !json.isObject()) {
            throw new AiDataException(file, List.of("the file must hold a JSON object"));
        }
        List<String> problems = new ArrayList<>();
        if (json.getInt("version", 0) != 1) {
            problems.add("version: must be 1");
        }
        float commitment = number(json, "commitment", 0.1f, "", problems);
        float minSwitch = number(json, "minSwitchSeconds", 0.5f, "", problems);
        float random = number(json, "random", 0f, "", problems);
        if (commitment < 0f || minSwitch < 0f || random < 0f || random > 1f) {
            problems.add("commitment and minSwitchSeconds must be >= 0, random 0 to 1");
        }
        List<Option> options = new ArrayList<>();
        JsonValue opts = json.get("options");
        if (opts == null || !opts.isObject() || opts.child == null) {
            problems.add("options: must be an object of option name to settings");
        } else {
            for (JsonValue o = opts.child; o != null; o = o.next) {
                options.add(option(o, "options." + o.name, conditions, inputs, layout, problems));
            }
        }
        if (!problems.isEmpty()) {
            throw new AiDataException(file, problems);
        }
        return new OptionSet(id, commitment, minSwitch, random, options);
    }

    private static Option option(JsonValue o, String path, ActionRegistry conditions, Set<String> inputs,
            BlackboardLayout layout, List<String> problems) {
        Option opt = new Option();
        opt.name = o.name;
        if (!o.isObject()) {
            problems.add(path + ": must be an object");
            return opt;
        }
        JsonValue tree = o.get("tree");
        if (tree == null || !tree.isString() || tree.asString().isBlank()) {
            problems.add(path + ".tree: must name a behaviour tree asset");
        } else {
            opt.tree = tree.asString();
        }
        opt.weight = number(o, "weight", 1f, path + ".", problems);
        opt.cooldown = number(o, "cooldown", 0f, path + ".", problems);
        if (opt.weight < 0f || opt.cooldown < 0f) {
            problems.add(path + ": weight and cooldown must be >= 0");
        }
        JsonValue urgent = o.get("urgent");
        if (urgent != null && !urgent.isBoolean()) {
            problems.add(path + ".urgent: must be true or false");
        }
        opt.urgent = urgent != null && urgent.isBoolean() && urgent.asBoolean();
        JsonValue token = o.get("token");
        if (token != null) {
            if (!token.isString() || token.asString().isBlank()) {
                problems.add(path + ".token: must be a token name");
            } else {
                opt.token = token.asString();
            }
        }
        JsonValue when = o.get("when");
        if (when != null) {
            String cname = when.isObject() ? when.getString("condition", null) : null;
            opt.when = cname == null ? null : conditions.newCondition(cname);
            if (opt.when == null) {
                problems.add(path + ".when: must be {\"condition\": name, ...parameters} with a known condition; "
                        + "conditions: " + conditions.conditionNames());
            } else {
                opt.whenParams = Params.parse(when, Set.of("condition"), path + ".when", problems);
                List<String> found = new ArrayList<>();
                opt.when.validate(opt.whenParams, found);
                for (String p : found) {
                    problems.add(path + ".when: " + p);
                }
            }
        }
        JsonValue cons = o.get("considerations");
        if (cons == null || !cons.isArray() || cons.size == 0) {
            problems.add(path + ".considerations: must be a non-empty array");
            return opt;
        }
        int i = 0;
        for (JsonValue c = cons.child; c != null; c = c.next, i++) {
            String cp = path + ".considerations[" + i + "]";
            if (!c.isObject()) {
                problems.add(cp + ": must be an object");
                continue;
            }
            JsonValue input = c.get("input");
            if (input == null || !input.isString()) {
                problems.add(cp + ".input: must name an input or blackboard slot");
                continue;
            }
            String name = input.asString();
            if (!inputs.contains(name) && layout != null && layout.key(name) == BlackboardLayout.NO_KEY) {
                problems.add(cp + ".input: \"" + name + "\" is neither a registered input nor a slot of "
                        + layout.id());
            }
            float[] range = {0f, 1f};
            JsonValue r = c.get("range");
            if (r != null) {
                if (!r.isArray() || r.size != 2 || !r.child.isNumber() || !r.child.next.isNumber()
                        || r.child.asFloat() == r.child.next.asFloat()) {
                    problems.add(cp + ".range: must be [from, to] with from != to");
                } else {
                    range[0] = r.child.asFloat();
                    range[1] = r.child.next.asFloat();
                }
            }
            opt.inputs.add(name);
            opt.ranges.add(range);
            opt.curves.add(Curve.parse(c, cp, problems));
        }
        return opt;
    }

    private static float number(JsonValue o, String key, float defaultValue, String prefix, List<String> problems) {
        JsonValue v = o.get(key);
        if (v == null) {
            return defaultValue;
        }
        if (!v.isNumber()) {
            problems.add(prefix + key + ": must be a number");
            return defaultValue;
        }
        return v.asFloat();
    }
}
