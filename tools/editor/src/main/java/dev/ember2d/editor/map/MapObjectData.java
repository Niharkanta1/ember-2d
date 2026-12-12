package dev.ember2d.editor.map;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A Tiled object as the Map tab shows it (F-074): id, name, type (the prefab), position and size in map pixels (y
 * down, as Tiled stores them: a rectangle's top-left corner, a point's position), rotation, its custom properties,
 * and its shape. Points and rectangles are edited; other shapes (ellipses, polygons, polylines, text, tile objects,
 * template instances) are shown and kept as they are.
 */
record MapObjectData(int id, String name, String type, float x, float y, float width, float height, float rotation,
                     Shape shape, Map<String, TypedValue> properties) {

    enum Shape {
        POINT, RECTANGLE,
        /** Shown and written back untouched: ellipse, polygon, polyline, text, tile object or template instance. */
        OTHER
    }

    /** A custom property: Tiled's type name ("string", "int", "float", "bool", "color", "file", "object", "class"). */
    record TypedValue(String type, String value) {
    }

    /** Names MapSpawner never reads as component fields. */
    static final java.util.Set<String> RESERVED = java.util.Set.of("id", "x", "y", "width", "height", "type",
            "rotation", "gid", "genId", "requires", "grants", "consumes");

    MapObjectData {
        name = name == null ? "" : name;
        type = type == null ? "" : type;
        properties = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(properties));
    }

    boolean point() {
        return shape == Shape.POINT;
    }

    boolean editable() {
        return shape != Shape.OTHER;
    }

    /** Whether a map pixel lies on the object (points: within {@code pointRadius} pixels; others: their bounds). */
    boolean contains(float px, float py, float pointRadius) {
        if (shape == Shape.POINT || width <= 0f && height <= 0f) {
            float dx = px - x;
            float dy = py - y;
            return dx * dx + dy * dy <= pointRadius * pointRadius;
        }
        return px >= x && py >= y && px <= x + width && py <= y + height;
    }

    /** Whether the object lies inside a rectangle (box selection). */
    boolean inside(float x0, float y0, float x1, float y1) {
        return x >= Math.min(x0, x1) && y >= Math.min(y0, y1) && x + width <= Math.max(x0, x1)
                && y + height <= Math.max(y0, y1);
    }
}
