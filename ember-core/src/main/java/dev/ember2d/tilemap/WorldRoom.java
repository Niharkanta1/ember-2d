package dev.ember2d.tilemap;

import dev.ember2d.core.PublicApi;

/**
 * A room of a {@link MapWorld} (F-079): one map at a place in the world. Pixel values are as Tiled's {@code .world}
 * file has them (y down); {@code x}, {@code y}, {@code width} and {@code height} are world units with y up, the
 * bottom-left corner at ({@code x}, {@code y}).
 *
 * @param name the map's file name without its extension (unique in the world)
 * @param mapId the map's asset ID
 */
@PublicApi
public record WorldRoom(String name, String mapId, int pixelX, int pixelY, int pixelWidth, int pixelHeight, float x,
        float y, float width, float height) {

    /** Whether a world point is inside the room (left and bottom edges included). */
    public boolean contains(float worldX, float worldY) {
        return worldX >= x && worldX < x + width && worldY >= y && worldY < y + height;
    }
}
