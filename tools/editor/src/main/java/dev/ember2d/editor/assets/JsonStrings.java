package dev.ember2d.editor.assets;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Replaces string values in JSON text by their path (F-055) and keeps every other byte: indentation, key order, number
 * text, line endings. A path is a list of object keys and array indexes written {@code #n}. Plain JSON only (no
 * comments or unquoted keys); anything else is an {@link IOException}.
 */
final class JsonStrings {

    private final String text;
    private int pos;
    private final Map<List<String>, String> wanted;
    private final TreeMap<Integer, int[]> spans = new TreeMap<>();   // start -> {end, unused}
    private final TreeMap<Integer, String> values = new TreeMap<>();
    private final List<List<String>> found = new ArrayList<>();

    private JsonStrings(String text, Map<List<String>, String> wanted) {
        this.text = text;
        this.wanted = wanted;
    }

    /**
     * The text with the string at each path replaced by its new value.
     *
     * @throws IOException when the text is not plain JSON, or a path is missing or not a string
     */
    static String replace(String text, Map<List<String>, String> replacements) throws IOException {
        JsonStrings s = new JsonStrings(text, replacements);
        s.skipSpace();
        s.value(new ArrayList<>());
        s.skipSpace();
        if (s.pos != text.length()) {
            throw s.error("text after the JSON value");
        }
        for (List<String> path : replacements.keySet()) {
            if (!s.found.contains(path)) {
                throw new IOException("No string at " + String.join(".", path));
            }
        }
        StringBuilder out = new StringBuilder(text.length() + 64);
        int at = 0;
        for (Map.Entry<Integer, int[]> span : s.spans.entrySet()) {
            out.append(text, at, span.getKey());
            out.append('"').append(escape(s.values.get(span.getKey()))).append('"');
            at = span.getValue()[0];
        }
        out.append(text, at, text.length());
        return out.toString();
    }

    /** The JSON string escape of {@code s}, without quotes. */
    static String escape(String s) {
        StringBuilder b = new StringBuilder(s.length() + 8);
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
        return b.toString();
    }

    private void value(List<String> path) throws IOException {
        if (pos >= text.length()) {
            throw error("unexpected end");
        }
        char c = text.charAt(pos);
        if (c == '{') {
            pos++;
            skipSpace();
            if (peek() == '}') {
                pos++;
                return;
            }
            while (true) {
                skipSpace();
                if (peek() != '"') {
                    throw error("expected a quoted key");
                }
                String key = string();
                skipSpace();
                expect(':');
                skipSpace();
                path.add(key);
                value(path);
                path.remove(path.size() - 1);
                skipSpace();
                if (peek() == ',') {
                    pos++;
                } else {
                    expect('}');
                    return;
                }
            }
        } else if (c == '[') {
            pos++;
            skipSpace();
            if (peek() == ']') {
                pos++;
                return;
            }
            for (int i = 0; ; i++) {
                skipSpace();
                path.add("#" + i);
                value(path);
                path.remove(path.size() - 1);
                skipSpace();
                if (peek() == ',') {
                    pos++;
                } else {
                    expect(']');
                    return;
                }
            }
        } else if (c == '"') {
            int start = pos;
            string();
            String replacement = wanted.get(path);
            if (replacement != null) {
                spans.put(start, new int[] {pos, 0});
                values.put(start, replacement);
                found.add(List.copyOf(path));
            }
        } else {
            int start = pos;
            while (pos < text.length() && "-+.eE0123456789truefalsn".indexOf(text.charAt(pos)) >= 0) {
                pos++;
            }
            if (pos == start) {
                throw error("unexpected '" + c + "'");
            }
        }
    }

    private String string() throws IOException {
        expect('"');
        StringBuilder b = new StringBuilder();
        while (pos < text.length()) {
            char c = text.charAt(pos++);
            if (c == '"') {
                return b.toString();
            }
            if (c == '\\') {
                if (pos >= text.length()) {
                    break;
                }
                char e = text.charAt(pos++);
                switch (e) {
                    case 'n' -> b.append('\n');
                    case 't' -> b.append('\t');
                    case 'r' -> b.append('\r');
                    case 'b' -> b.append('\b');
                    case 'f' -> b.append('\f');
                    case 'u' -> {
                        if (pos + 4 > text.length()) {
                            throw error("bad \\u escape");
                        }
                        b.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                        pos += 4;
                    }
                    default -> b.append(e);
                }
            } else {
                b.append(c);
            }
        }
        throw error("unterminated string");
    }

    private char peek() {
        return pos < text.length() ? text.charAt(pos) : '\0';
    }

    private void expect(char c) throws IOException {
        if (peek() != c) {
            throw error("expected '" + c + "'");
        }
        pos++;
    }

    private void skipSpace() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
            pos++;
        }
    }

    private IOException error(String what) {
        int line = 1;
        for (int i = 0; i < Math.min(pos, text.length()); i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return new IOException("Not plain JSON (line " + line + "): " + what);
    }
}
