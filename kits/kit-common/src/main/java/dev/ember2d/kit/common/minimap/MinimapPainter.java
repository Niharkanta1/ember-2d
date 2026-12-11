package dev.ember2d.kit.common.minimap;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember2d.core.Log;

/** Draws a minimap into a box of the UI (shared by the corner minimap and the full map); allocates nothing. */
final class MinimapPainter {

    private static final Log LOG = Log.get("minimap");

    private final Color tmp = new Color();
    private final ObjectSet<String> warned = new ObjectSet<>();
    /** Cells drawn by the last call (tests, measurements). */
    int drawnCells;

    /**
     * Draws the map with world point ({@code centreX}, {@code centreY}) at the middle of the box, at {@code ppu} UI
     * pixels per world unit; the player at ({@code playerX}, {@code playerY}) unless NaN.
     */
    void draw(Batch batch, MinimapData data, Exploration exp, MinimapStyle style, float boxX, float boxY, float boxW,
            float boxH, float centreX, float centreY, float ppu, float playerX, float playerY, float alpha) {
        float oldPacked = batch.getPackedColor();
        float cw = data.cellWidth() * ppu;
        float ch = data.cellHeight() * ppu;
        // screen position of the grid's origin
        float ox = boxX + boxW / 2f - (centreX - data.originX()) * ppu;
        float oy = boxY + boxH / 2f - (centreY - data.originY()) * ppu;
        int c0 = Math.max(0, (int) Math.floor((boxX - ox) / cw));
        int c1 = Math.min(data.columns() - 1, (int) Math.floor((boxX + boxW - ox) / cw));
        int r0 = Math.max(0, (int) Math.floor((boxY - oy) / ch));
        int r1 = Math.min(data.rows() - 1, (int) Math.floor((boxY + boxH - oy) / ch));
        TextureRegion px = style.pixel;
        int drawn = 0;
        boolean rooms = data.kind() == MinimapData.Kind.ROOM_CELLS;
        for (int y = r0; y <= r1; y++) {
            for (int x = c0; x <= c1; x++) {
                int cell = y * data.columns() + x;
                if (!exp.shown(cell) || !data.filled(cell)) {
                    continue;
                }
                float sx = ox + x * cw;
                float sy = oy + y * ch;
                if (rooms) {
                    Color fill = exp.state(cell) == Exploration.State.VISITED ? style.visited : style.seen;
                    tint(batch, fill, alpha);
                    batch.draw(px, sx, sy, cw, ch);
                    int walls = data.walls(cell);
                    if (walls != 0) {
                        float lw = style.lineWidth;
                        tint(batch, style.wall, alpha * (exp.state(cell) == Exploration.State.VISITED ? 1f : 0.5f));
                        if ((walls & MinimapData.LEFT) != 0) {
                            batch.draw(px, sx, sy, lw, ch);
                        }
                        if ((walls & MinimapData.RIGHT) != 0) {
                            batch.draw(px, sx + cw - lw, sy, lw, ch);
                        }
                        if ((walls & MinimapData.DOWN) != 0) {
                            batch.draw(px, sx, sy, cw, lw);
                        }
                        if ((walls & MinimapData.UP) != 0) {
                            batch.draw(px, sx, sy + ch - lw, cw, lw);
                        }
                    }
                } else {
                    Color.rgba8888ToColor(tmp, data.colour(cell));
                    tmp.a *= alpha;
                    batch.setColor(tmp);
                    batch.draw(px, sx, sy, cw, ch);
                }
                drawn++;
            }
        }
        drawnCells = drawn;
        float half = style.iconPixels / 2f;
        for (int i = 0; i < data.icons().size(); i++) {
            MapIcon icon = data.icons().get(i);
            if (icon.cell() < 0 || !exp.shown(icon.cell())) {
                continue;
            }
            drawIcon(batch, style, icon.icon(), ox + (icon.x() - data.originX()) * ppu,
                    oy + (icon.y() - data.originY()) * ppu, half, alpha);
        }
        for (int i = 0; i < exp.markers().size(); i++) {
            Exploration.Marker m = exp.markers().get(i);
            drawIcon(batch, style, m.icon(), ox + (m.x() - data.originX()) * ppu, oy + (m.y() - data.originY()) * ppu,
                    half, alpha);
        }
        if (!Float.isNaN(playerX)) {
            float p = style.playerPixels;
            tint(batch, style.player, alpha);
            batch.draw(px, ox + (playerX - data.originX()) * ppu - p / 2f, oy + (playerY - data.originY()) * ppu - p / 2f,
                    p, p);
        }
        batch.setPackedColor(oldPacked);
    }

    void drawIcon(Batch batch, MinimapStyle style, String name, float x, float y, float half, float alpha) {
        TextureRegion region = style.icons.get(name);
        if (region != null) {
            tmp.set(1f, 1f, 1f, alpha);
            batch.setColor(tmp);
            batch.draw(region, x - half, y - half, half * 2f, half * 2f);
            return;
        }
        Color c = style.iconColours.get(name);
        if (c == null) {
            if (!"marker".equals(name) && warned.add(name)) {
                LOG.info("minimap icon \"" + name + "\" has no image or colour in the style; drawn as a marker dot");
            }
            c = style.marker;
        }
        tint(batch, c, alpha);
        batch.draw(style.pixel, x - half, y - half, half * 2f, half * 2f);
    }

    /** Fills a rectangle (backgrounds, frames). */
    void rect(Batch batch, MinimapStyle style, Color c, float x, float y, float w, float h, float alpha) {
        tint(batch, c, alpha);
        batch.draw(style.pixel, x, y, w, h);
    }

    private void tint(Batch batch, Color c, float alpha) {
        tmp.set(c);
        tmp.a *= alpha;
        batch.setColor(tmp);
    }
}
