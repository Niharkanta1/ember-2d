package dev.ember2d.kit.procgen.world;

import dev.ember2d.core.PublicApi;
import java.util.Map;

/**
 * An object of a room for the progression check (F-080): its rectangle in the room's grid cells (x right, y up from
 * the room's bottom-left; a point object has size 0) and its properties as text.
 *
 * @param name the object's name, or null
 */
@PublicApi
public record RoomObject(String name, float x, float y, float width, float height, Map<String, String> properties) {

    public RoomObject {
        properties = Map.copyOf(properties);
    }

    /** A property, or null. */
    public String property(String key) {
        return properties.get(key);
    }

    /** Whether the object covers a cell (a point or a sliver covers the cell it is in). */
    public boolean covers(int cellX, int cellY) {
        float x1 = width > 0f ? x + width : x + 0.001f;
        float y1 = height > 0f ? y + height : y + 0.001f;
        return cellX + 1 > x && cellX < x1 && cellY + 1 > y && cellY < y1;
    }

    /** A short description for messages: the name, else the position. */
    public String label() {
        return name != null && !name.isBlank() ? "\"" + name + "\"" : "at " + (int) x + "," + (int) y;
    }
}
