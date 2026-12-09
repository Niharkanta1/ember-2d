package dev.ember2d.editor.animation;

import dev.ember2d.editor.io.JsonLayout;
import dev.ember2d.editor.io.JsonTree;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An animation state machine ({@code *.asm.json}, F-007) for the Animation tab (F-058); see
 * {@link AnimationDocument}. Renaming a parameter or a state rewrites every reference in one edit; whether the result
 * is valid is decided by the runtime's {@code AsmLibrary} ({@link AnimationValidator}).
 */
public final class AsmDocument extends AnimationDocument {

    /** Parameter types as the file spells them. */
    public static final List<String> TYPES = List.of("bool", "float", "int", "trigger");

    /** A state's fields; {@code speed} NaN means "not set" (1). */
    public record StateFields(String clip, float speed, String speedParam, boolean exitOnFinish) {

        public StateFields withClip(String c) {
            return new StateFields(c, speed, speedParam, exitOnFinish);
        }

        public StateFields withSpeed(float s) {
            return new StateFields(clip, s, speedParam, exitOnFinish);
        }

        public StateFields withSpeedParam(String p) {
            return new StateFields(clip, speed, p, exitOnFinish);
        }

        public StateFields withExitOnFinish(boolean e) {
            return new StateFields(clip, speed, speedParam, e);
        }
    }

    /**
     * A transition's fields; {@code from} is a state or {@code *}; null {@code when} or {@code priority} and NaN
     * times mean "not set".
     */
    public record TransitionFields(String from, String to, String when, Integer priority, float minTime,
            float exitTime) {

        public static TransitionFields of(String from, String to, String when) {
            return new TransitionFields(from, to, when, null, Float.NaN, Float.NaN);
        }

        public TransitionFields withFrom(String f) {
            return new TransitionFields(f, to, when, priority, minTime, exitTime);
        }

        public TransitionFields withTo(String t) {
            return new TransitionFields(from, t, when, priority, minTime, exitTime);
        }

        public TransitionFields withWhen(String w) {
            return new TransitionFields(from, to, w, priority, minTime, exitTime);
        }

        public TransitionFields withPriority(Integer p) {
            return new TransitionFields(from, to, when, p, minTime, exitTime);
        }

        public TransitionFields withMinTime(float t) {
            return new TransitionFields(from, to, when, priority, t, exitTime);
        }

        public TransitionFields withExitTime(float t) {
            return new TransitionFields(from, to, when, priority, minTime, t);
        }
    }

    private AsmDocument(JsonTree.Node root, JsonLayout layout, String source) {
        super(root, layout, source);
    }

    /**
     * Reads a state machine.
     *
     * @throws IOException when the file cannot be read, is not JSON (the message names the line) or not an object
     */
    public static AsmDocument load(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
    }

    static AsmDocument parse(String text, String source) throws IOException {
        JsonTree.Node root = parseRoot(text, source, "a state machine");
        return new AsmDocument(root, JsonLayout.of(text, root), source);
    }

    /**
     * A new state machine for File › New Animation: one state per clip, the first one initial, no parameters and no
     * transitions. Written as F-007's examples are (one-space indent).
     */
    public static AsmDocument create(String clipSetId, List<String> clips, String source) {
        if (clips.isEmpty()) {
            throw new IllegalArgumentException("The clip set has no clips");
        }
        JsonTree.Node root = JsonTree.Node.object();
        root.put("version", JsonTree.Node.number(1));
        root.put("clipSet", JsonTree.Node.string(clipSetId));
        root.put("parameters", JsonTree.Node.object());
        root.put("initial", JsonTree.Node.string(clips.get(0)));
        JsonTree.Node states = JsonTree.Node.object();
        for (String clip : clips) {
            JsonTree.Node s = JsonTree.Node.object();
            s.inline = false;
            s.put("clip", JsonTree.Node.string(clip));
            states.put(clip, s);
        }
        root.put("states", states);
        root.put("transitions", JsonTree.Node.array());
        return new AsmDocument(root, JsonLayout.DEFAULT, source);
    }

    private AsmDocument with(JsonTree.Node newRoot) {
        return new AsmDocument(newRoot, layout, source);
    }

    // ------------------------------------------------------------------ reading

    private JsonTree.Node object(String key) {
        JsonTree.Node n = root.get(key);
        return n != null && n.type == JsonTree.Type.OBJECT ? n : null;
    }

    public String clipSet() {
        return string(root, "clipSet");
    }

    public String initial() {
        return string(root, "initial");
    }

    /** Parameter name to type, in file order (types the runtime does not know are kept as written). */
    public Map<String, String> parameters() {
        Map<String, String> out = new LinkedHashMap<>();
        JsonTree.Node p = object("parameters");
        if (p != null) {
            for (Map.Entry<String, JsonTree.Node> e : p.fields.entrySet()) {
                out.put(e.getKey(), e.getValue().text == null ? "" : e.getValue().text);
            }
        }
        return out;
    }

    public List<String> stateNames() {
        JsonTree.Node s = object("states");
        return s == null ? List.of() : List.copyOf(s.fields.keySet());
    }

    /** A state's fields, or null. */
    public StateFields state(String name) {
        JsonTree.Node s = object("states");
        JsonTree.Node n = s == null ? null : s.get(name);
        if (n == null || n.type != JsonTree.Type.OBJECT) {
            return null;
        }
        return new StateFields(string(n, "clip"), number(n, "speed"), string(n, "speedParam"),
                n.bool("exitOnFinish", false));
    }

    private JsonTree.Node transitionsNode() {
        JsonTree.Node t = root.get("transitions");
        return t != null && t.type == JsonTree.Type.ARRAY ? t : null;
    }

    /** Transitions in file order (an entry that is not an object reads as empty fields). */
    public List<TransitionFields> transitions() {
        List<TransitionFields> out = new ArrayList<>();
        JsonTree.Node t = transitionsNode();
        if (t != null) {
            for (JsonTree.Node n : t.items) {
                out.add(read(n));
            }
        }
        return out;
    }

    private static TransitionFields read(JsonTree.Node n) {
        if (n.type != JsonTree.Type.OBJECT) {
            return new TransitionFields(null, null, null, null, Float.NaN, Float.NaN);
        }
        float p = number(n, "priority");
        return new TransitionFields(string(n, "from"), string(n, "to"), string(n, "when"),
                Float.isNaN(p) ? null : (int) p, number(n, "minTime"), number(n, "exitTime"));
    }

    // ------------------------------------------------------------------ edits: root

    public AsmDocument withClipSet(String id) {
        if (Objects.equals(id, clipSet())) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        putString(copy, "clipSet", id);
        return with(copy);
    }

    public AsmDocument withInitial(String state) {
        if (Objects.equals(state, initial())) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        putString(copy, "initial", state);
        return with(copy);
    }

    /** The root's object field, created (before {@code before}, or last) when missing. */
    private static JsonTree.Node ensureObject(JsonTree.Node[] rootRef, String key, String before) {
        JsonTree.Node r = rootRef[0];
        JsonTree.Node n = r.get(key);
        if (n != null && n.type == JsonTree.Type.OBJECT) {
            return n;
        }
        n = JsonTree.Node.object();
        if (r.get(key) != null || r.get(before) == null) {
            r.put(key, n);
            return n;
        }
        JsonTree.Node ordered = JsonTree.Node.object();
        ordered.inline = r.inline;
        for (Map.Entry<String, JsonTree.Node> e : r.fields.entrySet()) {
            if (e.getKey().equals(before)) {
                ordered.put(key, n);
            }
            ordered.put(e.getKey(), e.getValue());
        }
        rootRef[0] = ordered;
        return n;
    }

    // ------------------------------------------------------------------ edits: parameters

    public AsmDocument withNewParameter(String name, String type) {
        requireName(name, "parameter");
        if (parameters().containsKey(name)) {
            throw new IllegalArgumentException("There is already a parameter \"" + name + "\"");
        }
        JsonTree.Node[] ref = {root.copy()};
        ensureObject(ref, "parameters", "initial").put(name, JsonTree.Node.string(type));
        return with(ref[0]);
    }

    public AsmDocument withParameterType(String name, String type) {
        if (!parameters().containsKey(name) || type.equals(parameters().get(name))) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        copy.get("parameters").put(name, JsonTree.Node.string(type));
        return with(copy);
    }

    /** Removes a parameter; conditions that use it are left for the runtime to report. */
    public AsmDocument withoutParameter(String name) {
        if (!parameters().containsKey(name)) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        copy.get("parameters").put(name, null);
        return with(copy);
    }

    /** Renames a parameter in place and rewrites every {@code when} and {@code speedParam} that uses it. */
    public AsmDocument withRenamedParameter(String name, String newName) {
        if (name.equals(newName) || !parameters().containsKey(name)) {
            return this;
        }
        requireName(newName, "parameter");
        if (parameters().containsKey(newName)) {
            throw new IllegalArgumentException("There is already a parameter \"" + newName + "\"");
        }
        JsonTree.Node copy = root.copy();
        copy.put("parameters", renamed(copy.get("parameters"), name, newName));
        JsonTree.Node states = copy.get("states");
        if (states != null && states.type == JsonTree.Type.OBJECT) {
            for (JsonTree.Node s : states.fields.values()) {
                if (s.type == JsonTree.Type.OBJECT && name.equals(string(s, "speedParam"))) {
                    s.put("speedParam", JsonTree.Node.string(newName));
                }
            }
        }
        JsonTree.Node t = copy.get("transitions");
        if (t != null && t.type == JsonTree.Type.ARRAY) {
            for (JsonTree.Node n : t.items) {
                String when = n.type == JsonTree.Type.OBJECT ? string(n, "when") : null;
                if (when != null) {
                    String rewritten = renameInCondition(when, name, newName);
                    if (!rewritten.equals(when)) {
                        n.put("when", JsonTree.Node.string(rewritten));
                    }
                }
            }
        }
        return with(copy);
    }

    /** Replaces whole-name uses of a parameter in a condition ({@code a.b} names, as the runtime reads them). */
    static String renameInCondition(String when, String name, String newName) {
        Matcher m = Pattern.compile("(?<![A-Za-z0-9_.])" + Pattern.quote(name) + "(?![A-Za-z0-9_.])").matcher(when);
        return m.replaceAll(Matcher.quoteReplacement(newName));
    }

    // ------------------------------------------------------------------ edits: states

    public AsmDocument withNewState(String name, StateFields fields) {
        requireStateName(name);
        if (stateNames().contains(name)) {
            throw new IllegalArgumentException("There is already a state \"" + name + "\"");
        }
        JsonTree.Node[] ref = {root.copy()};
        JsonTree.Node states = ensureObject(ref, "states", "transitions");
        JsonTree.Node s = JsonTree.Node.object();
        writeState(s, null, fields);
        states.put(name, s);
        return with(ref[0]);
    }

    /** Changes a state's fields; only the fields that differ from the file are written. */
    public AsmDocument withState(String name, StateFields fields) {
        StateFields before = state(name);
        if (before == null) {
            throw new IllegalArgumentException("There is no state \"" + name + "\"");
        }
        if (before.equals(fields)) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        writeState(copy.get("states").get(name), before, fields);
        return with(copy);
    }

    private static void writeState(JsonTree.Node s, StateFields before, StateFields f) {
        if (before == null || !Objects.equals(before.clip(), f.clip())) {
            putString(s, "clip", f.clip());
        }
        if (before == null || Float.compare(before.speed(), f.speed()) != 0) {
            putNumber(s, "speed", f.speed());
        }
        if (before == null || !Objects.equals(before.speedParam(), f.speedParam())) {
            putString(s, "speedParam", f.speedParam());
        }
        if (before == null || before.exitOnFinish() != f.exitOnFinish()) {
            s.put("exitOnFinish", f.exitOnFinish() ? JsonTree.Node.bool(true) : null);
        }
    }

    /** Renames a state in place and rewrites {@code initial} and every {@code from} and {@code to}. */
    public AsmDocument withRenamedState(String name, String newName) {
        if (name.equals(newName) || !stateNames().contains(name)) {
            return this;
        }
        requireStateName(newName);
        if (stateNames().contains(newName)) {
            throw new IllegalArgumentException("There is already a state \"" + newName + "\"");
        }
        JsonTree.Node copy = root.copy();
        copy.put("states", renamed(copy.get("states"), name, newName));
        if (name.equals(string(copy, "initial"))) {
            copy.put("initial", JsonTree.Node.string(newName));
        }
        JsonTree.Node t = copy.get("transitions");
        if (t != null && t.type == JsonTree.Type.ARRAY) {
            for (JsonTree.Node n : t.items) {
                if (n.type != JsonTree.Type.OBJECT) {
                    continue;
                }
                for (String key : new String[] {"from", "to"}) {
                    if (name.equals(string(n, key))) {
                        n.put(key, JsonTree.Node.string(newName));
                    }
                }
            }
        }
        return with(copy);
    }

    /**
     * Removes a state and every transition from or to it; when it was {@code initial}, the first remaining state
     * becomes initial.
     */
    public AsmDocument withoutState(String name) {
        if (!stateNames().contains(name)) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        copy.get("states").put(name, null);
        JsonTree.Node t = copy.get("transitions");
        if (t != null && t.type == JsonTree.Type.ARRAY) {
            t.items.removeIf(n -> n.type == JsonTree.Type.OBJECT
                    && (name.equals(string(n, "from")) || name.equals(string(n, "to"))));
        }
        if (name.equals(string(copy, "initial"))) {
            JsonTree.Node states = copy.get("states");
            putString(copy, "initial", states.fields.isEmpty() ? null : states.fields.keySet().iterator().next());
        }
        return with(copy);
    }

    /** Moves a state to a position in the list (file order; the graph's default layout follows it). */
    public AsmDocument withMovedState(String name, int index) {
        if (stateNames().indexOf(name) == index) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        copy.put("states", moved(copy.get("states"), name, index));
        return with(copy);
    }

    // ------------------------------------------------------------------ edits: transitions

    public AsmDocument withNewTransition(TransitionFields fields) {
        JsonTree.Node copy = root.copy();
        JsonTree.Node t = copy.get("transitions");
        if (t == null || t.type != JsonTree.Type.ARRAY) {
            t = JsonTree.Node.array();
            copy.put("transitions", t);
        }
        JsonTree.Node n = JsonTree.Node.object();
        writeTransition(n, null, fields);
        t.items.add(n);
        return with(copy);
    }

    /** Changes a transition's fields; only the fields that differ from the file are written. */
    public AsmDocument withTransition(int index, TransitionFields fields) {
        List<TransitionFields> all = transitions();
        if (index < 0 || index >= all.size()) {
            throw new IllegalArgumentException("There is no transition " + index);
        }
        TransitionFields before = all.get(index);
        if (before.equals(fields)) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        JsonTree.Node n = copy.get("transitions").items.get(index);
        if (n.type != JsonTree.Type.OBJECT) {
            n = JsonTree.Node.object();
            copy.get("transitions").items.set(index, n);
            before = null;
        }
        writeTransition(n, before, fields);
        return with(copy);
    }

    private static void writeTransition(JsonTree.Node n, TransitionFields before, TransitionFields f) {
        if (before == null || !Objects.equals(before.from(), f.from())) {
            putString(n, "from", f.from());
        }
        if (before == null || !Objects.equals(before.to(), f.to())) {
            putString(n, "to", f.to());
        }
        if (before == null || !Objects.equals(before.when(), f.when())) {
            putString(n, "when", f.when() == null || f.when().isBlank() ? null : f.when());
        }
        if (before == null || !Objects.equals(before.priority(), f.priority())) {
            putNumber(n, "priority", f.priority() == null ? Float.NaN : f.priority());
        }
        if (before == null || Float.compare(before.minTime(), f.minTime()) != 0) {
            putNumber(n, "minTime", f.minTime());
        }
        if (before == null || Float.compare(before.exitTime(), f.exitTime()) != 0) {
            putNumber(n, "exitTime", f.exitTime());
        }
    }

    /** Moves a transition (order breaks priority ties). */
    public AsmDocument withMovedTransition(int from, int to) {
        int size = transitions().size();
        if (from == to || from < 0 || from >= size || to < 0 || to >= size) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        List<JsonTree.Node> items = copy.get("transitions").items;
        items.add(to, items.remove(from));
        return with(copy);
    }

    public AsmDocument withoutTransition(int index) {
        if (index < 0 || index >= transitions().size()) {
            return this;
        }
        JsonTree.Node copy = root.copy();
        copy.get("transitions").items.remove(index);
        return with(copy);
    }

    /** State names are free text, except blank and {@code *} (any state in a transition). */
    private static void requireStateName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A state needs a name");
        }
        if (name.equals("*")) {
            throw new IllegalArgumentException("\"*\" means any state in a transition; pick another name");
        }
    }

    private static void requireName(String name, String what) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A " + what + " needs a name");
        }
        if (!name.matches("[A-Za-z_][A-Za-z0-9_.]*")) {
            throw new IllegalArgumentException("\"" + name + "\" is not a valid " + what
                    + " name (letters, digits, _ and ., starting with a letter or _)");
        }
    }
}
