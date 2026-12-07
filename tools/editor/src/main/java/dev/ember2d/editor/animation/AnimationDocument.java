package dev.ember2d.editor.animation;

import dev.ember2d.editor.io.JsonTree;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A {@code *.clips.json} or {@code *.asm.json} file for the Animation tab (F-058). Immutable: every edit returns a new
 * document. Lossless: the file is held as a {@link JsonTree}, so key order, unknown keys and number spelling survive,
 * and it is written back in the file's own layout (indent, line endings, objects and arrays on one line or several), so
 * an unchanged file writes the same bytes. Values added by the editor follow the layout of their neighbours.
 */
public abstract sealed class AnimationDocument permits ClipsDocument, AsmDocument {

    /** How the file is laid out. */
    record Layout(String indent, String newline, String end, boolean flatArraysInline) {

        static final Layout DEFAULT = new Layout(" ", "\n", "\n", true);

        static Layout of(String text, JsonTree.Node root) {
            int nl = text.indexOf('\n');
            String newline = nl > 0 && text.charAt(nl - 1) == '\r' ? "\r\n" : "\n";
            String indent = " ";
            if (nl >= 0) {
                int i = nl + 1;
                int start = i;
                while (i < text.length() && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) {
                    i++;
                }
                if (i > start) {
                    indent = text.substring(start, i);
                }
            }
            String end = text.substring(text.stripTrailing().length()).replace("\r\n", "\n");
            Boolean flat = firstFlatArray(root);
            return new Layout(indent, newline, end, flat == null || flat);
        }

        private static Boolean firstFlatArray(JsonTree.Node n) {
            if (n.type == JsonTree.Type.ARRAY && !n.items.isEmpty() && flat(n)) {
                return n.inline;
            }
            Iterable<JsonTree.Node> children = n.type == JsonTree.Type.OBJECT ? n.fields.values()
                    : n.type == JsonTree.Type.ARRAY ? n.items : List.of();
            for (JsonTree.Node c : children) {
                Boolean b = firstFlatArray(c);
                if (b != null) {
                    return b;
                }
            }
            return null;
        }
    }

    final JsonTree.Node root;
    final Layout layout;
    final String source;

    AnimationDocument(JsonTree.Node root, Layout layout, String source) {
        this.root = root;
        this.layout = layout;
        this.source = source;
    }

    static JsonTree.Node parseRoot(String text, String source, String what) throws IOException {
        JsonTree.Node root = JsonTree.parse(text, source);
        if (root.type != JsonTree.Type.OBJECT) {
            throw new IOException(source + ": " + what + " must be a JSON object");
        }
        return root;
    }

    /** The file name, for messages. */
    public String source() {
        return source;
    }

    /** The {@code version} field, or 0. */
    public int version() {
        return (int) root.number("version", 0);
    }

    // ------------------------------------------------------------------ writing

    /** The file's text, in its own layout. */
    public String toJson() {
        StringBuilder sb = new StringBuilder();
        write(root, 0, false, null, sb);
        sb.append(layout.end());
        String text = sb.toString();
        return "\r\n".equals(layout.newline()) ? text.replace("\n", "\r\n") : text;
    }

    /** Whether two documents hold the same values (key order included). */
    public boolean sameAs(AnimationDocument other) {
        return other != null && other.getClass() == getClass() && root.sameAs(other.root);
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

    private static boolean flat(JsonTree.Node array) {
        for (JsonTree.Node item : array.items) {
            if (item.type == JsonTree.Type.OBJECT || item.type == JsonTree.Type.ARRAY) {
                return false;
            }
        }
        return true;
    }

    /** Whether to write a container on one line: forced inside a one-line parent, else its own, else a neighbour's. */
    private boolean oneLine(JsonTree.Node n, boolean forced, Boolean neighbour) {
        if (forced || n.fields != null && n.fields.isEmpty() || n.items != null && n.items.isEmpty()) {
            return true;
        }
        if (n.inline != null) {
            return n.inline;
        }
        if (neighbour != null) {
            return neighbour;
        }
        return n.type == JsonTree.Type.ARRAY && flat(n) && layout.flatArraysInline();
    }

    /** The layout of the first sibling of the same kind that was read from the file, or null. */
    private static Boolean neighbour(Iterable<JsonTree.Node> siblings, JsonTree.Node n) {
        for (JsonTree.Node s : siblings) {
            if (s != n && s.type == n.type && s.inline != null
                    && (n.type != JsonTree.Type.ARRAY || flat(s) == flat(n))) {
                return s.inline;
            }
        }
        return null;
    }

    private void write(JsonTree.Node n, int depth, boolean forced, Boolean neighbour, StringBuilder sb) {
        switch (n.type) {
            case OBJECT -> {
                boolean line = oneLine(n, forced, neighbour);
                if (n.fields.isEmpty()) {
                    sb.append("{}");
                    return;
                }
                sb.append('{');
                boolean first = true;
                for (Map.Entry<String, JsonTree.Node> e : n.fields.entrySet()) {
                    if (line) {
                        sb.append(first ? "" : ", ");
                    } else {
                        sb.append(first ? "\n" : ",\n").append(layout.indent().repeat(depth + 1));
                    }
                    first = false;
                    quote(e.getKey(), sb);
                    sb.append(": ");
                    JsonTree.Node v = e.getValue();
                    write(v, depth + 1, line, v.inline == null ? neighbour(n.fields.values(), v) : null, sb);
                }
                if (!line) {
                    sb.append('\n').append(layout.indent().repeat(depth));
                }
                sb.append('}');
            }
            case ARRAY -> {
                boolean line = oneLine(n, forced, neighbour);
                if (n.items.isEmpty()) {
                    sb.append("[]");
                    return;
                }
                sb.append('[');
                for (int i = 0; i < n.items.size(); i++) {
                    if (line) {
                        sb.append(i == 0 ? "" : ", ");
                    } else {
                        sb.append(i == 0 ? "\n" : ",\n").append(layout.indent().repeat(depth + 1));
                    }
                    JsonTree.Node v = n.items.get(i);
                    write(v, depth + 1, line, v.inline == null ? neighbour(n.items, v) : null, sb);
                }
                if (!line) {
                    sb.append('\n').append(layout.indent().repeat(depth));
                }
                sb.append(']');
            }
            case STRING -> quote(n.text, sb);
            default -> sb.append(n.text);
        }
    }

    private static void quote(String s, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }

    // ------------------------------------------------------------------ helpers for subclasses

    /** A number as the file would spell it: whole numbers without a decimal point. */
    static String format(float v) {
        if (v == (long) v) {
            return Long.toString((long) v);
        }
        String s = Float.toString(v);
        return s.contains("E") ? new BigDecimal(Float.toString(v)).stripTrailingZeros().toPlainString() : s;
    }

    static String string(JsonTree.Node o, String key) {
        JsonTree.Node n = o == null ? null : o.get(key);
        return n != null && n.type == JsonTree.Type.STRING ? n.text : null;
    }

    static float number(JsonTree.Node o, String key) {
        JsonTree.Node n = o == null ? null : o.get(key);
        if (n == null || n.type != JsonTree.Type.NUMBER) {
            return Float.NaN;
        }
        try {
            return Float.parseFloat(n.text);
        } catch (NumberFormatException e) {
            return Float.NaN;
        }
    }

    static int integer(JsonTree.Node o, String key) {
        float f = number(o, key);
        return Float.isNaN(f) ? -1 : (int) f;
    }

    /** Sets a string field (null removes it); unchanged values keep their node. */
    static void putString(JsonTree.Node o, String key, String value) {
        if (value == null) {
            o.put(key, null);
        } else if (!value.equals(string(o, key))) {
            o.put(key, JsonTree.Node.string(value));
        }
    }

    /** Sets a number field (NaN removes it); an equal number keeps its spelling. */
    static void putNumber(JsonTree.Node o, String key, float value) {
        if (Float.isNaN(value)) {
            o.put(key, null);
        } else if (Float.compare(value, number(o, key)) != 0) {
            o.put(key, JsonTree.Node.number(format(value)));
        }
    }

    /** Sets a whole-number field (negative removes it). */
    static void putInt(JsonTree.Node o, String key, int value) {
        putNumber(o, key, value < 0 ? Float.NaN : value);
    }

    /** Replaces a field's value keeping the key's position, or appends it. */
    static JsonTree.Node renamed(JsonTree.Node o, String from, String to) {
        JsonTree.Node out = JsonTree.Node.object();
        out.inline = o.inline;
        for (Map.Entry<String, JsonTree.Node> e : o.fields.entrySet()) {
            out.put(e.getKey().equals(from) ? to : e.getKey(), e.getValue());
        }
        return out;
    }

    /** The object with {@code key} moved to {@code index} (clamped). */
    static JsonTree.Node moved(JsonTree.Node o, String key, int index) {
        JsonTree.Node value = o.get(key);
        if (value == null) {
            return o;
        }
        LinkedHashMap<String, JsonTree.Node> rest = new LinkedHashMap<>(o.fields);
        rest.remove(key);
        int at = Math.max(0, Math.min(index, rest.size()));
        JsonTree.Node out = JsonTree.Node.object();
        out.inline = o.inline;
        int i = 0;
        for (Map.Entry<String, JsonTree.Node> e : rest.entrySet()) {
            if (i++ == at) {
                out.put(key, value);
            }
            out.put(e.getKey(), e.getValue());
        }
        if (out.get(key) == null) {
            out.put(key, value);
        }
        return out;
    }

    /** The object with {@code key} inserted right after {@code after} (or last). */
    static JsonTree.Node insertedAfter(JsonTree.Node o, String after, String key, JsonTree.Node value) {
        JsonTree.Node out = JsonTree.Node.object();
        out.inline = o.inline;
        for (Map.Entry<String, JsonTree.Node> e : o.fields.entrySet()) {
            out.put(e.getKey(), e.getValue());
            if (e.getKey().equals(after)) {
                out.put(key, value);
            }
        }
        if (out.get(key) == null) {
            out.put(key, value);
        }
        return out;
    }

    /** A name the file does not use yet: {@code base}, {@code base_2}, {@code base_3}... */
    static String unique(Iterable<String> used, String base) {
        java.util.Set<String> set = new java.util.HashSet<>();
        used.forEach(set::add);
        if (!set.contains(base)) {
            return base;
        }
        for (int i = 2; ; i++) {
            if (!set.contains(base + "_" + i)) {
                return base + "_" + i;
            }
        }
    }
}
