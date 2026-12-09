package dev.ember2d.kit.procgen.state;

import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.save.SaveData;
import java.util.List;
import java.util.Map;

/** Small text helpers for the save format (F-073). */
final class Text {

    private Text() {
    }

    /** Escapes the separators used in saved text ({@code \ ; : , =}). */
    static String escape(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' || c == ';' || c == ':' || c == ',' || c == '=') {
                out.append('\\');
            }
            out.append(c);
        }
        return out.toString();
    }

    static String unescape(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                c = s.charAt(++i);
            }
            out.append(c);
        }
        return out.toString();
    }

    static int parseInt(String s, String where) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(where + ": a number expected (was \"" + s + "\")");
        }
    }

    /** Typed properties as a list of {k, t, v}: t is s, i, f or b. Other value types are written as strings. */
    static void writeProperties(ObjectMap<String, Object> props, List<SaveData> out) {
        for (ObjectMap.Entry<String, Object> e : props.entries()) {
            out.add(property(e.key, e.value));
        }
    }

    static void writeProperties(Map<String, Object> props, List<SaveData> out) {
        for (Map.Entry<String, Object> e : props.entrySet()) {
            out.add(property(e.getKey(), e.getValue()));
        }
    }

    private static SaveData property(String key, Object v) {
        SaveData d = new SaveData();
        d.set("k", key);
        if (v instanceof Integer i) {
            d.set("t", "i").set("v", i);
        } else if (v instanceof Float f) {
            d.set("t", "f").set("v", f);
        } else if (v instanceof Double dv) {
            d.set("t", "f").set("v", dv.floatValue());
        } else if (v instanceof Boolean b) {
            d.set("t", "b").set("v", b);
        } else {
            d.set("t", "s").set("v", String.valueOf(v));
        }
        return d;
    }

    static void readProperties(List<SaveData> in, ObjectMap<String, Object> out) {
        for (SaveData d : in) {
            out.put(d.getString("k", "?"), value(d));
        }
    }

    static void readProperties(List<SaveData> in, Map<String, Object> out) {
        for (SaveData d : in) {
            out.put(d.getString("k", "?"), value(d));
        }
    }

    private static Object value(SaveData d) {
        String t = d.getString("t", "s");
        switch (t) {
            case "i":
                return d.getInt("v", 0);
            case "f":
                return d.getFloat("v", 0f);
            case "b":
                return d.getBool("v", false);
            case "s":
                return d.getString("v", "");
            default:
                throw new IllegalArgumentException("property " + d.getString("k", "?") + ": unknown type \"" + t + "\"");
        }
    }
}
