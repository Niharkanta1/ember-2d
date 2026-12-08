package dev.ember2d.editor.play;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.io.Reader;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The editor link's wire format (F-051): one JSON object per line, UTF-8, with a {@code type} and, for requests and
 * their answers, an {@code id}. This class is written twice, here and in the dev tools
 * ({@code dev.ember2d.devtools.internal}), so neither module depends on the other; both copies are tested against the
 * same sample lines.
 */
public final class LinkProtocol {

    /** The protocol version both ends send and expect in {@code hello}. */
    static final int VERSION = 1;
    /** The longest accepted line, in characters (1 MiB). */
    static final int MAX_LINE = 1 << 20;
    /** The environment variable the editor sets for a game it starts: {@code <port>:<token>}. */
    public static final String ENVIRONMENT = "EMBER_EDITOR_LINK";
    static final Set<String> TYPES = Set.of("hello", "pause", "resume", "step", "timeScale", "entities", "inspect",
            "subscribe", "ok", "components", "error", "systems");

    private LinkProtocol() {
    }

    /**
     * One line, without the newline. Field values may be null, strings, booleans, numbers, enums, {@code float[]},
     * maps with string keys, collections and {@link JsonValue} trees.
     *
     * @param id the request id, or 0 for none
     * @throws IllegalArgumentException for an unknown type or an unsupported value
     */
    static String encode(String type, int id, Map<String, ?> fields) {
        requireType(type);
        StringBuilder out = new StringBuilder(64).append("{\"type\":");
        string(out, type);
        if (id != 0) {
            out.append(",\"id\":").append(id);
        }
        for (Map.Entry<String, ?> e : fields.entrySet()) {
            if (e.getKey().equals("type") || e.getKey().equals("id")) {
                throw new IllegalArgumentException("Field name is reserved: " + e.getKey());
            }
            out.append(',');
            string(out, e.getKey());
            out.append(':');
            value(out, e.getValue());
        }
        return out.append('}').toString();
    }

    /**
     * Reads one line.
     *
     * @throws IllegalArgumentException if the line is too long, not a JSON object, or has no known type
     */
    static LinkMessage decode(String line) {
        Objects.requireNonNull(line, "line");
        if (line.length() > MAX_LINE) {
            throw new IllegalArgumentException("Line longer than " + MAX_LINE + " characters");
        }
        JsonValue body;
        try {
            body = new JsonReader().parse(line);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Not JSON: " + e.getMessage(), e);
        }
        if (body == null || !body.isObject()) {
            throw new IllegalArgumentException("Not a JSON object");
        }
        JsonValue type = body.get("type");
        if (type == null || !type.isString()) {
            throw new IllegalArgumentException("Message has no type");
        }
        requireType(type.asString());
        JsonValue id = body.get("id");
        if (id != null && !(id.isLong() || id.isDouble())) {
            throw new IllegalArgumentException("Message id is not a number");
        }
        return new LinkMessage(type.asString(), id == null ? 0 : id.asInt(), body);
    }

    /**
     * Reads up to the next newline (a trailing {@code '\r'} is dropped). A line longer than {@link #MAX_LINE} is
     * consumed to its end but only its first {@code MAX_LINE + 1} characters are kept, so {@link #decode} rejects it
     * without holding it in memory.
     *
     * @return the line, or null at the end of the stream
     */
    static String readLine(Reader in) throws IOException {
        StringBuilder line = new StringBuilder();
        int c;
        boolean any = false;
        while ((c = in.read()) != -1) {
            any = true;
            if (c == '\n') {
                break;
            }
            if (line.length() <= MAX_LINE) {
                line.append((char) c);
            }
        }
        if (!any) {
            return null;
        }
        int end = line.length();
        if (end > 0 && end <= MAX_LINE && line.charAt(end - 1) == '\r') {
            line.setLength(end - 1);
        }
        return line.toString();
    }

    private static void requireType(String type) {
        if (!TYPES.contains(type)) {
            throw new IllegalArgumentException("Unknown message type: " + type);
        }
    }

    private static void value(StringBuilder out, Object v) {
        if (v == null) {
            out.append("null");
        } else if (v instanceof String s) {
            string(out, s);
        } else if (v instanceof Boolean b) {
            out.append(b.booleanValue());
        } else if (v instanceof Integer || v instanceof Long || v instanceof Short || v instanceof Byte) {
            out.append(((Number) v).longValue());
        } else if (v instanceof Float f) {
            number(out, f.isNaN() || f.isInfinite() ? null : Float.toString(f));
        } else if (v instanceof Double d) {
            number(out, d.isNaN() || d.isInfinite() ? null : Double.toString(d));
        } else if (v instanceof Enum<?> e) {
            string(out, e.name());
        } else if (v instanceof float[] a) {
            out.append('[');
            for (int i = 0; i < a.length; i++) {
                if (i > 0) {
                    out.append(',');
                }
                value(out, a[i]);
            }
            out.append(']');
        } else if (v instanceof Map<?, ?> m) {
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                string(out, String.valueOf(e.getKey()));
                out.append(':');
                value(out, e.getValue());
            }
            out.append('}');
        } else if (v instanceof Collection<?> c) {
            out.append('[');
            boolean first = true;
            for (Object o : c) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                value(out, o);
            }
            out.append(']');
        } else if (v instanceof JsonValue j) {
            json(out, j);
        } else {
            throw new IllegalArgumentException("Cannot encode a " + v.getClass().getName());
        }
    }

    private static void json(StringBuilder out, JsonValue j) {
        switch (j.type()) {
            case object -> {
                out.append('{');
                for (JsonValue c = j.child; c != null; c = c.next) {
                    string(out, c.name);
                    out.append(':');
                    json(out, c);
                    if (c.next != null) {
                        out.append(',');
                    }
                }
                out.append('}');
            }
            case array -> {
                out.append('[');
                for (JsonValue c = j.child; c != null; c = c.next) {
                    json(out, c);
                    if (c.next != null) {
                        out.append(',');
                    }
                }
                out.append(']');
            }
            case stringValue -> string(out, j.asString());
            case doubleValue -> value(out, j.asDouble());
            case longValue -> out.append(j.asLong());
            case booleanValue -> out.append(j.asBoolean());
            case nullValue -> out.append("null");
        }
    }

    private static void number(StringBuilder out, String text) {
        out.append(text == null ? "null" : text);
    }

    private static void string(StringBuilder out, String s) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}
