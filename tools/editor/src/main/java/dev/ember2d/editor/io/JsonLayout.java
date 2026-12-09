package dev.ember2d.editor.io;

import java.util.List;
import java.util.Map;

/**
 * A JSON file's own layout (F-058, shared with F-063): its indent, line endings, the text after the value, and whether
 * values were written on one line or several. {@link #write} writes a {@link JsonTree} back in that layout, so an
 * unchanged file gives the same bytes; values added by the editor follow the layout of their neighbours.
 *
 * @param indent one level of indentation
 * @param newline {@code "\n"} or {@code "\r\n"}
 * @param end the text after the root value (usually one newline)
 * @param flatArraysInline whether arrays of plain values go on one line when the file gives no example
 */
public record JsonLayout(String indent, String newline, String end, boolean flatArraysInline) {

    /** One-space indent, LF, flat arrays on one line. */
    public static final JsonLayout DEFAULT = new JsonLayout(" ", "\n", "\n", true);

    public static JsonLayout of(String text, JsonTree.Node root) {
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
        return new JsonLayout(indent, newline, end, flat == null || flat);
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

    /** The tree's text in this layout. */
    public String write(JsonTree.Node root) {
        StringBuilder sb = new StringBuilder();
        write(root, 0, false, null, sb);
        sb.append(end);
        String text = sb.toString();
        return "\r\n".equals(newline) ? text.replace("\n", "\r\n") : text;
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
        return n.type == JsonTree.Type.ARRAY && flat(n) && flatArraysInline;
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
                        sb.append(first ? "\n" : ",\n").append(indent.repeat(depth + 1));
                    }
                    first = false;
                    quote(e.getKey(), sb);
                    sb.append(": ");
                    JsonTree.Node v = e.getValue();
                    write(v, depth + 1, line, v.inline == null ? neighbour(n.fields.values(), v) : null, sb);
                }
                if (!line) {
                    sb.append('\n').append(indent.repeat(depth));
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
                        sb.append(i == 0 ? "\n" : ",\n").append(indent.repeat(depth + 1));
                    }
                    JsonTree.Node v = n.items.get(i);
                    write(v, depth + 1, line, v.inline == null ? neighbour(n.items, v) : null, sb);
                }
                if (!line) {
                    sb.append('\n').append(indent.repeat(depth));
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
}
