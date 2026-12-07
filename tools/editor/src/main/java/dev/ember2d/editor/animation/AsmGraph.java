package dev.ember2d.editor.animation;

import dev.ember2d.editor.animation.AsmDocument.TransitionFields;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiButtonFlags;
import imgui.flag.ImGuiMouseButton;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The state machine's graph view (F-058): states as boxes (the initial one marked, the simulated state highlighted),
 * transitions as arrows ({@code *} ones from a small "Any" box), the last transition taken flashing. Boxes are dragged
 * with the left mouse button and the view is panned with the right one; positions belong to the editor (the workspace
 * file), never to the {@code .asm.json}. Clicking a box or an arrow selects its table row.
 */
final class AsmGraph {

    /** What the graph reports back. */
    interface Listener {
        void selectState(String state);

        void selectTransition(int index);

        /** A box was dropped: the editor saves the positions. */
        void moved(Map<String, float[]> positions);
    }

    static final String ANY = "*";
    static final float BOX_H = 28f;
    static final float GRID_X = 150f;
    static final float GRID_Y = 74f;
    static final float MARGIN = 16f;
    private static final float ANY_W = 44f;
    private static final float HIT = 6f;
    private static final float FLASH = 0.8f;

    private static final int COLOR_BG = AnimationPanel.color(0.10f, 0.10f, 0.12f, 1f);
    private static final int COLOR_GRID = AnimationPanel.color(1f, 1f, 1f, 0.04f);
    private static final int COLOR_BOX = AnimationPanel.color(0.20f, 0.21f, 0.25f, 1f);
    private static final int COLOR_ANY = AnimationPanel.color(0.16f, 0.16f, 0.18f, 1f);
    private static final int COLOR_BORDER = AnimationPanel.color(0.45f, 0.46f, 0.52f, 1f);
    private static final int COLOR_CURRENT = AnimationPanel.color(0.94f, 0.48f, 0.23f, 0.55f);
    private static final int COLOR_SELECTED = AnimationPanel.color(0.94f, 0.48f, 0.23f, 1f);
    private static final int COLOR_INITIAL = AnimationPanel.color(0.45f, 0.85f, 0.50f, 1f);
    private static final int COLOR_ARROW = AnimationPanel.color(0.70f, 0.71f, 0.76f, 0.85f);
    private static final int COLOR_FLASH = AnimationPanel.color(1f, 0.95f, 0.55f, 1f);
    private static final int COLOR_ERROR = AnimationPanel.color(1f, 0.40f, 0.35f, 1f);
    private static final int COLOR_TEXT = AnimationPanel.color(1f, 1f, 1f, 0.92f);

    private final Map<String, float[]> positions = new LinkedHashMap<>();
    private final Map<String, Float> widths = new HashMap<>();
    private float panX;
    private float panY;
    private String dragging;
    private boolean dragMoved;
    private float dragOffsetX;
    private float dragOffsetY;
    private int flashIndex = -1;
    private String flashTo;
    private double flashStart;

    /** Sets the positions for these states: saved ones where known, free grid cells for the rest. */
    void layout(List<String> states, Map<String, float[]> saved) {
        Map<String, float[]> placed = place(states, saved == null ? Map.of() : saved);
        positions.clear();
        positions.putAll(placed);
    }

    /** Keeps known boxes where they are and places new states in free grid cells (after a rename or an add). */
    void sync(List<String> states) {
        if (positions.keySet().equals(Set.copyOf(states))) {
            return;
        }
        Map<String, float[]> placed = place(states, new LinkedHashMap<>(positions));
        positions.clear();
        positions.putAll(placed);
    }

    /** A box renamed in the table keeps its place. */
    void rename(String from, String to) {
        float[] p = positions.remove(from);
        if (p != null) {
            positions.put(to, p);
        }
    }

    Map<String, float[]> positions() {
        return positions;
    }

    /**
     * Grid layout (F-058): states keep their saved position; the others fill free cells row by row, as many columns as
     * the square root of the count; the Any box sits above the grid.
     */
    static Map<String, float[]> place(List<String> states, Map<String, float[]> saved) {
        Map<String, float[]> out = new LinkedHashMap<>();
        List<float[]> taken = new ArrayList<>();
        for (String s : states) {
            float[] p = saved.get(s);
            if (p != null && p.length == 2) {
                out.put(s, new float[] {p[0], p[1]});
                taken.add(p);
            }
        }
        int columns = Math.max(1, (int) Math.ceil(Math.sqrt(states.size())));
        int cell = 0;
        for (String s : states) {
            if (out.containsKey(s)) {
                continue;
            }
            while (true) {
                float x = MARGIN + (cell % columns) * GRID_X;
                float y = MARGIN + BOX_H + 22f + (cell / columns) * GRID_Y;
                cell++;
                boolean free = true;
                for (float[] t : taken) {
                    if (Math.abs(t[0] - x) < GRID_X * 0.6f && Math.abs(t[1] - y) < GRID_Y * 0.6f) {
                        free = false;
                        break;
                    }
                }
                if (free) {
                    float[] p = {x, y};
                    out.put(s, p);
                    taken.add(p);
                    break;
                }
            }
        }
        return out;
    }

    /** Distance from a point to a segment. */
    static float distanceToSegment(float px, float py, float ax, float ay, float bx, float by) {
        float dx = bx - ax;
        float dy = by - ay;
        float len2 = dx * dx + dy * dy;
        float t = len2 == 0f ? 0f : Math.max(0f, Math.min(1f, ((px - ax) * dx + (py - ay) * dy) / len2));
        float cx = ax + t * dx - px;
        float cy = ay + t * dy - py;
        return (float) Math.sqrt(cx * cx + cy * cy);
    }

    /**
     * Where the line from a box's centre toward (tx, ty) leaves the box (half sizes hw, hh), so arrows start and end at
     * the borders.
     */
    static float[] border(float cx, float cy, float hw, float hh, float tx, float ty) {
        float dx = tx - cx;
        float dy = ty - cy;
        if (dx == 0f && dy == 0f) {
            return new float[] {cx, cy};
        }
        float sx = dx == 0f ? Float.MAX_VALUE : hw / Math.abs(dx);
        float sy = dy == 0f ? Float.MAX_VALUE : hh / Math.abs(dy);
        float s = Math.min(sx, sy);
        return new float[] {cx + dx * s, cy + dy * s};
    }

    /**
     * An arrow's end points between two boxes (centres a and b, half sizes), moved {@code offset} to the right of its
     * direction so the arrows of a pair in both directions do not overlap.
     */
    static float[] arrow(float ax, float ay, float ahw, float ahh, float bx, float by, float bhw, float bhh,
            float offset) {
        float dx = bx - ax;
        float dy = by - ay;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        float nx = len == 0f ? 0f : -dy / len * offset;
        float ny = len == 0f ? 0f : dx / len * offset;
        float[] s = border(ax + nx, ay + ny, ahw, ahh, bx + nx, by + ny);
        float[] e = border(bx + nx, by + ny, bhw, bhh, ax + nx, ay + ny);
        return new float[] {s[0], s[1], e[0], e[1]};
    }

    /** The last transition taken (index, or -1 for "finished"/"initial" into {@code to}) starts flashing. */
    void flash(int index, String to) {
        flashIndex = index;
        flashTo = to;
        flashStart = ImGui.getTime();
    }

    private float width(String state) {
        return widths.computeIfAbsent(state, s -> Math.max(84f, ImGui.calcTextSize(s).x + 22f));
    }

    private float[] center(String state, float ox, float oy) {
        if (state.equals(ANY)) {
            return new float[] {ox + MARGIN + ANY_W / 2f, oy + MARGIN + BOX_H / 2f};
        }
        float[] p = positions.get(state);
        return p == null ? null : new float[] {ox + p[0] + width(state) / 2f, oy + p[1] + BOX_H / 2f};
    }

    private float halfWidth(String state) {
        return state.equals(ANY) ? ANY_W / 2f : width(state) / 2f;
    }

    /**
     * Draws the graph into a canvas of the given size at the cursor and handles clicks and drags.
     *
     * @param invalid the indexes of transitions with problems, and state names with problems (drawn red)
     */
    void draw(String id, float w, float h, List<String> states, String initial, List<TransitionFields> transitions,
            String current, String selectedState, int selectedTransition, Set<Object> invalid, boolean readOnly,
            Listener listener) {
        sync(states);
        widths.keySet().retainAll(states);
        float x0 = ImGui.getCursorScreenPosX();
        float y0 = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton(id, Math.max(10f, w), Math.max(10f, h),
                ImGuiButtonFlags.MouseButtonLeft | ImGuiButtonFlags.MouseButtonRight);
        boolean hovered = ImGui.isItemHovered();
        boolean active = ImGui.isItemActive();
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.pushClipRect(x0, y0, x0 + w, y0 + h, true);
        draw.addRectFilled(x0, y0, x0 + w, y0 + h, COLOR_BG);
        float ox = x0 + panX;
        float oy = y0 + panY;
        for (float gx = ((panX % 32f) + 32f) % 32f; gx < w; gx += 32f) {
            draw.addLine(x0 + gx, y0, x0 + gx, y0 + h, COLOR_GRID);
        }
        for (float gy = ((panY % 32f) + 32f) % 32f; gy < h; gy += 32f) {
            draw.addLine(x0, y0 + gy, x0 + w, y0 + gy, COLOR_GRID);
        }

        ImGuiIO io = ImGui.getIO();
        float mx = io.getMousePosX();
        float my = io.getMousePosY();
        boolean anyUsed = false;
        double now = ImGui.getTime();
        boolean flashing = now - flashStart < FLASH;

        // arrows
        int hoveredArrow = -1;
        for (int i = 0; i < transitions.size(); i++) {
            TransitionFields t = transitions.get(i);
            if (t.from() == null || t.to() == null) {
                continue;
            }
            String from = t.from().equals(ANY) ? ANY : t.from();
            anyUsed |= from.equals(ANY);
            float[] a = center(from, ox, oy);
            float[] b = center(t.to(), ox, oy);
            if (a == null || b == null) {
                continue;
            }
            int color = i == selectedTransition ? COLOR_SELECTED
                    : flashing && i == flashIndex ? COLOR_FLASH
                    : invalid.contains(i) ? COLOR_ERROR : COLOR_ARROW;
            float thick = i == selectedTransition || flashing && i == flashIndex ? 2.5f : 1.5f;
            if (from.equals(t.to())) {
                float cx = a[0];
                float cy = a[1] - BOX_H / 2f - 9f;
                draw.addCircle(cx, cy, 9f, color, 16, thick);
                draw.addTriangleFilled(cx + 4f, cy + 9f, cx + 10f, cy + 4f, cx + 11f, cy + 12f, color);
                if (Math.abs(Math.hypot(mx - cx, my - cy) - 9f) < HIT) {
                    hoveredArrow = i;
                }
                continue;
            }
            float[] p = arrow(a[0], a[1], halfWidth(from), BOX_H / 2f, b[0], b[1], halfWidth(t.to()), BOX_H / 2f,
                    5f);
            draw.addLine(p[0], p[1], p[2], p[3], color, thick);
            arrowHead(draw, p[0], p[1], p[2], p[3], color);
            if (distanceToSegment(mx, my, p[0], p[1], p[2], p[3]) < HIT) {
                hoveredArrow = i;
            }
        }

        // boxes
        String hoveredBox = null;
        if (anyUsed) {
            float bx = ox + MARGIN;
            float by = oy + MARGIN;
            draw.addRectFilled(bx, by, bx + ANY_W, by + BOX_H, COLOR_ANY, 6f);
            draw.addRect(bx, by, bx + ANY_W, by + BOX_H, COLOR_BORDER, 6f);
            draw.addText(bx + 10f, by + 6f, COLOR_TEXT, "Any");
        }
        for (String s : states) {
            float[] p = positions.get(s);
            if (p == null) {
                continue;
            }
            float bx = ox + p[0];
            float by = oy + p[1];
            float bw = width(s);
            boolean isCurrent = s.equals(current);
            draw.addRectFilled(bx, by, bx + bw, by + BOX_H, COLOR_BOX, 6f);
            if (isCurrent) {
                draw.addRectFilled(bx, by, bx + bw, by + BOX_H, COLOR_CURRENT, 6f);
            }
            if (flashing && flashIndex < 0 && s.equals(flashTo)) {
                draw.addRect(bx - 2f, by - 2f, bx + bw + 2f, by + BOX_H + 2f, COLOR_FLASH, 7f, 0, 2.5f);
            }
            int border = s.equals(selectedState) ? COLOR_SELECTED : invalid.contains(s) ? COLOR_ERROR : COLOR_BORDER;
            draw.addRect(bx, by, bx + bw, by + BOX_H, border, 6f, 0, s.equals(selectedState) ? 2.5f : 1.2f);
            if (s.equals(initial)) {
                draw.addCircleFilled(bx + 9f, by + BOX_H / 2f, 4f, COLOR_INITIAL);
            }
            draw.addText(bx + 17f, by + 6f, COLOR_TEXT, s);
            if (mx >= bx && mx <= bx + bw && my >= by && my <= by + BOX_H) {
                hoveredBox = s;
            }
        }
        draw.popClipRect();

        if (hovered && ImGui.isMouseClicked(ImGuiMouseButton.Left)) {
            if (hoveredBox != null) {
                listener.selectState(hoveredBox);
                if (!readOnly) {
                    dragging = hoveredBox;
                    dragMoved = false;
                    dragOffsetX = mx - (ox + positions.get(hoveredBox)[0]);
                    dragOffsetY = my - (oy + positions.get(hoveredBox)[1]);
                }
            } else if (hoveredArrow >= 0) {
                listener.selectTransition(hoveredArrow);
            }
        }
        if (dragging != null && active && ImGui.isMouseDown(ImGuiMouseButton.Left)) {
            float[] p = positions.get(dragging);
            if (p != null) {
                float nx = Math.max(0f, Math.round((mx - ox - dragOffsetX) / 2f) * 2f);
                float ny = Math.max(0f, Math.round((my - oy - dragOffsetY) / 2f) * 2f);
                dragMoved |= nx != p[0] || ny != p[1];
                p[0] = nx;
                p[1] = ny;
            }
        } else if (dragging != null) {
            if (dragMoved) {
                listener.moved(copy(positions));
            }
            dragging = null;
        }
        if (active && ImGui.isMouseDragging(ImGuiMouseButton.Right)) {
            panX += io.getMouseDeltaX();
            panY += io.getMouseDeltaY();
        }
        if (hovered && hoveredBox == null && hoveredArrow >= 0) {
            TransitionFields t = transitions.get(hoveredArrow);
            ImGui.setTooltip("transitions[" + hoveredArrow + "]: " + t.from() + " -> " + t.to()
                    + (t.when() == null ? "" : " when " + t.when()));
        }
    }

    private static Map<String, float[]> copy(Map<String, float[]> in) {
        Map<String, float[]> out = new LinkedHashMap<>();
        for (Map.Entry<String, float[]> e : in.entrySet()) {
            out.put(e.getKey(), e.getValue().clone());
        }
        return out;
    }

    private static void arrowHead(ImDrawList draw, float ax, float ay, float bx, float by, int color) {
        float dx = bx - ax;
        float dy = by - ay;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1f) {
            return;
        }
        dx /= len;
        dy /= len;
        float size = 9f;
        float lx = bx - dx * size;
        float ly = by - dy * size;
        draw.addTriangleFilled(bx, by, lx - dy * size * 0.5f, ly + dx * size * 0.5f, lx + dy * size * 0.5f,
                ly - dx * size * 0.5f, color);
    }

    /** Resets the pan (a toolbar button). */
    void recenter() {
        panX = 0f;
        panY = 0f;
    }
}
