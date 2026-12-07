package dev.ember2d.editor.io;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A small JSON tree for Tiled's JSON files (F-056): keys keep their order and numbers keep their text, so a file is
 * written back with the same values ({@code 1} stays {@code 1}, not {@code 1.0}). Written with one-space indentation
 * and number arrays on one line, as Tiled writes them.
 */
public final class JsonTree {

    public enum Type { OBJECT, ARRAY, STRING, NUMBER, BOOLEAN, NULL }

    /** A value. Objects use {@link #fields}, arrays {@link #items}, the rest {@link #text} (unescaped string). */
    public static final class Node {
        public final Type type;
        public String text;
        public final LinkedHashMap<String, Node> fields;
        public final List<Node> items;
        /** Editor data attached to this value (a tile layer's grid); shared, not copied, by {@link #copy}. */
        public Object userData;
        /**
         * For objects and arrays read by {@link #parse}: whether the value was written on one line (F-058 keeps a
         * file's layout); null for values built in code. {@link #write} ignores it.
         */
        public Boolean inline;

        private Node(Type type, String text) {
            this.type = type;
            this.text = text;
            this.fields = type == Type.OBJECT ? new LinkedHashMap<>() : null;
            this.items = type == Type.ARRAY ? new ArrayList<>() : null;
        }

        public static Node object() {
            return new Node(Type.OBJECT, null);
        }

        public static Node array() {
            return new Node(Type.ARRAY, null);
        }

        public static Node string(String s) {
            return new Node(Type.STRING, s);
        }

        public static Node number(String literal) {
            return new Node(Type.NUMBER, literal);
        }

        public static Node number(long n) {
            return new Node(Type.NUMBER, Long.toString(n));
        }

        public static Node bool(boolean b) {
            return new Node(Type.BOOLEAN, Boolean.toString(b));
        }

        public Node get(String key) {
            return fields == null ? null : fields.get(key);
        }

        public String string(String key, String fallback) {
            Node n = get(key);
            return n == null || n.text == null ? fallback : n.text;
        }

        public double number(String key, double fallback) {
            Node n = get(key);
            if (n == null || n.type != Type.NUMBER) {
                return fallback;
            }
            return Double.parseDouble(n.text);
        }

        public boolean bool(String key, boolean fallback) {
            Node n = get(key);
            return n == null || n.type != Type.BOOLEAN ? fallback : Boolean.parseBoolean(n.text);
        }

        /** Sets or (value null) removes a field; a new field goes last. */
        public void put(String key, Node value) {
            if (value == null) {
                fields.remove(key);
            } else {
                fields.put(key, value);
            }
        }

        public Node copy() {
            Node n = new Node(type, text);
            n.userData = userData;
            n.inline = inline;
            if (fields != null) {
                for (Map.Entry<String, Node> e : fields.entrySet()) {
                    n.fields.put(e.getKey(), e.getValue().copy());
                }
            }
            if (items != null) {
                for (Node item : items) {
                    n.items.add(item.copy());
                }
            }
            return n;
        }

        /** Equal values: the same keys in the same order, numbers equal as numbers. */
        public boolean sameAs(Node o) {
            if (o == null || type != o.type) {
                return false;
            }
            switch (type) {
                case OBJECT -> {
                    if (fields.size() != o.fields.size()) {
                        return false;
                    }
                    var a = fields.entrySet().iterator();
                    var b = o.fields.entrySet().iterator();
                    while (a.hasNext()) {
                        var ea = a.next();
                        var eb = b.next();
                        if (!ea.getKey().equals(eb.getKey()) || !ea.getValue().sameAs(eb.getValue())) {
                            return false;
                        }
                    }
                    return true;
                }
                case ARRAY -> {
                    if (items.size() != o.items.size()) {
                        return false;
                    }
                    for (int i = 0; i < items.size(); i++) {
                        if (!items.get(i).sameAs(o.items.get(i))) {
                            return false;
                        }
                    }
                    return true;
                }
                case NUMBER -> {
                    return new BigDecimal(text).compareTo(new BigDecimal(o.text)) == 0;
                }
                default -> {
                    return java.util.Objects.equals(text, o.text);
                }
            }
        }
    }

    private JsonTree() {
    }

    public static Node parse(String text, String source) throws IOException {
        Parser p = new Parser(text, source);
        p.skipSpace();
        Node n = p.value();
        p.skipSpace();
        if (p.pos < text.length()) {
            throw p.error("unexpected text after the value");
        }
        return n;
    }

    public static String write(Node root) {
        StringBuilder sb = new StringBuilder();
        write(root, 0, sb);
        return sb.append('\n').toString();
    }

    private static void write(Node n, int depth, StringBuilder sb) {
        switch (n.type) {
            case OBJECT -> {
                if (n.fields.isEmpty()) {
                    sb.append("{}");
                    return;
                }
                sb.append('{');
                boolean first = true;
                for (Map.Entry<String, Node> e : n.fields.entrySet()) {
                    sb.append(first ? "\n" : ",\n").append(" ".repeat(depth + 1));
                    first = false;
                    quote(e.getKey(), sb);
                    sb.append(": ");
                    write(e.getValue(), depth + 1, sb);
                }
                sb.append('\n').append(" ".repeat(depth)).append('}');
            }
            case ARRAY -> {
                if (n.items.isEmpty()) {
                    sb.append("[]");
                    return;
                }
                boolean flat = true;
                for (Node item : n.items) {
                    if (item.type == Type.OBJECT || item.type == Type.ARRAY) {
                        flat = false;
                        break;
                    }
                }
                sb.append('[');
                for (int i = 0; i < n.items.size(); i++) {
                    if (flat) {
                        sb.append(i == 0 ? "" : ", ");
                    } else {
                        sb.append(i == 0 ? "\n" : ",\n").append(" ".repeat(depth + 1));
                    }
                    write(n.items.get(i), depth + 1, sb);
                }
                if (!flat) {
                    sb.append('\n').append(" ".repeat(depth));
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
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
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

    private static final class Parser {
        private final String s;
        private final String source;
        private int pos;

        Parser(String s, String source) {
            this.s = s;
            this.source = source;
        }

        IOException error(String message) {
            int line = 1;
            for (int i = 0; i < Math.min(pos, s.length()); i++) {
                if (s.charAt(i) == '\n') {
                    line++;
                }
            }
            return new IOException(source + ", line " + line + ": " + message);
        }

        void skipSpace() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) {
                pos++;
            }
        }

        Node value() throws IOException {
            if (pos >= s.length()) {
                throw error("unexpected end of file");
            }
            char c = s.charAt(pos);
            if (c == '{') {
                int open = pos;
                pos++;
                Node o = Node.object();
                skipSpace();
                if (peek() == '}') {
                    pos++;
                    o.inline = oneLine(open);
                    return o;
                }
                while (true) {
                    skipSpace();
                    if (peek() != '"') {
                        throw error("expected a key");
                    }
                    String key = string();
                    skipSpace();
                    expect(':');
                    skipSpace();
                    o.fields.put(key, value());
                    skipSpace();
                    if (peek() == ',') {
                        pos++;
                    } else {
                        expect('}');
                        o.inline = oneLine(open);
                        return o;
                    }
                }
            }
            if (c == '[') {
                int open = pos;
                pos++;
                Node a = Node.array();
                skipSpace();
                if (peek() == ']') {
                    pos++;
                    a.inline = oneLine(open);
                    return a;
                }
                while (true) {
                    skipSpace();
                    a.items.add(value());
                    skipSpace();
                    if (peek() == ',') {
                        pos++;
                    } else {
                        expect(']');
                        a.inline = oneLine(open);
                        return a;
                    }
                }
            }
            if (c == '"') {
                return Node.string(string());
            }
            if (s.startsWith("true", pos)) {
                pos += 4;
                return Node.bool(true);
            }
            if (s.startsWith("false", pos)) {
                pos += 5;
                return Node.bool(false);
            }
            if (s.startsWith("null", pos)) {
                pos += 4;
                return new Node(Type.NULL, "null");
            }
            int start = pos;
            while (pos < s.length() && "+-0123456789.eE".indexOf(s.charAt(pos)) >= 0) {
                pos++;
            }
            if (start == pos) {
                throw error("unexpected character '" + c + "'");
            }
            String literal = s.substring(start, pos);
            try {
                new BigDecimal(literal);
            } catch (NumberFormatException e) {
                throw error("bad number " + literal);
            }
            return Node.number(literal);
        }

        /** Whether the text from {@code open} to the current position has no line break. */
        private boolean oneLine(int open) {
            int nl = s.indexOf('\n', open);
            return nl < 0 || nl >= pos;
        }

        private char peek() {
            return pos < s.length() ? s.charAt(pos) : '\0';
        }

        private void expect(char c) throws IOException {
            if (peek() != c) {
                throw error("expected '" + c + "'");
            }
            pos++;
        }

        private String string() throws IOException {
            pos++;   // opening quote
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (pos >= s.length()) {
                    throw error("unterminated string");
                }
                char c = s.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                char e = s.charAt(pos++);
                switch (e) {
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'u' -> {
                        sb.append((char) Integer.parseInt(s.substring(pos, pos + 4), 16));
                        pos += 4;
                    }
                    default -> sb.append(e);
                }
            }
        }
    }
}
