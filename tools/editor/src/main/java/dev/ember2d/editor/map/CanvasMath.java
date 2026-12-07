package dev.ember2d.editor.map;

/**
 * Where a tile layer's cells are on the map canvas (F-056), as the runtime draws them. libGDX draws a layer with
 * parallax {@code p} at {@code offset - viewLeft * (p - 1)}; the canvas, like the Scene View (F-050), uses the left
 * and bottom edges of a game camera centred where the canvas is. So painting hits the cell under the cursor in the
 * layer's own (parallax) space. All values are world units except the offsets, which are Tiled pixels (y down).
 */
final class CanvasMath {

    private CanvasMath() {
    }

    /** How far the layer's cell grid is drawn from the map origin, x. */
    static float shiftX(float renderOffsetXPixels, float parallaxX, float gameLeft, float pixelsPerUnit) {
        return renderOffsetXPixels / pixelsPerUnit - gameLeft * (parallaxX - 1f);
    }

    /** How far the layer's cell grid is drawn from the map origin, y (world y points up). */
    static float shiftY(float renderOffsetYPixels, float parallaxY, float gameBottom, float pixelsPerUnit) {
        return -renderOffsetYPixels / pixelsPerUnit - gameBottom * (parallaxY - 1f);
    }

    /** The cell (x, y with rows from the top, as in Tiled) under a world point; may be outside the map. */
    static int[] cell(float worldX, float worldY, float shiftX, float shiftY, float tileWidth, float tileHeight,
            int mapHeight) {
        int cx = (int) Math.floor((worldX - shiftX) / tileWidth);
        int rowFromBottom = (int) Math.floor((worldY - shiftY) / tileHeight);
        return new int[] {cx, mapHeight - 1 - rowFromBottom};
    }

    /** The world position of a cell's bottom-left corner. */
    static float[] cellCorner(int x, int y, float shiftX, float shiftY, float tileWidth, float tileHeight,
            int mapHeight) {
        return new float[] {x * tileWidth + shiftX, (mapHeight - 1 - y) * tileHeight + shiftY};
    }
}
