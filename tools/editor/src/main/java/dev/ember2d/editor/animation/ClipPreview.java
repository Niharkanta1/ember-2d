package dev.ember2d.editor.animation;

import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import dev.ember2d.animation.Clip;
import imgui.ImDrawList;
import imgui.ImGui;
import java.util.Locale;

/**
 * Draws clip frames for the Animation tab (F-058) with ImGui at a whole-number zoom: the frame the runtime chose (the
 * simulator's {@code Sprite.region}), an optional onion skin of the previous frame and a pixel grid, and a strip of the
 * clip's frames with their durations (current frame highlighted, frames with events marked). Owns no textures.
 */
final class ClipPreview {

    static final float STRIP_THUMB = 40f;

    private static final int COLOR_CHECK_A = AnimationPanel.color(0.16f, 0.16f, 0.18f, 1f);
    private static final int COLOR_CHECK_B = AnimationPanel.color(0.21f, 0.21f, 0.24f, 1f);
    private static final int COLOR_FLAT = AnimationPanel.color(0.30f, 0.32f, 0.36f, 1f);
    private static final int COLOR_GRID = AnimationPanel.color(0f, 0f, 0f, 0.25f);
    private static final int COLOR_ONION = AnimationPanel.color(1f, 1f, 1f, 0.30f);
    private static final int COLOR_WHITE = AnimationPanel.color(1f, 1f, 1f, 1f);
    private static final int COLOR_CURRENT = AnimationPanel.color(0.94f, 0.48f, 0.23f, 1f);
    private static final int COLOR_EVENT = AnimationPanel.color(0.45f, 0.75f, 1f, 1f);
    private static final int COLOR_BORDER = AnimationPanel.color(1f, 1f, 1f, 0.12f);
    private static final int COLOR_TEXT = AnimationPanel.color(1f, 1f, 1f, 0.85f);

    int zoom;          // 0: the largest that fits
    boolean checker = true;
    boolean grid;
    boolean onion;

    /** The largest whole zoom (1-8) at which a w×h frame fits in the space. */
    static int fit(float frameW, float frameH, float spaceW, float spaceH) {
        if (frameW <= 0f || frameH <= 0f) {
            return 1;
        }
        int z = (int) Math.floor(Math.min(spaceW / frameW, spaceH / frameH));
        return Math.max(1, Math.min(8, z));
    }

    /** The frame's full size: an atlas region's original size (trimmed regions are drawn at their offset). */
    static float[] size(TextureRegion r) {
        if (r instanceof TextureAtlas.AtlasRegion a) {
            return new float[] {a.originalWidth, a.originalHeight};
        }
        return new float[] {r.getRegionWidth(), r.getRegionHeight()};
    }

    /** Draws a frame (and the onion frame) into a box of the given height at the cursor. */
    void frame(TextureRegion region, TextureRegion previous, float height) {
        float w = ImGui.getContentRegionAvailX();
        float x0 = ImGui.getCursorScreenPosX();
        float y0 = ImGui.getCursorScreenPosY();
        ImGui.dummy(w, height);
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.pushClipRect(x0, y0, x0 + w, y0 + height, true);
        if (checker) {
            for (float cy = 0; cy < height; cy += 8f) {
                for (float cx = 0; cx < w; cx += 8f) {
                    boolean odd = (((int) (cx / 8f)) + ((int) (cy / 8f))) % 2 == 1;
                    draw.addRectFilled(x0 + cx, y0 + cy, x0 + Math.min(w, cx + 8f), y0 + Math.min(height, cy + 8f),
                            odd ? COLOR_CHECK_B : COLOR_CHECK_A);
                }
            }
        } else {
            draw.addRectFilled(x0, y0, x0 + w, y0 + height, COLOR_FLAT);
        }
        if (region == null || region.getTexture() == null) {
            draw.addText(x0 + 8f, y0 + 8f, COLOR_TEXT, "(no frame)");
            draw.popClipRect();
            return;
        }
        float[] size = size(region);
        int z = zoom > 0 ? zoom : fit(size[0], size[1], w - 8f, height - 8f);
        float fw = size[0] * z;
        float fh = size[1] * z;
        float fx = (float) Math.floor(x0 + (w - fw) / 2f);
        float fy = (float) Math.floor(y0 + (height - fh) / 2f);
        if (onion && previous != null && previous != region && previous.getTexture() != null) {
            image(draw, previous, fx, fy, z, COLOR_ONION);
        }
        image(draw, region, fx, fy, z, COLOR_WHITE);
        if (grid && z >= 3) {
            for (int i = 0; i <= size[0]; i++) {
                draw.addLine(fx + i * z, fy, fx + i * z, fy + fh, COLOR_GRID);
            }
            for (int j = 0; j <= size[1]; j++) {
                draw.addLine(fx, fy + j * z, fx + fw, fy + j * z, COLOR_GRID);
            }
        }
        draw.addRect(fx - 1f, fy - 1f, fx + fw + 1f, fy + fh + 1f, COLOR_BORDER);
        draw.addText(x0 + 6f, y0 + height - 18f, COLOR_TEXT, (int) size[0] + "x" + (int) size[1] + "  " + z + "x");
        draw.popClipRect();
    }

    /** Draws a region at a zoom; trimmed atlas regions keep their offset inside the original frame. */
    static void image(ImDrawList draw, TextureRegion r, float x, float y, float zoom, int tint) {
        float ox = 0f;
        float oy = 0f;
        float h = r.getRegionHeight();
        if (r instanceof TextureAtlas.AtlasRegion a) {
            ox = a.offsetX;
            oy = a.originalHeight - (a.offsetY + h);   // libGDX offsets are from the bottom
        }
        float x1 = x + ox * zoom;
        float y1 = y + oy * zoom;
        draw.addImage(r.getTexture().getTextureObjectHandle(), x1, y1, x1 + r.getRegionWidth() * zoom,
                y1 + h * zoom, r.getU(), r.getV(), r.getU2(), r.getV2(), tint);
    }

    /**
     * Draws the clip's frames in a row; returns the frame clicked, or -1.
     *
     * @param current the frame shown, highlighted
     */
    int strip(Clip clip, int current) {
        int clicked = -1;
        if (clip == null) {
            return clicked;
        }
        ImDrawList draw = ImGui.getWindowDrawList();
        for (int i = 0; i < clip.frameCount(); i++) {
            if (i > 0) {
                ImGui.sameLine(0f, 4f);
            }
            float x = ImGui.getCursorScreenPosX();
            float y = ImGui.getCursorScreenPosY();
            ImGui.pushID(i);
            if (ImGui.invisibleButton("##frame", STRIP_THUMB, STRIP_THUMB + 16f)) {
                clicked = i;
            }
            if (ImGui.isItemHovered()) {
                String event = clip.eventAt(i);
                ImGui.setTooltip("Frame " + i + ": " + ms(clip.duration(i)) + (event == null ? ""
                        : "\nEvent \"" + event + "\""));
            }
            ImGui.popID();
            draw.addRectFilled(x, y, x + STRIP_THUMB, y + STRIP_THUMB, COLOR_CHECK_A);
            TextureRegion r = clip.frame(i);
            if (r != null && r.getTexture() != null) {
                float[] size = size(r);
                float z = Math.min(STRIP_THUMB / size[0], STRIP_THUMB / size[1]);
                image(draw, r, x + (STRIP_THUMB - size[0] * z) / 2f, y + (STRIP_THUMB - size[1] * z) / 2f, z,
                        COLOR_WHITE);
            }
            draw.addRect(x, y, x + STRIP_THUMB, y + STRIP_THUMB, i == current ? COLOR_CURRENT : COLOR_BORDER, 0f, 0,
                    i == current ? 2f : 1f);
            if (clip.eventAt(i) != null) {
                draw.addCircleFilled(x + STRIP_THUMB - 5f, y + 5f, 3.5f, COLOR_EVENT);
            }
            draw.addText(x + 1f, y + STRIP_THUMB + 1f, i == current ? COLOR_CURRENT : COLOR_TEXT,
                    ms(clip.duration(i)));
        }
        return clicked;
    }

    static String ms(float seconds) {
        return String.format(Locale.ROOT, "%dms", Math.round(seconds * 1000f));
    }
}
