package dev.ember2d.editor.uilayout;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.SerializationException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A {@code *.ui.json} file being edited (F-062): the JSON tree, addressed by the same paths the runtime's problems use
 * ({@code root}, {@code root/children/2}, {@code root/child}, {@code root/items/0}, {@code root/tabs/1/page}), with
 * typed edits. Keys keep their order; {@link #toJson()} writes a stable text (two-space indent, short values on one
 * line), so a file the editor wrote reads back to the same text.
 */
public final class UiLayoutDocument {

    private static final int LINE = 110;
    private final JsonValue file;

    private UiLayoutDocument(JsonValue file) {
        this.file = file;
    }

    /** Reads a file; a text that is not a JSON object throws {@link IOException} with the parser's message. */
    public static UiLayoutDocument load(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    public static UiLayoutDocument parse(String json) throws IOException {
        JsonValue value;
        try {
            value = new JsonReader().parse(json);
        } catch (SerializationException e) {
            throw new IOException(e.getMessage(), e);
        }
        if (value == null || !value.isObject()) {
            throw new IOException("A UI layout must be a JSON object with \"version\" and \"root\"");
        }
        return new UiLayoutDocument(value);
    }

    /** The file's tree (a copy, for the runtime and the preview). */
    public JsonValue json() {
        return new JsonReader().parse(toJson());
    }

    public void save(Path file) throws IOException {
        Files.writeString(file, toJson(), StandardCharsets.UTF_8);
    }

    // ---- reading ----

    /** The node at {@code path}, or null. */
    public JsonValue node(String path) {
        String[] parts = path.split("/");
        if (parts.length == 0 || !parts[0].equals("root")) {
            return null;
        }
        JsonValue v = file.get("root");
        for (int i = 1; i < parts.length && v != null; i++) {
            if (v.isArray()) {
                int index;
                try {
                    index = Integer.parseInt(parts[i]);
                } catch (NumberFormatException e) {
                    return null;
                }
                v = index >= 0 && index < v.size ? v.get(index) : null;
            } else if (v.isObject()) {
                v = v.get(parts[i]);
            } else {
                return null;
            }
        }
        return v;
    }

    public boolean exists(String path) {
        JsonValue n = node(path);
        return n != null && n.isObject();
    }

    /** The widget type at {@code path}, or null. */
    public String type(String path) {
        JsonValue n = node(path);
        return n == null || !n.isObject() ? null : n.getString("type", null);
    }

    /** The widgets inside {@code path}, in order (tab pages for {@code Tabs}). */
    public List<String> children(String path) {
        String type = type(path);
        List<String> out = new ArrayList<>();
        if (type == null || !UiWidgets.known(type)) {
            return out;
        }
        JsonValue n = node(path);
        switch (UiWidgets.slot(type)) {
            case CHILDREN -> addEach(out, n.get("children"), path + "/children/", "");
            case ITEMS -> addEach(out, n.get("items"), path + "/items/", "");
            case TABS -> addEach(out, n.get("tabs"), path + "/tabs/", "/page");
            case CHILD -> {
                if (n.get("child") != null && n.get("child").isObject()) {
                    out.add(path + "/child");
                }
            }
            case NONE -> {
            }
        }
        return out;
    }

    private static void addEach(List<String> out, JsonValue list, String prefix, String suffix) {
        if (list == null || !list.isArray()) {
            return;
        }
        for (int i = 0; i < list.size; i++) {
            JsonValue item = list.get(i);
            JsonValue widget = suffix.isEmpty() ? item : item.get(suffix.substring(1));
            if (widget != null && widget.isObject()) {
                out.add(prefix + i + suffix);
            }
        }
    }

    /** The path of the widget that holds {@code path}, or null for the root. */
    public static String parentPath(String path) {
        if (path.equals("root")) {
            return null;
        }
        if (path.endsWith("/child")) {
            return path.substring(0, path.length() - "/child".length());
        }
        if (path.endsWith("/page")) {
            String tab = path.substring(0, path.length() - "/page".length());
            return tab.substring(0, tab.lastIndexOf("/tabs/"));
        }
        int slash = path.lastIndexOf('/');
        return path.substring(0, path.lastIndexOf('/', slash - 1));
    }

    /** The widget's index in its parent's list (for tab pages, the tab's), or -1 for a single child or the root. */
    public static int indexOf(String path) {
        String p = path.endsWith("/page") ? path.substring(0, path.length() - "/page".length()) : path;
        int slash = p.lastIndexOf('/');
        try {
            return slash < 0 ? -1 : Integer.parseInt(p.substring(slash + 1));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Every widget path, depth first, the root first. */
    public List<String> paths() {
        List<String> out = new ArrayList<>();
        if (exists("root")) {
            walk("root", out);
        }
        return out;
    }

    private void walk(String path, List<String> out) {
        out.add(path);
        for (String c : children(path)) {
            walk(c, out);
        }
    }

    /** What the hierarchy shows: the name, else the text, else nothing. */
    public String caption(String path) {
        JsonValue n = node(path);
        if (n == null) {
            return "";
        }
        String name = n.getString("name", null);
        if (name != null) {
            return name;
        }
        JsonValue text = n.get("text");
        if (text != null && text.isString()) {
            return "\"" + text.asString() + "\"";
        }
        if (text != null && text.isObject() && text.has("key")) {
            return "{" + text.getString("key", "") + "}";
        }
        if (path.endsWith("/page")) {
            JsonValue title = node(path.substring(0, path.length() - "/page".length())).get("title");
            if (title != null && title.isString()) {
                return "tab \"" + title.asString() + "\"";
            }
            if (title != null && title.isObject()) {
                return "tab {" + title.getString("key", "") + "}";
            }
        }
        return "";
    }

    // ---- top level ----

    public JsonValue skin() {
        return file.get("skin");
    }

    /** {@code {"pixel": fontId}}, a skin asset ID, or null (the UI's skin). */
    public void setSkin(JsonValue skin) {
        file.remove("skin");
        if (skin != null) {
            insertAfter(file, "version", "skin", copy(skin));
        }
    }

    public int version() {
        return file.getInt("version", 0);
    }

    // ---- edits ----

    /** Sets a property; a null value removes it. */
    public void set(String path, String key, Object value) {
        JsonValue n = widgetOrTab(path);
        if (value == null) {
            n.remove(key);
            return;
        }
        JsonValue v = toValue(value);
        JsonValue old = n.get(key);
        if (old != null) {
            replace(n, key, v);
        } else {
            put(n, key, v, path);
        }
    }

    public void clear(String path, String key) {
        set(path, key, null);
    }

    /** Sets a {@code cell} property; a null value removes it, and an empty cell is removed. */
    public void setCell(String path, String key, Object value) {
        JsonValue n = widgetOrTab(path);
        JsonValue cell = n.get("cell");
        if (value == null) {
            if (cell != null) {
                cell.remove(key);
                if (cell.child == null) {
                    n.remove("cell");
                }
            }
            return;
        }
        if (cell == null) {
            cell = new JsonValue(JsonValue.ValueType.object);
            put(n, "cell", cell, path);
        }
        if (cell.get(key) != null) {
            replace(cell, key, toValue(value));
        } else {
            cell.addChild(key, toValue(value));
        }
    }

    /** Adds a new widget of {@code type} at the end of {@code parentPath}'s list (or as its child); its path. */
    public String add(String parentPath, String type) {
        return insert(parentPath, -1, newWidget(type, parentPath));
    }

    /** Adds a new widget of {@code type} after {@code siblingPath} in its parent; its path. */
    public String addAfter(String siblingPath, String type) {
        String parent = parentPath(siblingPath);
        if (parent == null) {
            throw new IllegalArgumentException("The root has no siblings; add into it");
        }
        int index = indexOf(siblingPath);
        return insert(parent, index < 0 ? -1 : index + 1, newWidget(type, parent));
    }

    /** Whether a new or moved widget of {@code type} may go into {@code parentPath}. */
    public boolean canAccept(String parentPath, String type) {
        String parentType = type(parentPath);
        if (parentType == null || !UiWidgets.known(parentType) || !UiWidgets.accepts(parentType, type)) {
            return false;
        }
        return UiWidgets.slot(parentType) != UiWidgets.Slot.CHILD || children(parentPath).isEmpty();
    }

    /** Removes a widget (a tab page removes its tab; the root cannot be removed). */
    public void remove(String path) {
        String parent = parentPath(path);
        if (parent == null) {
            throw new IllegalArgumentException("The root cannot be removed");
        }
        JsonValue p = node(parent);
        if (path.endsWith("/child")) {
            p.remove("child");
            return;
        }
        JsonValue list = p.get(listKey(type(parent)));
        list.remove(indexOf(path));
    }

    /** Moves a widget one place up ({@code -1}) or down ({@code +1}) in its parent; its new path. */
    public String shift(String path, int delta) {
        String parent = parentPath(path);
        int index = indexOf(path);
        if (parent == null || index < 0) {
            return path;
        }
        JsonValue list = node(parent).get(listKey(type(parent)));
        int to = index + delta;
        if (to < 0 || to >= list.size) {
            return path;
        }
        JsonValue item = list.remove(index);
        insertAt(list, to, item);
        return replaceIndex(path, to);
    }

    /**
     * Moves a widget into {@code newParent} at {@code index} (-1: the end). A {@code cell} is dropped outside a
     * {@code Table}; an item moved into a {@code Menu} keeps only the keys a menu item has. Returns the new path.
     */
    public String move(String path, String newParent, int index) {
        String type = type(path);
        if (path.equals("root") || newParent.equals(path) || newParent.startsWith(path + "/")) {
            throw new IllegalArgumentException("A widget cannot move into itself");
        }
        String oldParent = parentPath(path);
        boolean sameList = newParent.equals(oldParent) && indexOf(path) >= 0;
        if (!sameList && !canAccept(newParent, type)) {   // before anything changes
            throw new IllegalArgumentException(type(newParent) + " cannot hold a " + type);
        }
        int from = indexOf(path);
        if (sameList) {   // the list entry moves whole (a tab keeps its title)
            JsonValue list = node(oldParent).get(listKey(type(oldParent)));
            int to = index < 0 ? list.size - 1 : index > from ? index - 1 : index;
            to = Math.max(0, Math.min(list.size - 1, to));
            JsonValue item = list.remove(from);
            insertAt(list, to, item);
            return replaceIndex(path, to);
        }
        JsonValue widget = copy(node(path));
        String target = newParent;
        if (oldParent != null && newParent.startsWith(oldParent + "/") && from >= 0) {
            target = shiftedPath(newParent, oldParent, from);
        }
        remove(path);
        return insert(target, index, widget);
    }

    /** A copy of the widget after it, without its name (names are unique); its path. */
    public String duplicate(String path) {
        String parent = parentPath(path);
        if (parent == null || path.endsWith("/child")) {
            throw new IllegalArgumentException("Only widgets in a list can be duplicated");
        }
        JsonValue copy = copy(node(path));
        clearNames(copy);
        if (path.endsWith("/page")) {
            JsonValue tab = copy(node(path.substring(0, path.length() - "/page".length())));
            replace(tab, "page", copy);
            JsonValue list = node(parent).get("tabs");
            insertAt(list, indexOf(path) + 1, tab);
            return parent + "/tabs/" + (indexOf(path) + 1) + "/page";
        }
        return insert(parent, indexOf(path) + 1, copy);
    }

    /** The names used in the file. */
    public Set<String> names() {
        Set<String> out = new HashSet<>();
        for (String p : paths()) {
            String name = node(p).getString("name", null);
            if (name != null) {
                out.add(name);
            }
        }
        return out;
    }

    /** The path of the widget named {@code name}, or null. */
    public String pathOfName(String name) {
        for (String p : paths()) {
            if (name.equals(node(p).getString("name", null))) {
                return p;
            }
        }
        return null;
    }

    // ---- helpers ----

    private JsonValue widgetOrTab(String path) {
        JsonValue n = node(path);
        if (n == null || !n.isObject()) {
            throw new IllegalArgumentException("No widget at " + path);
        }
        return n;
    }

    private JsonValue newWidget(String type, String parentPath) {
        if (!UiWidgets.known(type)) {
            throw new IllegalArgumentException("Unknown widget type " + type);
        }
        JsonValue w = new JsonValue(JsonValue.ValueType.object);
        w.addChild("type", new JsonValue(type));
        switch (type) {
            case "Table", "Stack" -> w.addChild("children", new JsonValue(JsonValue.ValueType.array));
            case "Menu" -> {
                JsonValue items = new JsonValue(JsonValue.ValueType.array);
                JsonValue item = new JsonValue(JsonValue.ValueType.object);
                item.addChild("type", new JsonValue("TextButton"));
                item.addChild("text", new JsonValue("Item"));
                item.addChild("event", new JsonValue("item"));
                items.addChild(item);
                w.addChild("items", items);
            }
            case "Tabs" -> {
                JsonValue tabs = new JsonValue(JsonValue.ValueType.array);
                for (String title : List.of("One", "Two")) {
                    JsonValue tab = new JsonValue(JsonValue.ValueType.object);
                    tab.addChild("title", new JsonValue(title));
                    JsonValue page = new JsonValue(JsonValue.ValueType.object);
                    page.addChild("type", new JsonValue("Table"));
                    page.addChild("children", new JsonValue(JsonValue.ValueType.array));
                    tab.addChild("page", page);
                    tabs.addChild(tab);
                }
                w.addChild("tabs", tabs);
            }
            case "ScrollPane" -> {
                JsonValue child = new JsonValue(JsonValue.ValueType.object);
                child.addChild("type", new JsonValue("Label"));
                child.addChild("text", new JsonValue("Text"));
                child.addChild("wrap", new JsonValue(true));
                w.addChild("child", child);
            }
            case "Label", "CheckBox" -> w.addChild("text", new JsonValue(type.equals("Label") ? "Label" : "Option"));
            case "TextButton" -> {
                w.addChild("text", new JsonValue("Button"));
                if (!"Menu".equals(type(parentPath))) {
                    w.addChild("event", new JsonValue("button"));
                } else {
                    w.addChild("event", new JsonValue("item"));
                }
            }
            case "ProgressBar", "Slider" -> {
                w.addChild("min", new JsonValue(0));
                w.addChild("max", new JsonValue(100));
                w.addChild("value", new JsonValue(50));
            }
            default -> {
            }
        }
        return w;
    }

    /** Puts a widget into the parent's slot; its path. */
    private String insert(String parentPath, int index, JsonValue widget) {
        String parentType = type(parentPath);
        String type = widget.getString("type", null);
        if (parentType == null || !UiWidgets.known(parentType) || !UiWidgets.accepts(parentType, type)) {
            throw new IllegalArgumentException((parentType == null ? "Nothing" : parentType) + " cannot hold a "
                    + type);
        }
        JsonValue parent = node(parentPath);
        if (!"Table".equals(parentType)) {
            widget.remove("cell");
        }
        switch (UiWidgets.slot(parentType)) {
            case CHILD -> {
                if (parent.get("child") != null) {
                    throw new IllegalArgumentException(parentType + " already has a child");
                }
                parent.addChild("child", widget);
                return parentPath + "/child";
            }
            case TABS -> {
                JsonValue tabs = listOf(parent, "tabs");
                JsonValue tab = new JsonValue(JsonValue.ValueType.object);
                tab.addChild("title", new JsonValue("Tab " + (tabs.size + 1)));
                tab.addChild("page", widget);
                int at = index < 0 || index > tabs.size ? tabs.size : index;
                insertAt(tabs, at, tab);
                return parentPath + "/tabs/" + at + "/page";
            }
            case ITEMS -> {
                for (JsonValue k = widget.child; k != null; ) {
                    JsonValue next = k.next;
                    if (!k.name.equals("type") && !UiWidgets.MENU_ITEM_KEYS.contains(k.name)) {
                        widget.remove(k.name);
                    }
                    k = next;
                }
                JsonValue items = listOf(parent, "items");
                int at = index < 0 || index > items.size ? items.size : index;
                insertAt(items, at, widget);
                return parentPath + "/items/" + at;
            }
            case CHILDREN -> {
                JsonValue children = listOf(parent, "children");
                int at = index < 0 || index > children.size ? children.size : index;
                insertAt(children, at, widget);
                return parentPath + "/children/" + at;
            }
            default -> throw new IllegalStateException(parentType);
        }
    }

    private static JsonValue listOf(JsonValue parent, String key) {
        JsonValue list = parent.get(key);
        if (list == null) {
            list = new JsonValue(JsonValue.ValueType.array);
            parent.addChild(key, list);
        }
        return list;
    }

    private static String listKey(String type) {
        return switch (UiWidgets.slot(type)) {
            case CHILDREN -> "children";
            case ITEMS -> "items";
            case TABS -> "tabs";
            default -> throw new IllegalArgumentException(type + " has no list of widgets");
        };
    }

    /** {@code path} with its last list index (the tab's for a page) set to {@code index}. */
    private static String replaceIndex(String path, int index) {
        boolean page = path.endsWith("/page");
        String p = page ? path.substring(0, path.length() - "/page".length()) : path;
        return p.substring(0, p.lastIndexOf('/') + 1) + index + (page ? "/page" : "");
    }

    /** A path inside {@code oldParent}'s list after the entry at {@code removed} is taken out. */
    private static String shiftedPath(String path, String oldParent, int removed) {
        String rest = path.substring(oldParent.length() + 1);   // children/3/... or tabs/3/page/...
        String[] parts = rest.split("/", 3);
        if (parts.length < 2) {
            return path;
        }
        int i;
        try {
            i = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return path;
        }
        if (i > removed) {
            i--;
        }
        return oldParent + "/" + parts[0] + "/" + i + (parts.length > 2 ? "/" + parts[2] : "");
    }

    private static void clearNames(JsonValue w) {
        if (w == null) {
            return;
        }
        if (w.isObject()) {
            w.remove("name");
        }
        for (JsonValue c = w.child; c != null; c = c.next) {
            if (c.isObject() || c.isArray()) {
                clearNames(c);
            }
        }
    }

    /** Keeps common keys first: a new key goes before the widget's list or child, else at the end. */
    private static void put(JsonValue n, String key, JsonValue v, String path) {
        for (String before : List.of("children", "items", "tabs", "child", "page", "cell")) {
            if (!key.equals(before) && n.has(before) && order(key) < order(before)) {
                insertBefore(n, before, key, v);
                return;
            }
        }
        n.addChild(key, v);
    }

    private static int order(String key) {
        return switch (key) {
            case "cell" -> 1;
            case "children", "items", "tabs", "child", "page" -> 2;
            default -> 0;
        };
    }

    private static void insertBefore(JsonValue parent, String beforeKey, String key, JsonValue v) {
        v.name = key;
        JsonValue before = parent.get(beforeKey);
        v.parent = parent;
        v.prev = before.prev;
        v.next = before;
        if (before.prev != null) {
            before.prev.next = v;
        } else {
            parent.child = v;
        }
        before.prev = v;
        parent.size++;
    }

    private static void insertAfter(JsonValue parent, String afterKey, String key, JsonValue v) {
        JsonValue after = parent.get(afterKey);
        if (after == null || after.next == null) {
            if (after == null && parent.child != null) {
                insertBefore(parent, parent.child.name, key, v);
            } else {
                parent.addChild(key, v);
            }
            return;
        }
        insertBefore(parent, after.next.name, key, v);
    }

    private static void insertAt(JsonValue list, int index, JsonValue item) {
        item.name = null;
        if (index >= list.size) {
            list.addChild(item);
            return;
        }
        JsonValue before = list.get(index);
        item.parent = list;
        item.prev = before.prev;
        item.next = before;
        if (before.prev != null) {
            before.prev.next = item;
        } else {
            list.child = item;
        }
        before.prev = item;
        list.size++;
    }

    private static void replace(JsonValue parent, String key, JsonValue v) {
        JsonValue old = parent.get(key);
        v.name = key;
        v.parent = parent;
        v.prev = old.prev;
        v.next = old.next;
        if (old.prev != null) {
            old.prev.next = v;
        } else {
            parent.child = v;
        }
        if (old.next != null) {
            old.next.prev = v;
        }
    }

    static JsonValue copy(JsonValue v) {
        JsonValue out = new JsonReader().parse("{\"v\":" + write(v, 0, Integer.MAX_VALUE) + "}").get("v");
        out.parent = null;
        out.name = null;
        out.next = null;
        out.prev = null;
        return out;
    }

    private static JsonValue toValue(Object value) {
        if (value instanceof JsonValue j) {
            return copy(j);
        }
        if (value instanceof String s) {
            return new JsonValue(s);
        }
        if (value instanceof Boolean b) {
            return new JsonValue(b);
        }
        if (value instanceof Integer || value instanceof Long) {
            return new JsonValue(((Number) value).longValue());
        }
        if (value instanceof Number n) {
            double d = n.doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e12) {
                return new JsonValue((long) d);
            }
            return new JsonValue(Double.parseDouble(Float.toString(n.floatValue())));
        }
        throw new IllegalArgumentException("Unsupported value " + value);
    }

    // ---- writing ----

    /** The file's text: two-space indent; a value that fits on one line and holds no widgets is written on one. */
    public String toJson() {
        return write(file, 0, LINE) + "\n";
    }

    private static String write(JsonValue v, int indent, int width) {
        if (v.isObject() || v.isArray()) {
            String inline = inline(v);
            if (inline.length() + indent <= width && !holdsWidgets(v)) {
                return inline;
            }
            StringBuilder b = new StringBuilder(v.isObject() ? "{" : "[");
            String pad = "  ".repeat(indent / 2 + 1);
            boolean first = true;
            for (JsonValue c = v.child; c != null; c = c.next) {
                b.append(first ? "\n" : ",\n").append(pad);
                first = false;
                if (v.isObject()) {
                    b.append(quote(c.name)).append(": ");
                }
                b.append(write(c, indent + 2, width));
            }
            return b.append(first ? "" : "\n" + "  ".repeat(indent / 2)).append(v.isObject() ? "}" : "]").toString();
        }
        return scalar(v);
    }

    private static boolean holdsWidgets(JsonValue v) {
        if (v.isObject()) {
            for (String k : List.of("root", "children", "items", "tabs", "child", "page")) {
                JsonValue c = v.get(k);
                if (c != null && (c.isObject() || c.isArray() && c.size > 0)) {
                    return true;
                }
            }
        } else if (v.isArray()) {
            for (JsonValue c = v.child; c != null; c = c.next) {
                if (c.isObject() && (c.has("type") || c.has("page"))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String inline(JsonValue v) {
        StringBuilder b = new StringBuilder(v.isObject() ? "{" : "[");
        for (JsonValue c = v.child; c != null; c = c.next) {
            if (c != v.child) {
                b.append(", ");
            }
            if (v.isObject()) {
                b.append(quote(c.name)).append(": ");
            }
            b.append(c.isObject() || c.isArray() ? inline(c) : scalar(c));
        }
        return b.append(v.isObject() ? "}" : "]").toString();
    }

    private static String scalar(JsonValue v) {
        return switch (v.type()) {
            case stringValue -> quote(v.asString());
            case booleanValue -> Boolean.toString(v.asBoolean());
            case longValue -> Long.toString(v.asLong());
            case doubleValue -> number(v.asDouble());
            case nullValue -> "null";
            default -> throw new IllegalStateException(v.type().toString());
        };
    }

    static String number(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e12) {
            return Long.toString((long) d);
        }
        String f = Float.toString((float) d);
        return f.contains("E") ? Double.toString(d) : f;
    }

    static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
                }
            }
        }
        return b.append('"').toString();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof UiLayoutDocument d && d.toJson().equals(toJson());
    }

    @Override
    public int hashCode() {
        return Objects.hash(toJson());
    }
}
