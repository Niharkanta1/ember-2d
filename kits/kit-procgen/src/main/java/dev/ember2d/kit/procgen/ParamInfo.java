package dev.ember2d.kit.procgen;

import dev.ember2d.core.PublicApi;
import java.util.Objects;

/**
 * One parameter of a step as tools show it (F-075): the editor's node form draws a widget per type.
 *
 * @param name the JSON field
 * @param type the widget
 * @param defaultValue the value the step uses when the field is missing, as text ({@code "0.47"}, {@code "true"},
 *     {@code "floor"}, {@code "[1, 4]"}), or null when the field has no default (required, or off when missing)
 * @param min the smallest sensible value (numbers), or null
 * @param max the largest sensible value (numbers), or null
 * @param help one line for the tooltip
 */
@PublicApi
public record ParamInfo(String name, Type type, String defaultValue, Float min, Float max, String help) {

    /** The value types (the widget a tool draws). */
    public enum Type {
        INT, FLOAT, BOOL, STRING,
        /** A cell kind name of the graph's kinds. */
        KIND,
        /** A list of cell kind names. */
        KIND_LIST,
        /** A room set asset ID. */
        ROOM_SET,
        /** A level graph or pipeline asset ID. */
        GRAPH,
        /** An autotile table asset ID. */
        TABLE,
        /** Any JSON list (edited as JSON). */
        LIST,
        /** Any JSON object (edited as JSON). */
        OBJECT
    }

    public ParamInfo {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(type, "type");
        help = help == null ? "" : help;
    }

    /** A parameter without range. */
    public static ParamInfo of(String name, Type type, String defaultValue, String help) {
        return new ParamInfo(name, type, defaultValue, null, null, help);
    }

    /** A number with a range. */
    public static ParamInfo number(String name, Type type, String defaultValue, float min, float max, String help) {
        return new ParamInfo(name, type, defaultValue, min, max, help);
    }
}
