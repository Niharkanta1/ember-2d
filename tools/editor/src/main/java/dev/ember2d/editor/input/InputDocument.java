package dev.ember2d.editor.input;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.SerializationException;
import dev.ember2d.editor.io.JsonLayout;
import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.input.InputBindings;
import dev.ember2d.input.InputBindingsException;
import dev.ember2d.input.TouchControlsConfig;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A game's {@code input.json} for the Input tab (F-063): contexts with actions and axes, the {@code touch} thresholds
 * and the {@code touchControls}. Immutable: every edit returns a new document. Lossless: the file is held as a
 * {@link JsonTree} and written back in its own {@link JsonLayout}, so key order, unknown keys and number spelling
 * survive and an unchanged file writes the same bytes. The runtime's {@link InputBindings#parse} is the judge of
 * what is valid; {@link #runtimeProblems()} gives its messages.
 */
public final class InputDocument {

    /** The directions of a 1D axis, then of a 2D axis, as the runtime names them. */
    public static final List<String> DIRECTIONS_1D = List.of("negative", "positive");
    public static final List<String> DIRECTIONS_2D = List.of("left", "right", "up", "down");
    /** The {@code touch} threshold fields and the runtime's defaults. */
    public static final Map<String, Float> TOUCH_DEFAULTS = touchDefaults();

    /** One binding used by more than one action or axis direction in the same context. */
    public record Conflict(String context, String binding, List<String> users) {

        /** "F is bound to fire and reload in gameplay". */
        public String message() {
            return binding + " is bound to " + String.join(" and ", users) + " in " + context;
        }
    }

    private final JsonTree.Node root;
    private final JsonLayout layout;
    private final String source;

    private InputDocument(JsonTree.Node root, JsonLayout layout, String source) {
        this.root = root;
        this.layout = layout;
        this.source = source;
    }

    /** Reads a file; a file that is not a JSON object fails with the parser's message. */
    public static InputDocument load(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8), file.getFileName().toString());
    }

    public static InputDocument parse(String text, String source) throws IOException {
        JsonTree.Node root = JsonTree.parse(text, source);
        if (root.type != JsonTree.Type.OBJECT) {
            throw new IOException(source + ": input bindings must be a JSON object");
        }
        return new InputDocument(root, JsonLayout.of(text, root), source);
    }

    /** A new file: version 1 and an empty gameplay context, in the blank template's layout. */
    public static InputDocument empty(String source) {
        try {
            return parse("{\n  \"version\": 1,\n  \"contexts\": {\n    \"gameplay\": {\n      \"actions\": {},\n"
                    + "      \"axes\": {}\n    }\n  }\n}\n", source);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public String source() {
        return source;
    }

    /** The file's text, in its own layout. */
    public String toJson() {
        return layout.write(root);
    }

    /** Writes through a temporary file in the same folder, then moves it into place. */
    public void save(Path file) throws IOException {
        Path target = file.toAbsolutePath().normalize();
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), "." + target.getFileName(), ".tmp");
        try {
            Files.writeString(temp, toJson(), StandardCharsets.UTF_8);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    // ------------------------------------------------------------------ reading

    public List<String> contexts() {
        JsonTree.Node c = root.get("contexts");
        return c == null || c.type != JsonTree.Type.OBJECT ? List.of() : List.copyOf(c.fields.keySet());
    }

    public List<String> actions(String context) {
        return keys(section(context, "actions"));
    }

    public List<String> bindings(String context, String action) {
        return strings(get(section(context, "actions"), action));
    }

    public List<String> axes(String context) {
        return keys(section(context, "axes"));
    }

    /** Whether an axis has left/right/up/down (else negative/positive). */
    public boolean axis2D(String context, String axis) {
        JsonTree.Node a = get(section(context, "axes"), axis);
        if (a == null || a.type != JsonTree.Type.OBJECT) {
            return false;
        }
        for (String d : DIRECTIONS_2D) {
            if (a.get(d) != null) {
                return true;
            }
        }
        return a.get("normalize") != null;
    }

    public List<String> directions(String context, String axis) {
        return axis2D(context, axis) ? DIRECTIONS_2D : DIRECTIONS_1D;
    }

    public List<String> axisBindings(String context, String axis, String direction) {
        return strings(get(get(section(context, "axes"), axis), direction));
    }

    /** The 2D axis's {@code normalize}, or null when not set (the runtime's default is true). */
    public Boolean normalize(String context, String axis) {
        JsonTree.Node n = get(get(section(context, "axes"), axis), "normalize");
        return n != null && n.type == JsonTree.Type.BOOLEAN ? Boolean.valueOf(n.text) : null;
    }

    /** Every action name in the file, in order. */
    public List<String> allActions() {
        List<String> out = new ArrayList<>();
        for (String c : contexts()) {
            out.addAll(actions(c));
        }
        return out;
    }

    /** Every axis name in the file; with {@code twoD} only 2D axes. */
    public List<String> allAxes(boolean twoD) {
        List<String> out = new ArrayList<>();
        for (String c : contexts()) {
            for (String a : axes(c)) {
                if (!twoD || axis2D(c, a)) {
                    out.add(a);
                }
            }
        }
        return out;
    }

    /** Whether any context already has an action or axis with this name (names are unique across the file). */
    public boolean nameUsed(String name) {
        return allActions().contains(name) || allAxes(false).contains(name);
    }

    /** A {@code touch} threshold, or null when the file leaves the runtime's default. */
    public Float touch(String field) {
        JsonTree.Node n = get(root.get("touch"), field);
        return n == null ? null : number(n);
    }

    public boolean hasTouchControls() {
        JsonTree.Node t = root.get("touchControls");
        return t != null && t.type == JsonTree.Type.OBJECT;
    }

    /** A value inside {@code touchControls}: a string, a Float, a Boolean, or null; the path mixes keys and indexes. */
    public Object touchValue(Object... path) {
        JsonTree.Node n = at(root.get("touchControls"), path);
        if (n == null) {
            return null;
        }
        return switch (n.type) {
            case STRING -> n.text;
            case NUMBER -> number(n);
            case BOOLEAN -> Boolean.valueOf(n.text);
            default -> null;
        };
    }

    /** Whether {@code touchControls} has the control ({@code joystick}, {@code dpad}, {@code aimStick}). */
    public boolean hasControl(String control) {
        JsonTree.Node n = get(root.get("touchControls"), control);
        return n != null && n.type == JsonTree.Type.OBJECT;
    }

    public int buttonCount() {
        JsonTree.Node b = get(root.get("touchControls"), "buttons");
        return b == null || b.type != JsonTree.Type.ARRAY ? 0 : b.items.size();
    }

    // ------------------------------------------------------------------ checks

    /** The runtime's own problems with this file, empty when {@link InputBindings#parse} accepts it. */
    public List<String> runtimeProblems() {
        try {
            InputBindings.parse(new JsonReader().parse(toJson()), source);
            return List.of();
        } catch (InputBindingsException e) {
            return e.problems().isEmpty() ? List.of(e.getMessage()) : e.problems();
        } catch (SerializationException | IllegalArgumentException e) {
            return List.of(source + ": " + e.getMessage());
        }
    }

    /** The touch controls as the runtime reads them, or null when there are none or the file is invalid. */
    public TouchControlsConfig touchConfig() {
        try {
            return InputBindings.parse(new JsonReader().parse(toJson()), source).touchControls();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Bindings used twice in one context: by two actions, or an action and an axis direction, or two axis
     * directions. The same binding in different contexts is fine.
     */
    public List<Conflict> conflicts() {
        List<Conflict> out = new ArrayList<>();
        for (String c : contexts()) {
            Map<String, Set<String>> users = new LinkedHashMap<>();
            for (String a : actions(c)) {
                for (String b : bindings(c, a)) {
                    users.computeIfAbsent(b, k -> new LinkedHashSet<>()).add(a);
                }
            }
            for (String a : axes(c)) {
                for (String d : directions(c, a)) {
                    for (String b : axisBindings(c, a, d)) {
                        users.computeIfAbsent(b, k -> new LinkedHashSet<>()).add(a + " " + d);
                    }
                }
            }
            for (Map.Entry<String, Set<String>> e : users.entrySet()) {
                if (e.getValue().size() > 1) {
                    out.add(new Conflict(c, e.getKey(), List.copyOf(e.getValue())));
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ edits (each returns a new document)

    public InputDocument withContext(String name) {
        return edit(r -> {
            JsonTree.Node contexts = child(r, "contexts");
            if (contexts.get(name) == null) {
                JsonTree.Node c = JsonTree.Node.object();
                c.put("actions", JsonTree.Node.object());
                c.put("axes", JsonTree.Node.object());
                contexts.put(name, c);
            }
        });
    }

    public InputDocument withContextRenamed(String from, String to) {
        return edit(r -> {
            JsonTree.Node contexts = r.get("contexts");
            r.put("contexts", renamed(contexts, from, to));
        });
    }

    public InputDocument withoutContext(String name) {
        return edit(r -> r.get("contexts").put(name, null));
    }

    public InputDocument withAction(String context, String name) {
        return edit(r -> sectionFor(r, context, "actions").put(name, JsonTree.Node.array()));
    }

    /** Renames an action and every touch control that uses it. */
    public InputDocument withActionRenamed(String context, String from, String to) {
        return edit(r -> {
            JsonTree.Node ctx = r.get("contexts").get(context);
            ctx.put("actions", renamed(ctx.get("actions"), from, to));
            JsonTree.Node t = r.get("touchControls");
            JsonTree.Node buttons = get(t, "buttons");
            if (buttons != null && buttons.type == JsonTree.Type.ARRAY) {
                for (JsonTree.Node b : buttons.items) {
                    replaceString(b, "action", from, to);
                }
            }
            replaceString(get(t, "aimStick"), "fire", from, to);
        });
    }

    public InputDocument withoutAction(String context, String name) {
        return edit(r -> sectionFor(r, context, "actions").put(name, null));
    }

    /** Moves an action, with its bindings, to the end of another context. */
    public InputDocument withActionMoved(String context, String name, String toContext) {
        return edit(r -> {
            JsonTree.Node from = sectionFor(r, context, "actions");
            JsonTree.Node value = from.get(name);
            if (value == null || context.equals(toContext)) {
                return;
            }
            from.put(name, null);
            sectionFor(r, toContext, "actions").put(name, value);
        });
    }

    public InputDocument withBindings(String context, String action, List<String> bindings) {
        return edit(r -> sectionFor(r, context, "actions").put(action, stringArray(
                sectionFor(r, context, "actions").get(action), bindings)));
    }

    /** Adds an axis with empty directions: left/right/up/down for {@code twoD}, else negative/positive. */
    public InputDocument withAxis(String context, String name, boolean twoD) {
        return edit(r -> {
            JsonTree.Node axis = JsonTree.Node.object();
            for (String d : twoD ? DIRECTIONS_2D : DIRECTIONS_1D) {
                axis.put(d, JsonTree.Node.array());
            }
            sectionFor(r, context, "axes").put(name, axis);
        });
    }

    /** Renames an axis and every touch control that drives it. */
    public InputDocument withAxisRenamed(String context, String from, String to) {
        return edit(r -> {
            JsonTree.Node ctx = r.get("contexts").get(context);
            ctx.put("axes", renamed(ctx.get("axes"), from, to));
            JsonTree.Node t = r.get("touchControls");
            for (String control : List.of("joystick", "dpad", "aimStick")) {
                replaceString(get(t, control), "axis", from, to);
            }
        });
    }

    public InputDocument withoutAxis(String context, String name) {
        return edit(r -> sectionFor(r, context, "axes").put(name, null));
    }

    public InputDocument withAxisBindings(String context, String axis, String direction, List<String> bindings) {
        return edit(r -> {
            JsonTree.Node a = sectionFor(r, context, "axes").get(axis);
            if (a != null && a.type == JsonTree.Type.OBJECT) {
                a.put(direction, stringArray(a.get(direction), bindings));
            }
        });
    }

    /** Sets a 2D axis's {@code normalize}; null removes it (the runtime's default, true). */
    public InputDocument withNormalize(String context, String axis, Boolean normalize) {
        return edit(r -> {
            JsonTree.Node a = sectionFor(r, context, "axes").get(axis);
            if (a != null && a.type == JsonTree.Type.OBJECT) {
                a.put("normalize", normalize == null ? null : JsonTree.Node.bool(normalize));
            }
        });
    }

    /** Sets a {@code touch} threshold; null removes it, and an empty section is removed too. */
    public InputDocument withTouch(String field, Float value) {
        return edit(r -> {
            JsonTree.Node t = r.get("touch");
            if (value == null) {
                if (t != null && t.type == JsonTree.Type.OBJECT) {
                    t.put(field, null);
                    if (t.fields.isEmpty()) {
                        r.put("touch", null);
                    }
                }
                return;
            }
            putNumber(child(r, "touch"), field, value);
        });
    }

    /** Adds {@code touchControls} (opacity 0.35, nothing else) or removes the whole section. */
    public InputDocument withTouchControls(boolean on) {
        return edit(r -> {
            if (!on) {
                r.put("touchControls", null);
            } else if (r.get("touchControls") == null) {
                JsonTree.Node t = JsonTree.Node.object();
                t.put("opacity", JsonTree.Node.number("0.35"));
                r.put("touchControls", t);
            }
        });
    }

    /**
     * Sets a value inside {@code touchControls}: a String, a Number, a Boolean, or null to remove the field. The path
     * mixes keys and button indexes, for example {@code ("buttons", 0, "x")}.
     */
    public InputDocument withTouchValue(Object value, Object... path) {
        return edit(r -> {
            JsonTree.Node parent = at(child(r, "touchControls"), java.util.Arrays.copyOf(path, path.length - 1));
            if (parent == null || parent.type != JsonTree.Type.OBJECT) {
                return;
            }
            String key = (String) path[path.length - 1];
            if (value == null) {
                parent.put(key, null);
            } else if (value instanceof String s) {
                parent.put(key, JsonTree.Node.string(s));
            } else if (value instanceof Boolean b) {
                parent.put(key, JsonTree.Node.bool(b));
            } else {
                putNumber(parent, key, ((Number) value).floatValue());
            }
        });
    }

    /**
     * Sets the stick: {@code "joystick"} (floating, the first 2D axis), {@code "dpad"} or null for none. The other
     * kind is removed (a game has one or the other).
     */
    public InputDocument withStick(String kind) {
        String axis = allAxes(true).isEmpty() ? "move" : allAxes(true).get(0);
        return edit(r -> {
            JsonTree.Node t = child(r, "touchControls");
            if ("joystick".equals(kind) && t.get("joystick") == null) {
                t.put("dpad", null);
                t.put("joystick", control("axis", axis, "mode", "floating", "x", 96, "y", 96, "radius", 56,
                        "deadZone", 0.2));
            } else if ("dpad".equals(kind) && t.get("dpad") == null) {
                t.put("joystick", null);
                t.put("dpad", control("axis", axis, "x", 96, "y", 96, "radius", 56, "diagonals", true));
            } else if (kind == null) {
                t.put("joystick", null);
                t.put("dpad", null);
            }
        });
    }

    /** Adds the aim stick (an unused 2D axis if there is one) or removes it. */
    public InputDocument withAimStick(boolean on) {
        List<String> twoD = allAxes(true);
        String stickAxis = (String) touchValue(hasControl("dpad") ? "dpad" : "joystick", "axis");
        String axis = twoD.stream().filter(a -> !a.equals(stickAxis)).findFirst().orElse("aim");
        return edit(r -> {
            JsonTree.Node t = child(r, "touchControls");
            if (!on) {
                t.put("aimStick", null);
            } else if (t.get("aimStick") == null) {
                t.put("aimStick", control("axis", axis, "x", 120, "y", 120, "radius", 56, "deadZone", 0.2));
            }
        });
    }

    /** Adds a button for the first action, 48 dp from the right and 48 dp higher than the last button. */
    public InputDocument withButtonAdded() {
        List<String> actions = allActions();
        int n = buttonCount();
        return edit(r -> {
            JsonTree.Node t = child(r, "touchControls");
            JsonTree.Node buttons = t.get("buttons");
            if (buttons == null || buttons.type != JsonTree.Type.ARRAY) {
                buttons = JsonTree.Node.array();
                t.put("buttons", buttons);
            }
            buttons.items.add(control("action", actions.isEmpty() ? "" : actions.get(0), "label", "", "x", 48,
                    "y", 48 + 72 * n, "radius", 28));
        });
    }

    public InputDocument withButtonRemoved(int index) {
        return edit(r -> {
            JsonTree.Node buttons = get(r.get("touchControls"), "buttons");
            if (buttons != null && buttons.type == JsonTree.Type.ARRAY && index >= 0 && index < buttons.items.size()) {
                buttons.items.remove(index);
            }
        });
    }

    // ------------------------------------------------------------------ helpers

    private interface Edit {
        void apply(JsonTree.Node root);
    }

    private InputDocument edit(Edit edit) {
        JsonTree.Node copy = root.copy();
        edit.apply(copy);
        return new InputDocument(copy, layout, source);
    }

    private JsonTree.Node section(String context, String kind) {
        return get(get(root.get("contexts"), context), kind);
    }

    /** The context's actions or axes object, created when missing. */
    private static JsonTree.Node sectionFor(JsonTree.Node root, String context, String kind) {
        return child(child(child(root, "contexts"), context), kind);
    }

    private static JsonTree.Node child(JsonTree.Node parent, String key) {
        JsonTree.Node n = parent.get(key);
        if (n == null || n.type != JsonTree.Type.OBJECT) {
            n = JsonTree.Node.object();
            parent.put(key, n);
        }
        return n;
    }

    private static JsonTree.Node get(JsonTree.Node n, String key) {
        return n == null || n.type != JsonTree.Type.OBJECT ? null : n.get(key);
    }

    private static JsonTree.Node at(JsonTree.Node n, Object... path) {
        for (Object p : path) {
            if (n == null) {
                return null;
            }
            if (p instanceof Integer i) {
                n = n.type == JsonTree.Type.ARRAY && i >= 0 && i < n.items.size() ? n.items.get(i) : null;
            } else {
                n = get(n, (String) p);
            }
        }
        return n;
    }

    private static List<String> keys(JsonTree.Node n) {
        return n == null || n.type != JsonTree.Type.OBJECT ? List.of() : List.copyOf(n.fields.keySet());
    }

    private static List<String> strings(JsonTree.Node n) {
        if (n == null || n.type != JsonTree.Type.ARRAY) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (JsonTree.Node item : n.items) {
            if (item.type == JsonTree.Type.STRING) {
                out.add(item.text);
            }
        }
        return out;
    }

    /** A string array keeping the old array's one-line layout. */
    private static JsonTree.Node stringArray(JsonTree.Node old, List<String> values) {
        JsonTree.Node a = JsonTree.Node.array();
        a.inline = old == null ? null : old.inline;
        for (String v : values) {
            a.items.add(JsonTree.Node.string(Objects.requireNonNull(v, "binding")));
        }
        return a;
    }

    private static void replaceString(JsonTree.Node o, String key, String from, String to) {
        JsonTree.Node n = get(o, key);
        if (n != null && n.type == JsonTree.Type.STRING && n.text.equals(from)) {
            o.put(key, JsonTree.Node.string(to));
        }
    }

    /** The object with key {@code from} renamed, keeping its position and layout. */
    private static JsonTree.Node renamed(JsonTree.Node o, String from, String to) {
        JsonTree.Node out = JsonTree.Node.object();
        out.inline = o.inline;
        for (Map.Entry<String, JsonTree.Node> e : o.fields.entrySet()) {
            out.put(e.getKey().equals(from) ? to : e.getKey(), e.getValue());
        }
        return out;
    }

    private static JsonTree.Node control(Object... keyValues) {
        JsonTree.Node o = JsonTree.Node.object();
        for (int i = 0; i < keyValues.length; i += 2) {
            String key = (String) keyValues[i];
            Object v = keyValues[i + 1];
            if (v instanceof String s) {
                o.put(key, JsonTree.Node.string(s));
            } else if (v instanceof Boolean b) {
                o.put(key, JsonTree.Node.bool(b));
            } else {
                o.put(key, JsonTree.Node.number(format(((Number) v).floatValue())));
            }
        }
        return o;
    }

    /** Sets a number field; an equal number keeps its spelling. */
    private static void putNumber(JsonTree.Node o, String key, float value) {
        JsonTree.Node old = o.get(key);
        Float current = old == null ? null : number(old);
        if (current == null || Float.compare(current, value) != 0) {
            o.put(key, JsonTree.Node.number(format(value)));
        }
    }

    private static Float number(JsonTree.Node n) {
        if (n.type != JsonTree.Type.NUMBER) {
            return null;
        }
        try {
            return Float.parseFloat(n.text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A number as a file would spell it: whole numbers without a decimal point. */
    static String format(float v) {
        if (v == (long) v) {
            return Long.toString((long) v);
        }
        String s = Float.toString(v);
        return s.contains("E") ? new BigDecimal(s).stripTrailingZeros().toPlainString() : s;
    }

    private static Map<String, Float> touchDefaults() {
        Map<String, Float> m = new LinkedHashMap<>();
        dev.ember2d.input.TouchThresholds d = dev.ember2d.input.TouchThresholds.DEFAULTS;
        m.put("tapSlop", d.tapSlop());
        m.put("tapTime", d.tapTime());
        m.put("doubleTapTime", d.doubleTapTime());
        m.put("longPressTime", d.longPressTime());
        m.put("swipeDistance", d.swipeDistance());
        m.put("swipeTime", d.swipeTime());
        return java.util.Collections.unmodifiableMap(m);
    }
}
