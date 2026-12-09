package dev.ember2d.kit.procgen.graph;

import dev.ember2d.core.PublicApi;

/**
 * A parameter a level graph declares (F-072): node parameters refer to it as {@code {"$": "<name>"}}, and a game
 * sets it per run in {@code GenParams.values}.
 */
@PublicApi
public final class GraphParam {

    /** The value types. */
    public enum Type { INT, FLOAT, BOOL, STRING }

    private final String name;
    private final Type type;
    private final String defaultValue;
    private final Float min;
    private final Float max;

    GraphParam(String name, Type type, String defaultValue, Float min, Float max) {
        this.name = name;
        this.type = type;
        this.defaultValue = defaultValue;
        this.min = min;
        this.max = max;
    }

    public String name() {
        return name;
    }

    public Type type() {
        return type;
    }

    /** The default as text ({@code "7"}, {@code "0.45"}, {@code "true"}, or the string). */
    public String defaultValue() {
        return defaultValue;
    }

    /** The smallest allowed value, or null (numbers only). */
    public Float min() {
        return min;
    }

    /** The largest allowed value, or null (numbers only). */
    public Float max() {
        return max;
    }

    /**
     * Why a value is not valid for this parameter, or null when it is.
     */
    public String problem(String value) {
        if (value == null) {
            return "no value";
        }
        float number;
        switch (type) {
            case INT:
                try {
                    number = Integer.parseInt(value.trim());
                } catch (NumberFormatException e) {
                    return "\"" + value + "\" is not an int";
                }
                break;
            case FLOAT:
                try {
                    number = Float.parseFloat(value.trim());
                } catch (NumberFormatException e) {
                    return "\"" + value + "\" is not a float";
                }
                if (Float.isNaN(number) || Float.isInfinite(number)) {
                    return "\"" + value + "\" is not a finite float";
                }
                break;
            case BOOL:
                String v = value.trim();
                return v.equals("true") || v.equals("false") ? null : "\"" + value + "\" is not true or false";
            default:
                return null;
        }
        if (min != null && number < min) {
            return value.trim() + " is below the minimum " + format(min);
        }
        if (max != null && number > max) {
            return value.trim() + " is above the maximum " + format(max);
        }
        return null;
    }

    static String format(float f) {
        return f == (long) f ? Long.toString((long) f) : Float.toString(f);
    }

    @Override
    public String toString() {
        return name + " (" + type.name().toLowerCase(java.util.Locale.ROOT) + ", default " + defaultValue + ")";
    }
}
