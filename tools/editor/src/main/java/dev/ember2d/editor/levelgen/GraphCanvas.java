package dev.ember2d.editor.levelgen;

import dev.ember2d.editor.levelgen.GraphCanvasMath.Box;
import dev.ember2d.editor.levelgen.GraphCanvasMath.Pin;
import dev.ember2d.editor.ui.Theme;
import dev.ember2d.kit.procgen.StepInfo;
import dev.ember2d.kit.procgen.StepRegistry;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiButtonFlags;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiMouseButton;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Level Graph tab's node canvas (F-075, drawn by the editor as the state-machine graph, ADR-030 8A): nodes as
 * boxes with a title in their category's colour, input pins on the left ({@code a} and {@code b} for merge), the
 * output pin on the right, links as curves, bypassed nodes dimmed, nodes with problems outlined red. Pan with the
 * middle mouse button or Space and drag, zoom with the wheel (25 to 200 %), box select by dragging on empty canvas,
 * drag nodes to move them, drag from a pin to another to connect (from an input pin onto nothing: disconnect),
 * Delete, Ctrl+D, Ctrl+C / Ctrl+V, F to frame all; a minimap in the corner.
 */
final class GraphCanvas {

    /** What the canvas asks of its tab. */
    interface Actions {
        /** Opens the add-node menu at a graph position (right click on empty canvas). */
        void addNodeMenu(float gx, float gy);
    }

    private static final float MINIMAP_W = 160f;
    private static final float MINIMAP_H = 100f;
    private static String clipboard;

    final GraphCanvasMath.View view = new GraphCanvasMath.View();
    final Set<String> selection = new LinkedHashSet<>();
    private boolean viewLoaded;
    private boolean frameNext;
    // node drag
    private boolean dragging;
    private float dragX;
    private float dragY;
    private float dragStartX;
    private float dragStartY;
    // box select
    private boolean boxing;
    private float boxX;
    private float boxY;
    // link drag
    private Pin linkFrom;
    private String detachedFrom;
    private String error;
    private float lastW = 800f;
    private float lastH = 500f;
    private float menuX;
    private float menuY;

    /** Category header colours (0xRRGGBB); a game's own categories get {@link #GAME}. */
    private static final Map<String, Integer> CATEGORY = Map.of(
            StepInfo.SHAPE, 0x3A6EA5, StepInfo.ROOMS, 0x7B4FA3, StepInfo.PAINT, 0x3E8E5A,
            StepInfo.PLACE, 0xC07A2E, StepInfo.CHECK, 0xB04545, StepInfo.FLOW, 0x5F6670);
    private static final int GAME = 0x2E8C8C;

    static int categoryColor(String category) {
        return category == null ? GAME : CATEGORY.getOrDefault(category, GAME);
    }

    /** Frames all nodes on the next draw. */
    void frameAll() {
        frameNext = true;
    }

    /** The view as saved under the graph's {@code editor}: {zoom, scrollX, scrollY}. */
    float[] viewForSave() {
        return new float[] {view.zoom, view.panX, view.panY};
    }

    /** The last refused link's reason, or null. */
    String error() {
        return error;
    }

    void select(String id) {
        selection.clear();
        if (id != null) {
            selection.add(id);
        }
    }

    /** The single selected node, or null. */
    String selected() {
        return selection.size() == 1 ? selection.iterator().next() : null;
    }

    void delete(GraphDocument doc) {
        if (!selection.isEmpty()) {
            doc.removeNodes(new ArrayList<>(selection));
            selection.clear();
        }
    }

    void duplicate(GraphDocument doc) {
        if (!selection.isEmpty()) {
            List<String> made = doc.duplicate(new ArrayList<>(selection));
            selection.clear();
            selection.addAll(made);
        }
    }

    void copy(GraphDocument doc) {
        if (!selection.isEmpty()) {
            clipboard = doc.copy(new ArrayList<>(selection));
        }
    }

    void paste(GraphDocument doc) {
        if (clipboard != null) {
            List<String> made = doc.paste(clipboard, 40f, 40f);
            if (!made.isEmpty()) {
                selection.clear();
                selection.addAll(made);
            }
        }
    }

    void toggleBypass(GraphDocument doc) {
        String id = selected();
        GraphDocument.Node n = id == null ? null : doc.node(id);
        if (n != null) {
            doc.setEnabled(id, !n.enabled());
        }
    }

    /** The graph point at the middle of the canvas, where palette clicks add nodes. */
    float[] center() {
        return new float[] {(lastW / 2f - view.panX) / view.zoom - GraphCanvasMath.NODE_W / 2f,
            (lastH / 2f - view.panY) / view.zoom - 20f};
    }

    /** The graph point of the last right click, for the add-node menu. */
    float[] menuPoint() {
        return new float[] {menuX, menuY};
    }

    /**
     * Draws the canvas at the cursor and handles the mouse and keys.
     *
     * @param problemNodes IDs of nodes with problems (outlined red)
     * @param readOnly no edits (never true for demos: they are editable, only saving is blocked)
     */
    void draw(GraphDocument doc, StepRegistry steps, float w, float h, Set<String> problemNodes, boolean readOnly,
            Actions actions) {
        lastW = w;
        lastH = h;
        List<GraphDocument.Node> nodes = doc.nodes();
        List<Box> boxes = GraphCanvasMath.boxes(nodes);
        selection.removeIf(id -> doc.node(id) == null);
        if (!viewLoaded) {
            viewLoaded = true;
            float[] saved = doc.view();
            if (saved != null) {
                view.zoom = GraphCanvasMath.clampZoom(saved[0]);
                view.panX = saved[1];
                view.panY = saved[2];
            } else {
                frameNext = true;
            }
        }
        if (frameNext) {
            frameNext = false;
            GraphCanvasMath.frameAll(view, boxes, w, h);
        }

        float x0 = ImGui.getCursorScreenPosX();
        float y0 = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##graphCanvas", Math.max(10f, w), Math.max(10f, h), ImGuiButtonFlags.MouseButtonLeft
                | ImGuiButtonFlags.MouseButtonRight | ImGuiButtonFlags.MouseButtonMiddle);
        boolean hovered = ImGui.isItemHovered();
        boolean active = ImGui.isItemActive();
        ImGuiIO io = ImGui.getIO();
        float mx = io.getMousePosX();
        float my = io.getMousePosY();
        float gx = view.graphX(x0, mx);
        float gy = view.graphY(y0, my);
        Theme.Palette pal = Theme.palette();
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.pushClipRect(x0, y0, x0 + w, y0 + h, true);
        draw.addRectFilled(x0, y0, x0 + w, y0 + h, Theme.u32(pal.bg0(), 1f));
        float grid = 32f * view.zoom;
        if (grid >= 8f) {
            int gc = Theme.u32(pal.text(), 0.05f);
            for (float x = ((view.panX % grid) + grid) % grid; x < w; x += grid) {
                draw.addLine(x0 + x, y0, x0 + x, y0 + h, gc);
            }
            for (float y = ((view.panY % grid) + grid) % grid; y < h; y += grid) {
                draw.addLine(x0, y0 + y, x0 + w, y0 + y, gc);
            }
        }

        float offX = dragging ? (gx - dragStartX) : 0f;
        float offY = dragging ? (gy - dragStartY) : 0f;
        if (dragging) {
            offX = Math.round(offX / 2f) * 2f;
            offY = Math.round(offY / 2f) * 2f;
        }
        Map<String, Box> byId = new HashMap<>();
        for (Box b : boxes) {
            byId.put(b.id(), dragging && selection.contains(b.id()) ? offset(b, offX, offY) : b);
        }

        // links
        int linkColor = Theme.u32(pal.textDim(), 0.9f);
        for (GraphDocument.Node n : nodes) {
            Box to = byId.get(n.id());
            if (to == null) {
                continue;
            }
            for (Map.Entry<String, String> in : n.inputs().entrySet()) {
                Box from = byId.get(in.getValue());
                int port = to.ports().indexOf(in.getKey());
                if (from == null || from.outputPin() == null || port < 0
                        || linkFrom != null && !linkFrom.output() && detachedFrom != null
                        && linkFrom.node().equals(n.id()) && linkFrom.port().equals(in.getKey())) {
                    continue;
                }
                float[] a = from.outputPin();
                float[] b = to.inputPin(port);
                float[] c = GraphCanvasMath.link(view.screenX(x0, a[0]), view.screenY(y0, a[1]),
                        view.screenX(x0, b[0]), view.screenY(y0, b[1]));
                boolean bypassed = !n.enabled() && port > 0;
                draw.addBezierCubic(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7],
                        bypassed ? Theme.u32(pal.textDim(), 0.35f) : linkColor, 2f * Math.max(0.6f, view.zoom));
            }
        }

        // nodes
        Map<String, Box> hits = new LinkedHashMap<>();
        for (GraphDocument.Node n : nodes) {
            Box b = byId.get(n.id());
            if (b == null) {
                continue;
            }
            hits.put(n.id(), b);
            StepInfo info = steps.info(n.type());
            boolean known = n.type() != null && steps.info(n.type()) != null;   // undescribed: a game step
            float alpha = n.enabled() ? 1f : 0.45f;
            float sx = view.screenX(x0, b.x());
            float sy = view.screenY(y0, b.y());
            float ex = view.screenX(x0, b.x() + b.w());
            float ey = view.screenY(y0, b.y() + b.h());
            float hy = view.screenY(y0, b.y() + GraphCanvasMath.HEADER_H);
            float round = 5f * view.zoom;
            draw.addRectFilled(sx, sy, ex, ey, Theme.u32(pal.bg2(), alpha), round);
            draw.addRectFilled(sx, sy, ex, hy, Theme.u32(categoryColor(info == null ? null : info.category()),
                    alpha), round, imgui.flag.ImDrawFlags.RoundCornersTop);
            boolean sel = selection.contains(n.id());
            int border = sel ? Theme.u32(pal.accent(), 1f) : problemNodes.contains(n.id())
                    ? Theme.u32(pal.error(), 1f) : !known ? Theme.u32(pal.warning(), 0.9f)
                    : Theme.u32(pal.border(), 1f);
            draw.addRect(sx, sy, ex, ey, border, round, 0, sel || problemNodes.contains(n.id()) ? 2.5f : 1.2f);
            if (view.zoom >= 0.5f) {
                String title = n.label().equals(n.id()) ? n.id() : n.label();
                draw.addText(sx + 6f, sy + 3f * view.zoom, Theme.u32(0xFFFFFF, alpha), clip(title, b.w()
                        * view.zoom - 12f));
                draw.addText(sx + 12f * view.zoom + 6f, hy + 1f, Theme.u32(pal.textDim(), alpha),
                        clip(n.type() + (n.enabled() ? "" : " (bypassed)"), b.w() * view.zoom - 24f));
            }
            int pinColor = Theme.u32(pal.text(), 0.85f * alpha);
            float r = Math.max(3f, GraphCanvasMath.PIN_R * view.zoom);
            for (int i = 0; i < b.ports().size(); i++) {
                float[] p = b.inputPin(i);
                float px = view.screenX(x0, p[0]);
                float py = view.screenY(y0, p[1]);
                if (n.inputs().containsKey(b.ports().get(i))) {
                    draw.addCircleFilled(px, py, r, pinColor);
                } else {
                    draw.addCircle(px, py, r, pinColor, 12, 1.5f);
                }
                if (n.merge() && view.zoom >= 0.75f) {
                    draw.addText(px + r + 2f, py - 7f, Theme.u32(pal.textDim(), alpha), b.ports().get(i));
                }
            }
            float[] o = b.outputPin();
            if (o != null) {
                draw.addCircleFilled(view.screenX(x0, o[0]), view.screenY(y0, o[1]), r, pinColor);
            }
        }

        // the link being dragged
        if (linkFrom != null) {
            Box b = byId.get(linkFrom.node());
            if (b != null) {
                float[] p = linkFrom.output() ? b.outputPin() : b.inputPin(Math.max(0, b.ports().indexOf(
                        linkFrom.port())));
                if (detachedFrom != null && byId.get(detachedFrom) != null) {
                    p = byId.get(detachedFrom).outputPin();
                }
                float px = view.screenX(x0, p[0]);
                float py = view.screenY(y0, p[1]);
                boolean fromOutput = linkFrom.output() || detachedFrom != null;
                float[] c = fromOutput ? GraphCanvasMath.link(px, py, mx, my) : GraphCanvasMath.link(mx, my, px, py);
                draw.addBezierCubic(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], Theme.u32(pal.accent(), 1f),
                        2.5f);
            }
        }
        if (boxing) {
            float bx = view.screenX(x0, boxX);
            float by = view.screenY(y0, boxY);
            draw.addRectFilled(Math.min(bx, mx), Math.min(by, my), Math.max(bx, mx), Math.max(by, my),
                    Theme.u32(pal.accent(), 0.12f));
            draw.addRect(Math.min(bx, mx), Math.min(by, my), Math.max(bx, mx), Math.max(by, my),
                    Theme.u32(pal.accent(), 0.8f));
        }
        boolean inMinimap = drawMinimap(draw, boxes, x0, y0, w, h, mx, my, hovered);
        draw.addText(x0 + 6f, y0 + h - 18f, Theme.u32(pal.textDim(), 0.9f), Math.round(view.zoom * 100f) + " %");
        draw.popClipRect();

        // ---- input
        boolean space = ImGui.isKeyDown(ImGuiKey.Space);
        if (hovered && io.getMouseWheel() != 0f) {
            view.zoomAt(io.getMouseWheel() > 0 ? 1.1f : 1f / 1.1f, x0, y0, mx, my);
        }
        if (active && (ImGui.isMouseDragging(ImGuiMouseButton.Middle)
                || space && ImGui.isMouseDragging(ImGuiMouseButton.Left))) {
            view.pan(io.getMouseDeltaX(), io.getMouseDeltaY());
        }
        List<Box> hitList = new ArrayList<>(hits.values());
        float pinRadius = Math.max(GraphCanvasMath.PIN_R + 3f, 8f / view.zoom);
        if (hovered && !space && !inMinimap && ImGui.isMouseClicked(ImGuiMouseButton.Left)) {
            Pin pin = GraphCanvasMath.hitPin(hitList, gx, gy, pinRadius);
            Box box = GraphCanvasMath.hitBox(hitList, gx, gy);
            boolean additive = io.getKeyCtrl() || io.getKeyShift();
            error = null;
            if (pin != null && !readOnly) {
                linkFrom = pin;
                detachedFrom = null;
                if (!pin.output()) {
                    GraphDocument.Node n = doc.node(pin.node());
                    detachedFrom = n == null ? null : n.inputs().get(pin.port());
                }
            } else if (box != null) {
                if (additive) {
                    if (!selection.remove(box.id())) {
                        selection.add(box.id());
                    }
                } else if (!selection.contains(box.id())) {
                    select(box.id());
                }
                if (!readOnly && selection.contains(box.id())) {
                    dragging = true;
                    dragStartX = gx;
                    dragStartY = gy;
                }
            } else {
                if (!additive) {
                    selection.clear();
                }
                boxing = true;
                boxX = gx;
                boxY = gy;
            }
        }
        if (!ImGui.isMouseDown(ImGuiMouseButton.Left)) {
            if (dragging) {
                dragging = false;
                if (offX != 0f || offY != 0f) {
                    Map<String, float[]> to = new LinkedHashMap<>();
                    for (String id : selection) {
                        Box b = byId.get(id);
                        if (b != null) {
                            to.put(id, new float[] {Math.max(-100000f, b.x()), b.y()});
                        }
                    }
                    doc.moveNodes(to);
                }
            }
            if (boxing) {
                boxing = false;
                selection.addAll(GraphCanvasMath.boxSelect(hitList, boxX, boxY, gx, gy));
            }
            if (linkFrom != null) {
                Pin target = GraphCanvasMath.hitPin(hitList, gx, gy, pinRadius);
                try {
                    finishLink(doc, linkFrom, detachedFrom, target);
                } catch (IllegalArgumentException e) {
                    error = e.getMessage();
                }
                linkFrom = null;
                detachedFrom = null;
            }
        }
        if (hovered && ImGui.isMouseReleased(ImGuiMouseButton.Right) && !ImGui.isMouseDragging(
                ImGuiMouseButton.Right)) {
            Box box = GraphCanvasMath.hitBox(hitList, gx, gy);
            if (box != null) {
                if (!selection.contains(box.id())) {
                    select(box.id());
                }
                ImGui.openPopup("##nodeMenu");
            } else {
                menuX = gx;
                menuY = gy;
                actions.addNodeMenu(gx, gy);
            }
        }
        if (ImGui.beginPopup("##nodeMenu")) {
            String one = selected();
            GraphDocument.Node n = one == null ? null : doc.node(one);
            if (n != null && ImGui.menuItem(n.enabled() ? "Bypass" : "Turn on", "B")) {
                toggleBypass(doc);
            }
            if (ImGui.menuItem("Duplicate", "Ctrl+D")) {
                duplicate(doc);
            }
            if (ImGui.menuItem("Copy", "Ctrl+C")) {
                copy(doc);
            }
            if (ImGui.menuItem("Delete", "Del")) {
                delete(doc);
            }
            ImGui.endPopup();
        }
        if (hovered && !ImGui.getIO().getWantTextInput()) {
            boolean ctrl = io.getKeyCtrl();
            if (ImGui.isKeyPressed(ImGuiKey.Delete, false) && !readOnly) {
                delete(doc);
            } else if (ctrl && ImGui.isKeyPressed(ImGuiKey.D, false) && !readOnly) {
                duplicate(doc);
            } else if (ctrl && ImGui.isKeyPressed(ImGuiKey.C, false)) {
                copy(doc);
            } else if (ctrl && ImGui.isKeyPressed(ImGuiKey.V, false) && !readOnly) {
                paste(doc);
            } else if (!ctrl && ImGui.isKeyPressed(ImGuiKey.F, false)) {
                frameNext = true;
            } else if (!ctrl && ImGui.isKeyPressed(ImGuiKey.B, false) && !readOnly) {
                toggleBypass(doc);
            }
        }
        if (hovered && linkFrom == null && !dragging) {
            Box box = GraphCanvasMath.hitBox(hitList, gx, gy);
            if (box != null) {
                GraphDocument.Node n = doc.node(box.id());
                StepInfo info = n == null ? null : steps.info(n.type());
                if (n != null && !steps.has(n.type())) {
                    ImGui.setTooltip(n.type() + ": a game's own step (not built in)");
                } else if (info != null && view.zoom < 0.5f) {
                    ImGui.setTooltip(box.id() + " (" + n.type() + ")");
                }
            }
        }
    }

    /**
     * Finishes a link drag: output pin onto an input pin (or the reverse) connects; an input pin's link dragged off
     * onto nothing disconnects; onto another input pin it moves there.
     */
    static void finishLink(GraphDocument doc, Pin from, String detachedFrom, Pin target) {
        if (from.output()) {
            if (target != null && !target.output() && !target.node().equals(from.node())) {
                doc.connect(from.node(), target.node(), target.port());
            }
            return;
        }
        // dragged from an input pin
        if (target == null) {
            if (detachedFrom != null) {
                doc.disconnect(from.node(), from.port());
            }
            return;
        }
        if (target.output()) {
            if (!target.node().equals(from.node())) {
                doc.connect(target.node(), from.node(), from.port());
            }
        } else if (detachedFrom != null && !(target.node().equals(from.node())
                && target.port().equals(from.port()))) {
            doc.disconnect(from.node(), from.port());
            doc.connect(detachedFrom, target.node(), target.port());
        }
    }

    private static Box offset(Box b, float dx, float dy) {
        return new Box(b.id(), b.x() + dx, b.y() + dy, b.w(), b.h(), b.ports(), b.output());
    }

    private static String clip(String s, float width) {
        if (s == null) {
            return "";
        }
        if (ImGui.calcTextSize(s).x <= width) {
            return s;
        }
        String t = s;
        while (t.length() > 1 && ImGui.calcTextSize(t + "...").x > width) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "...";
    }

    /** Draws the minimap; a click or drag in it centres the view there. Returns whether the mouse is over it. */
    private boolean drawMinimap(ImDrawList draw, List<Box> boxes, float x0, float y0, float w, float h, float mx,
            float my, boolean hovered) {
        float[] r = GraphCanvasMath.bounds(boxes);
        if (r == null || w < MINIMAP_W * 2 || h < MINIMAP_H * 2) {
            return false;
        }
        Theme.Palette pal = Theme.palette();
        float mx0 = x0 + w - MINIMAP_W - 8f;
        float my0 = y0 + h - MINIMAP_H - 8f;
        // the area shown: the nodes and the current view
        float vx0 = view.graphX(x0, x0);
        float vy0 = view.graphY(y0, y0);
        float vx1 = view.graphX(x0, x0 + w);
        float vy1 = view.graphY(y0, y0 + h);
        float ax0 = Math.min(r[0], vx0);
        float ay0 = Math.min(r[1], vy0);
        float ax1 = Math.max(r[2], vx1);
        float ay1 = Math.max(r[3], vy1);
        float s = Math.min((MINIMAP_W - 8f) / Math.max(1f, ax1 - ax0), (MINIMAP_H - 8f) / Math.max(1f, ay1 - ay0));
        draw.addRectFilled(mx0, my0, mx0 + MINIMAP_W, my0 + MINIMAP_H, Theme.u32(pal.bg1(), 0.9f), 4f);
        draw.addRect(mx0, my0, mx0 + MINIMAP_W, my0 + MINIMAP_H, Theme.u32(pal.border(), 1f), 4f);
        for (Box b : boxes) {
            float bx = mx0 + 4f + (b.x() - ax0) * s;
            float by = my0 + 4f + (b.y() - ay0) * s;
            draw.addRectFilled(bx, by, bx + Math.max(2f, b.w() * s), by + Math.max(2f, b.h() * s),
                    Theme.u32(selection.contains(b.id()) ? pal.accent() : pal.textDim(), 0.8f));
        }
        draw.addRect(mx0 + 4f + (vx0 - ax0) * s, my0 + 4f + (vy0 - ay0) * s, mx0 + 4f + (vx1 - ax0) * s,
                my0 + 4f + (vy1 - ay0) * s, Theme.u32(pal.accent(), 0.9f));
        boolean over = hovered && mx >= mx0 && mx <= mx0 + MINIMAP_W && my >= my0 && my <= my0 + MINIMAP_H;
        if (over && ImGui.isMouseDown(ImGuiMouseButton.Left) && !dragging && !boxing && linkFrom == null) {
            float gx = ax0 + (mx - mx0 - 4f) / s;
            float gy = ay0 + (my - my0 - 4f) / s;
            view.panX = w / 2f - gx * view.zoom;
            view.panY = h / 2f - gy * view.zoom;
        }
        return over;
    }
}
