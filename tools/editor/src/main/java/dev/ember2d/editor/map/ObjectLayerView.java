package dev.ember2d.editor.map;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.ui.Theme;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiTableFlags;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.List;
import java.util.Locale;

/**
 * The Map tab on an object layer (F-074): objects drawn as outlines with their prefab's sprite, the Select, Point
 * and Rectangle tools (click, box and Shift selection, dragging with tile snap and Ctrl for free, resize handles,
 * arrows, Delete, Ctrl+D, Ctrl+C/X/V) and the object inspector. Every edit goes through {@link MapEditorSession}.
 */
final class ObjectLayerView {

    /** Map pixels to and from the canvas, per layer (offsets and parallax as the tiles are drawn). */
    interface Canvas {
        float[] screen(String layer, float px, float py);

        float[] map(String layer, float sx, float sy);

        /** Screen pixels per map pixel. */
        float zoom();
    }

    private static final int COLOR_OBJECT = color(0.55f, 0.75f, 1f, 0.95f);
    private static final int COLOR_OBJECT_FILL = color(0.55f, 0.75f, 1f, 0.12f);
    private static final int COLOR_OTHER = color(0.75f, 0.75f, 0.75f, 0.7f);
    private static final int COLOR_FAINT = color(1f, 1f, 1f, 0.35f);
    private static final int COLOR_SELECTED = color(0.94f, 0.48f, 0.23f, 1f);
    private static final int COLOR_BOX = color(0.94f, 0.48f, 0.23f, 0.8f);
    private static final int COLOR_NEW = color(0.56f, 0.88f, 0.68f, 0.95f);
    private static final int COLOR_LABEL = color(1f, 1f, 1f, 0.85f);
    private static final int COLOR_SPRITE = color(1f, 1f, 1f, 0.9f);
    private static final float POINT_RADIUS_SCREEN = 7f;
    private static final float HANDLE = 4f;
    private static final String[] PROPERTY_TYPES = {"string", "int", "float", "bool", "color", "file", "object"};

    private final MapEditorSession session;
    private String problem;

    // drags (map pixels of the current layer)
    private float[] pressAt;
    private boolean boxing;
    private boolean moving;
    private float[] moveOffset = {0f, 0f};
    private int resizeHandle = -1;   // 0..7 clockwise from the top-left; -1 none
    private int resizeId;
    private float[] resizeBounds;
    private float[] hoverMap;
    /** Set while an object-reference property waits for a click on the canvas. */
    private String pickingKey;
    private int pickingFor;

    // inspector inputs
    private int inputsFor = -1;
    private int inputsVersion = -1;
    private final ImString nameInput = new ImString(256);
    private final ImString typeInput = new ImString(256);
    private final float[] posInput = new float[2];
    private final float[] sizeInput = new float[2];
    private final java.util.Map<String, ImString> fieldInputs = new java.util.HashMap<>();
    private final ImString newPropName = new ImString(128);
    private final ImInt newPropType = new ImInt();
    private final ImString newPropValue = new ImString(512);
    private final ImString newObjectTypeInput = new ImString(256);

    ObjectLayerView(MapEditorSession session) {
        this.session = session;
    }

    String problem() {
        return problem;
    }

    // ------------------------------------------------------------------ toolbar

    void drawToolbar(MapEditorPanel.Host host) {
        for (MapEditorSession.ObjectTool t : MapEditorSession.ObjectTool.values()) {
            boolean current = session.objectTool() == t;
            if (current) {
                ImGui.pushStyleColor(imgui.flag.ImGuiCol.Button, 0.94f, 0.48f, 0.23f, 0.85f);
            }
            boolean connector = t == MapEditorSession.ObjectTool.RECTANGLE && session.onConnectors();
            String label = connector ? "Connector" : t.label;
            if (ImGui.smallButton(label + "##objtool")) {
                session.objectTool(t);
            }
            if (current) {
                ImGui.popStyleColor();
            }
            ImGui.setItemTooltip(connector ? "Connector (R): drag along an edge; the side is set from the edge"
                    : label + " (" + t.key + ")");
            ImGui.sameLine();
        }
        ImGui.textDisabled("New objects:");
        ImGui.sameLine();
        ImGui.setNextItemWidth(ImGui.getFontSize() * 10f);
        String type = session.newObjectType();
        if (ImGui.beginCombo("##newObjectType", type.isEmpty() ? "(no type)" : type)) {
            if (ImGui.selectable("(no type)", type.isEmpty())) {
                session.newObjectType("");
            }
            for (String id : host.prefabIds()) {
                if (ImGui.selectable(id, id.equals(type))) {
                    session.newObjectType(id);
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("The type (prefab) the Point and Rectangle tools give new objects");
        ImGui.sameLine();
    }

    // ------------------------------------------------------------------ drawing

    /** Every visible object layer's objects; the current layer's in full colour, the others faint. */
    void drawOverlays(ImDrawList draw, Canvas canvas, MapEditorPanel.Host host) {
        String current = session.objectLayer();
        ComponentSchemaDocument schema = host.componentSchema();
        ObjectLayerOps ops = session.objectOps();
        for (String layer : ops.objectLayers()) {
            if (session.hidden(layer)) {
                continue;
            }
            boolean active = layer.equals(current);
            List<Integer> selected = active ? session.selectedIds() : List.of();
            for (MapObjectData o : ops.objects(layer)) {
                MapObjectData shown = active ? preview(o, selected) : o;
                drawObject(draw, canvas, layer, shown, schema, host, active, selected.contains(o.id()));
            }
        }
        if (current == null || hoverMap == null && pressAt == null) {
            return;
        }
        if (boxing && pressAt != null && hoverMap != null) {
            float[] a = canvas.screen(current, pressAt[0], pressAt[1]);
            float[] b = canvas.screen(current, hoverMap[0], hoverMap[1]);
            draw.addRect(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1]),
                    COLOR_BOX, 0f, 0, 1f);
        }
        if (session.objectTool() == MapEditorSession.ObjectTool.RECTANGLE && pressAt != null && hoverMap != null) {
            float[] end = snapped(hoverMap, false);
            float[] a = canvas.screen(current, pressAt[0], pressAt[1]);
            float[] b = canvas.screen(current, end[0], end[1]);
            if (session.onConnectors()) {
                MapDocument doc = session.document();
                RoomView.Connector c = RoomView.connectorFor(pressAt[0], pressAt[1], hoverMap[0], hoverMap[1],
                        doc.width(), doc.height(), doc.tileWidth(), doc.tileHeight());
                a = canvas.screen(current, c.x(), c.y());
                b = canvas.screen(current, c.x() + c.width(), c.y() + c.height());
            }
            draw.addRect(Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1]),
                    COLOR_NEW, 0f, 0, 1.5f);
        }
        if (session.objectTool() == MapEditorSession.ObjectTool.POINT && hoverMap != null && pressAt == null) {
            float[] p = snapped(hoverMap, true);
            float[] s = canvas.screen(current, p[0], p[1]);
            draw.addCircle(s[0], s[1], POINT_RADIUS_SCREEN, COLOR_NEW, 16, 1.5f);
        }
    }

    /** The object as the open drag would leave it. */
    private MapObjectData preview(MapObjectData o, List<Integer> selected) {
        if (moving && selected.contains(o.id()) && o.editable()) {
            return new MapObjectData(o.id(), o.name(), o.type(), o.x() + moveOffset[0], o.y() + moveOffset[1],
                    o.width(), o.height(), o.rotation(), o.shape(), o.properties());
        }
        if (resizeHandle >= 0 && o.id() == resizeId && resizeBounds != null) {
            return new MapObjectData(o.id(), o.name(), o.type(), resizeBounds[0], resizeBounds[1], resizeBounds[2],
                    resizeBounds[3], o.rotation(), o.shape(), o.properties());
        }
        return o;
    }

    private void drawObject(ImDrawList draw, Canvas canvas, String layer, MapObjectData o,
            ComponentSchemaDocument schema, MapEditorPanel.Host host, boolean active, boolean selected) {
        int line = !active ? COLOR_FAINT : selected ? COLOR_SELECTED : o.editable() ? COLOR_OBJECT : COLOR_OTHER;
        drawSprite(draw, canvas, layer, o, schema, host, active);
        float[] a = canvas.screen(layer, o.x(), o.y());
        if (o.point() || o.width() <= 0f && o.height() <= 0f) {
            draw.addCircle(a[0], a[1], POINT_RADIUS_SCREEN * 0.7f, line, 16, selected ? 2.5f : 1.5f);
            draw.addLine(a[0] - 3f, a[1], a[0] + 3f, a[1], line);
            draw.addLine(a[0], a[1] - 3f, a[0], a[1] + 3f, line);
        } else {
            float[] b = canvas.screen(layer, o.x() + o.width(), o.y() + o.height());
            if (active && o.editable()) {
                draw.addRectFilled(a[0], a[1], b[0], b[1], COLOR_OBJECT_FILL);
            }
            draw.addRect(a[0], a[1], b[0], b[1], line, 0f, 0, selected ? 2.5f : 1.5f);
            if (layer.equals(RoomView.CONNECTORS) && o.properties().containsKey("side")) {
                drawOpening(draw, a, b, o.properties().get("side").value(), active ? COLOR_NEW : COLOR_FAINT);
            }
            if (selected && active && o.editable() && session.selectedIds().size() == 1) {
                for (float[] h : handles(a, b)) {
                    draw.addRectFilled(h[0] - HANDLE, h[1] - HANDLE, h[0] + HANDLE, h[1] + HANDLE, COLOR_SELECTED);
                }
            }
        }
        if (active && canvas.zoom() >= 0.75f) {
            String label = o.name().isEmpty() ? o.type() : o.name() + (o.type().isEmpty() ? "" : " : " + o.type());
            if (!label.isEmpty()) {
                draw.addText(a[0] + 4f, a[1] - ImGui.getFontSize() - 2f, COLOR_LABEL, label);
            }
        }
    }

    /** A room connector's opening: an arrow pointing out of the room through its side. */
    private static void drawOpening(ImDrawList draw, float[] a, float[] b, String side, int color) {
        float cx = (a[0] + b[0]) / 2f;
        float cy = (a[1] + b[1]) / 2f;
        float len = Math.max(8f, Math.min(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])) * 0.8f);
        float dx = 0f;
        float dy = 0f;
        switch (side.trim().toLowerCase(Locale.ROOT)) {
            case "left" -> dx = -1f;
            case "right" -> dx = 1f;
            case "up" -> dy = -1f;
            case "down" -> dy = 1f;
            default -> {
                return;
            }
        }
        float tx = cx + dx * len;
        float ty = cy + dy * len;
        draw.addLine(cx - dx * len * 0.3f, cy - dy * len * 0.3f, tx, ty, color, 2f);
        float px = -dy;
        float py = dx;
        draw.addTriangleFilled(tx + dx * 5f, ty + dy * 5f, tx + px * 4f, ty + py * 4f, tx - px * 4f, ty - py * 4f,
                color);
    }

    /** The prefab's sprite at the spawn position (centre bottom of a rectangle, the point itself). */
    private void drawSprite(ImDrawList draw, Canvas canvas, String layer, MapObjectData o,
            ComponentSchemaDocument schema, MapEditorPanel.Host host, boolean active) {
        ObjectInspector.SpriteInfo sprite = ObjectInspector.sprite(schema, o.type());
        if (sprite == null) {
            return;
        }
        TextureRegion region = host.region(sprite.regionId());
        if (region == null) {
            return;
        }
        float ax = o.x() + o.width() / 2f;
        float ay = o.y() + o.height();
        float left = ax - sprite.originX();
        float bottom = ay + sprite.originY();
        float[] tl = canvas.screen(layer, left, bottom - region.getRegionHeight());
        float[] br = canvas.screen(layer, left + region.getRegionWidth(), bottom);
        float u0 = region.getU();
        float u1 = region.getU2();
        float v0 = region.getV();
        float v1 = region.getV2();
        if (sprite.flipX()) {
            float t = u0;
            u0 = u1;
            u1 = t;
        }
        if (sprite.flipY()) {
            float t = v0;
            v0 = v1;
            v1 = t;
        }
        draw.addImage(region.getTexture().getTextureObjectHandle(), tl[0], tl[1], br[0], br[1], u0, v0, u1, v1,
                active ? COLOR_SPRITE : COLOR_FAINT);
    }

    /** Handle centres, clockwise from the top-left: corners and edge middles. */
    private static float[][] handles(float[] a, float[] b) {
        float mx = (a[0] + b[0]) / 2f;
        float my = (a[1] + b[1]) / 2f;
        return new float[][] {{a[0], a[1]}, {mx, a[1]}, {b[0], a[1]}, {b[0], my}, {b[0], b[1]}, {mx, b[1]},
            {a[0], b[1]}, {a[0], my}};
    }

    // ------------------------------------------------------------------ input

    /** Canvas mouse input on an object layer. */
    void handleInput(Canvas canvas, boolean hovered, boolean clicked, boolean space) {
        String layer = session.objectLayer();
        ImGuiIO io = ImGui.getIO();
        hoverMap = hovered || pressAt != null ? canvas.map(layer, io.getMousePosX(), io.getMousePosY()) : null;
        float radius = POINT_RADIUS_SCREEN / Math.max(0.01f, canvas.zoom());
        boolean shift = io.getKeyShift();
        if (hovered && clicked && !space && hoverMap != null) {
            problem = null;
            if (pickingKey != null) {
                pick(radius);
                return;
            }
            switch (session.objectTool()) {
                case SELECT -> pressSelect(canvas, layer, radius, shift);
                case POINT -> run(() -> session.placePoint(snapped(hoverMap, true)[0], snapped(hoverMap, true)[1]));
                case RECTANGLE -> pressAt = snapped(hoverMap, false);
            }
        }
        if (pressAt == null) {
            return;
        }
        boolean down = ImGui.isMouseDown(0);
        if (moving) {
            moveOffset = moveOffset(io.getKeyCtrl());
        } else if (resizeHandle >= 0) {
            resizeBounds = resized(io.getKeyCtrl());
        }
        if (!down) {
            release(shift);
        }
    }

    private void pressSelect(Canvas canvas, String layer, float radius, boolean shift) {
        List<MapObjectData> sel = session.selectedObjects();
        if (sel.size() == 1 && sel.get(0).editable() && !sel.get(0).point() && session.objectEditBlocked() == null) {
            MapObjectData o = sel.get(0);
            float[] a = canvas.screen(layer, o.x(), o.y());
            float[] b = canvas.screen(layer, o.x() + o.width(), o.y() + o.height());
            float[] mouse = {ImGui.getIO().getMousePosX(), ImGui.getIO().getMousePosY()};
            float[][] hs = handles(a, b);
            for (int i = 0; i < hs.length; i++) {
                if (Math.abs(mouse[0] - hs[i][0]) <= HANDLE + 2f && Math.abs(mouse[1] - hs[i][1]) <= HANDLE + 2f) {
                    resizeHandle = i;
                    resizeId = o.id();
                    resizeBounds = new float[] {o.x(), o.y(), o.width(), o.height()};
                    pressAt = hoverMap;
                    return;
                }
            }
        }
        MapObjectData hit = session.objectAt(hoverMap[0], hoverMap[1], radius);
        pressAt = hoverMap;
        if (hit == null) {
            if (!shift) {
                session.clearObjectSelection();
            }
            boxing = true;
            return;
        }
        if (shift) {
            session.clickObject(hoverMap[0], hoverMap[1], radius, true);
        } else if (!session.selectedIds().contains(hit.id())) {
            session.selectObjects(List.of(hit.id()), false);
        }
        moving = session.objectEditBlocked() == null && session.selectedIds().contains(hit.id());
        moveOffset = new float[] {0f, 0f};
    }

    private void release(boolean shift) {
        try {
            if (boxing && hoverMap != null) {
                session.boxSelect(pressAt[0], pressAt[1], hoverMap[0], hoverMap[1], shift);
            } else if (moving) {
                session.moveSelectedObjects(moveOffset[0], moveOffset[1]);
            } else if (resizeHandle >= 0 && resizeBounds != null) {
                MapObjectData o = session.objectOps().object(resizeId);
                if (o != null && (o.x() != resizeBounds[0] || o.y() != resizeBounds[1]
                        || o.width() != resizeBounds[2] || o.height() != resizeBounds[3])) {
                    session.setObjectBounds(resizeId, resizeBounds[0], resizeBounds[1], resizeBounds[2],
                            resizeBounds[3]);
                }
            } else if (session.objectTool() == MapEditorSession.ObjectTool.RECTANGLE && hoverMap != null) {
                if (session.onConnectors()) {
                    session.placeConnector(pressAt[0], pressAt[1], hoverMap[0], hoverMap[1]);
                } else {
                    float[] end = snapped(hoverMap, false);
                    session.placeRectangle(pressAt[0], pressAt[1], end[0], end[1]);
                }
            }
        } catch (IllegalArgumentException e) {
            problem = e.getMessage();
        }
        pressAt = null;
        boxing = false;
        moving = false;
        moveOffset = new float[] {0f, 0f};
        resizeHandle = -1;
        resizeBounds = null;
    }

    /** The drag offset, snapped so the first selected object lands on the tile grid (Ctrl: free). */
    private float[] moveOffset(boolean free) {
        if (hoverMap == null) {
            return moveOffset;
        }
        float dx = hoverMap[0] - pressAt[0];
        float dy = hoverMap[1] - pressAt[1];
        List<MapObjectData> sel = session.selectedObjects();
        if (free || sel.isEmpty()) {
            return new float[] {Math.round(dx), Math.round(dy)};
        }
        MapObjectData anchor = sel.get(0);
        MapDocument doc = session.document();
        boolean half = anchor.point();
        float nx = MapEditorSession.snap(anchor.x() + dx, doc.tileWidth(), half, false);
        float ny = MapEditorSession.snap(anchor.y() + dy, doc.tileHeight(), half, false);
        return new float[] {nx - anchor.x(), ny - anchor.y()};
    }

    private float[] resized(boolean free) {
        MapObjectData o = session.objectOps().object(resizeId);
        if (o == null || hoverMap == null) {
            return resizeBounds;
        }
        MapDocument doc = session.document();
        float mx = free ? Math.round(hoverMap[0]) : MapEditorSession.snap(hoverMap[0], doc.tileWidth(), false, false);
        float my = free ? Math.round(hoverMap[1]) : MapEditorSession.snap(hoverMap[1], doc.tileHeight(), false, false);
        float x0 = o.x();
        float y0 = o.y();
        float x1 = o.x() + o.width();
        float y1 = o.y() + o.height();
        int h = resizeHandle;
        if (h == 0 || h == 6 || h == 7) {
            x0 = Math.min(mx, x1);
        }
        if (h == 2 || h == 3 || h == 4) {
            x1 = Math.max(mx, x0);
        }
        if (h == 0 || h == 1 || h == 2) {
            y0 = Math.min(my, y1);
        }
        if (h == 4 || h == 5 || h == 6) {
            y1 = Math.max(my, y0);
        }
        return new float[] {x0, y0, x1 - x0, y1 - y0};
    }

    private float[] snapped(float[] p, boolean point) {
        boolean free = ImGui.getIO().getKeyCtrl();
        MapDocument doc = session.document();
        if (free) {
            return new float[] {Math.round(p[0]), Math.round(p[1])};
        }
        return new float[] {MapEditorSession.snap(p[0], doc.tileWidth(), point, false),
            MapEditorSession.snap(p[1], doc.tileHeight(), point, false)};
    }

    private void pick(float radius) {
        MapObjectData target = null;
        for (String layer : session.objectOps().objectLayers()) {
            if (session.hidden(layer)) {
                continue;
            }
            for (MapObjectData o : session.objectOps().objects(layer)) {
                if (o.id() != pickingFor && o.contains(hoverMap[0], hoverMap[1], radius)) {
                    target = o;   // the top-most hit on any layer
                }
            }
        }
        if (target == null) {
            problem = "Click an object to reference it (Escape cancels)";
            return;
        }
        int id = target.id();
        String key = pickingKey;
        pickingKey = null;
        run(() -> session.setObjectProperty(pickingFor, key, "object", Integer.toString(id)));
    }

    /** Keys on an object layer (the panel's keyboard focus). */
    void handleKeys(float[] hoverMapPoint) {
        ImGuiIO io = ImGui.getIO();
        boolean ctrl = io.getKeyCtrl();
        if (!ctrl) {
            for (MapEditorSession.ObjectTool t : MapEditorSession.ObjectTool.values()) {
                if (ImGui.isKeyPressed(t.imguiKey, false)) {
                    session.objectTool(t);
                }
            }
            if (ImGui.isKeyPressed(ImGuiKey.Delete, false) || ImGui.isKeyPressed(ImGuiKey.Backspace, false)) {
                run(session::deleteSelectedObjects);
            }
            if (ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
                if (pickingKey != null) {
                    pickingKey = null;
                    problem = null;
                } else {
                    session.clearObjectSelection();
                }
            }
        } else {
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.D)) {
                run(session::duplicateSelectedObjects);
            }
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.C)) {
                session.copyObjects();
            }
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.X)) {
                run(session::cutObjects);
            }
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.V)) {
                float[] at = hoverMapPoint == null ? null : snapped(hoverMapPoint, false);
                run(() -> session.pasteObjects(at));
            }
        }
        // arrows: one tile, Ctrl one pixel
        MapDocument doc = session.document();
        float stepX = ctrl ? 1f : doc.tileWidth();
        float stepY = ctrl ? 1f : doc.tileHeight();
        float dx = 0f;
        float dy = 0f;
        if (ImGui.isKeyPressed(ImGuiKey.LeftArrow, true)) {
            dx -= stepX;
        }
        if (ImGui.isKeyPressed(ImGuiKey.RightArrow, true)) {
            dx += stepX;
        }
        if (ImGui.isKeyPressed(ImGuiKey.UpArrow, true)) {
            dy -= stepY;
        }
        if (ImGui.isKeyPressed(ImGuiKey.DownArrow, true)) {
            dy += stepY;
        }
        if (dx != 0f || dy != 0f) {
            float fx = dx;
            float fy = dy;
            run(() -> session.moveSelectedObjects(fx, fy));
        }
    }

    float[] hoverMap() {
        return hoverMap;
    }

    /** The status line's object part. */
    String status() {
        StringBuilder sb = new StringBuilder();
        if (hoverMap != null) {
            sb.append("   px ").append(Math.round(hoverMap[0])).append(", ").append(Math.round(hoverMap[1]));
        }
        int n = session.selectedIds().size();
        if (n > 0) {
            sb.append("   ").append(n).append(n == 1 ? " object" : " objects").append(" selected");
        }
        if (pickingKey != null) {
            sb.append("   click the object for ").append(pickingKey);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ side panel

    /** The objects of the current layer and the inspector of the selection. */
    void drawSide(MapEditorPanel.Host host) {
        if (problem != null) {
            Theme.error(problem);
        }
        List<MapObjectData> all = session.objects();
        List<Integer> selected = session.selectedIds();
        ImGui.textDisabled(all.size() + (all.size() == 1 ? " object" : " objects")
                + "; click, drag a box or Shift+click to select");
        if (ImGui.beginChild("##objectList", 0f, Math.min(8, Math.max(2, all.size())) * ImGui.getTextLineHeightWithSpacing()
                + 6f, true)) {
            for (int i = all.size() - 1; i >= 0; i--) {
                MapObjectData o = all.get(i);
                String label = "#" + o.id() + "  " + (o.name().isEmpty() ? "" : o.name() + "  ")
                        + (o.type().isEmpty() ? "" : "(" + o.type() + ")")
                        + (o.editable() ? "" : "  [shape, read-only]");
                if (ImGui.selectable(label + "##obj" + o.id(), selected.contains(o.id()))) {
                    session.selectObjects(List.of(o.id()), ImGui.getIO().getKeyShift());
                }
            }
        }
        ImGui.endChild();
        boolean blocked = session.objectEditBlocked() != null;
        ImGui.beginDisabled(blocked || selected.isEmpty());
        if (ImGui.smallButton("Duplicate##obj")) {
            run(session::duplicateSelectedObjects);
        }
        ImGui.setItemTooltip("Copy the selection one tile to the right and down (Ctrl+D)");
        ImGui.sameLine();
        if (ImGui.smallButton("Delete##obj")) {
            run(session::deleteSelectedObjects);
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Copy##obj")) {
            session.copyObjects();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(blocked || !MapEditorSession.hasObjectClipboard());
        if (ImGui.smallButton("Paste##obj")) {
            run(() -> session.pasteObjects(null));
        }
        ImGui.setItemTooltip("Paste copied objects (from this map or another) one tile down and right; Ctrl+V pastes"
                + " at the mouse");
        ImGui.endDisabled();
        if (blocked) {
            ImGui.textDisabled("Not editable: " + session.objectEditBlocked());
        }
        List<MapObjectData> sel = session.selectedObjects();
        if (sel.size() == 1) {
            drawInspector(sel.get(0), host, blocked);
        } else if (sel.size() > 1) {
            ImGui.separator();
            ImGui.text(sel.size() + " objects selected");
            ImGui.textDisabled("Drag or use the arrows to move them together (Ctrl: one pixel).");
        }
    }

    private void drawInspector(MapObjectData o, MapEditorPanel.Host host, boolean blocked) {
        MapDocument doc = session.document();
        if (o.id() != inputsFor || doc.version != inputsVersion) {
            inputsFor = o.id();
            inputsVersion = doc.version;
            nameInput.set(o.name());
            typeInput.set(o.type());
            posInput[0] = o.x();
            posInput[1] = o.y();
            sizeInput[0] = o.width();
            sizeInput[1] = o.height();
            fieldInputs.clear();
        }
        ImGui.separator();
        ImGui.text("Object #" + o.id() + (o.point() ? " (point)" : o.editable() ? " (rectangle)" : ""));
        if (!o.editable()) {
            Theme.warning("This shape is kept as it is; edit it in Tiled. It can be deleted here.");
        }
        ImGui.beginDisabled(blocked);
        ImGui.pushItemWidth(-90f);
        ImGui.inputText("Name##obj", nameInput);
        if (ImGui.isItemDeactivatedAfterEdit() && !nameInput.get().equals(o.name())) {
            String name = nameInput.get().trim();
            run(() -> session.setObjectName(o.id(), name));
        }
        drawTypeCombo(o, host);
        ImGui.beginDisabled(!o.editable());
        ImGui.inputFloat2("Position px", posInput, "%.6g");
        if (ImGui.isItemDeactivatedAfterEdit()) {
            run(() -> session.setObjectBounds(o.id(), posInput[0], posInput[1], o.width(), o.height()));
        }
        ImGui.textDisabled(String.format(Locale.ROOT, "  = tile %s, %s", tiles(o.x(), doc.tileWidth()),
                tiles(o.y(), doc.tileHeight())));
        if (!o.point()) {
            ImGui.inputFloat2("Size px", sizeInput, "%.6g");
            if (ImGui.isItemDeactivatedAfterEdit()) {
                run(() -> session.setObjectBounds(o.id(), o.x(), o.y(), sizeInput[0], sizeInput[1]));
            }
            ImGui.textDisabled(String.format(Locale.ROOT, "  = %s x %s tiles", tiles(o.width(), doc.tileWidth()),
                    tiles(o.height(), doc.tileHeight())));
        }
        if (o.rotation() != 0f) {
            ImGui.textDisabled("Rotation " + ObjectLayerOps.number(o.rotation()) + " degrees (set in Tiled)");
        }
        ImGui.endDisabled();
        ImGui.popItemWidth();
        drawFields(o, host.componentSchema());
        ImGui.endDisabled();
    }

    private static String tiles(float px, int tile) {
        return tile <= 0 ? "?" : ObjectLayerOps.number(px / tile);
    }

    private void drawTypeCombo(MapObjectData o, MapEditorPanel.Host host) {
        String preview = o.type().isEmpty() ? "(no type: not spawned)" : o.type();
        if (ImGui.beginCombo("Type##obj", preview)) {
            if (ImGui.selectable("(no type)", o.type().isEmpty())) {
                run(() -> session.setObjectType(o.id(), ""));
            }
            for (String id : host.prefabIds()) {
                if (ImGui.selectable(id, id.equals(o.type())) && !id.equals(o.type())) {
                    run(() -> session.setObjectType(o.id(), id));
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("The prefab MapSpawner creates for this object");
        ImGui.inputTextWithHint("##typeText", "other type (free text)", typeInput);
        if (ImGui.isItemDeactivatedAfterEdit() && !typeInput.get().trim().equals(o.type())) {
            String t = typeInput.get().trim();
            run(() -> session.setObjectType(o.id(), t));
        }
    }

    private void drawFields(MapObjectData o, ComponentSchemaDocument schema) {
        ObjectInspector.Rows rows = ObjectInspector.rows(o, schema);
        if (rows.problem() != null) {
            ImGui.textDisabled(rows.problem());
        }
        if (!rows.fields().isEmpty()) {
            ImGui.separator();
            ImGui.text("Prefab fields");
            ImGui.textDisabled("Set values override the prefab for this object (Component.field).");
            String component = null;
            for (ObjectInspector.FieldRow row : rows.fields()) {
                if (!row.component().equals(component)) {
                    component = row.component();
                    ImGui.textColored(0.94f, 0.68f, 0.43f, 1f, component);
                }
                drawField(o, row);
            }
        }
        ImGui.separator();
        ImGui.text("Custom properties");
        if (ImGui.beginTable("##objProps", 3, ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingStretchProp)) {
            for (ObjectInspector.CustomRow row : rows.custom()) {
                ImGui.tableNextRow();
                ImGui.tableSetColumnIndex(0);
                ImGui.text(row.name());
                if (ObjectInspector.GATING.contains(row.name())) {
                    ImGui.setItemTooltip("Read by the room runner and the progression check (F-080)");
                }
                ImGui.tableSetColumnIndex(1);
                ImGui.textDisabled(row.type());
                ImGui.tableSetColumnIndex(2);
                ImGui.pushID("prop:" + row.name());
                if (row.type().equals("class")) {
                    ImGui.textDisabled("(class: edit in Tiled)");
                } else {
                    ImString in = fieldInputs.computeIfAbsent("custom:" + row.name(), k -> new ImString(row.value(),
                            512));
                    ImGui.setNextItemWidth(-30f);
                    ImGui.inputText("##v", in);
                    if (ImGui.isItemDeactivatedAfterEdit() && !in.get().equals(row.value())) {
                        String v = in.get();
                        run(() -> session.setObjectProperty(o.id(), row.name(), row.type(), v));
                    }
                    ImGui.sameLine();
                    if (ImGui.smallButton("x")) {
                        run(() -> session.setObjectProperty(o.id(), row.name(), row.type(), null));
                    }
                    ImGui.setItemTooltip("Remove the property");
                }
                ImGui.popID();
            }
            ImGui.endTable();
        }
        ImGui.setNextItemWidth(ImGui.getFontSize() * 7f);
        ImGui.inputTextWithHint("##newPropName", "name", newPropName);
        ImGui.sameLine();
        ImGui.setNextItemWidth(ImGui.getFontSize() * 5f);
        ImGui.combo("##newPropType", newPropType, PROPERTY_TYPES);
        ImGui.sameLine();
        ImGui.setNextItemWidth(ImGui.getFontSize() * 7f);
        ImGui.inputTextWithHint("##newPropValue", "value", newPropValue);
        ImGui.sameLine();
        if (ImGui.smallButton("Add##prop")) {
            String name = newPropName.get().trim();
            String type = PROPERTY_TYPES[newPropType.get()];
            String value = newPropValue.get();
            if (run(() -> session.setObjectProperty(o.id(), name, type, value))) {
                newPropName.set("");
                newPropValue.set("");
            }
        }
    }

    private void drawField(MapObjectData o, ObjectInspector.FieldRow row) {
        ImGui.pushID("field:" + row.key());
        String label = "  " + row.field();
        ImGui.text(label);
        ImGui.sameLine(ImGui.getFontSize() * 9f);
        if (row.problem() != null) {
            ImGui.textDisabled(row.prefabValue() == null ? "(" + row.problem() + ")"
                    : row.prefabValue() + "  (" + row.problem() + ")");
            ImGui.popID();
            return;
        }
        if (row.fromClass()) {
            ImGui.textDisabled("set by the class property " + row.component() + " (Tiled)");
            ImGui.popID();
            return;
        }
        String hint = row.prefabValue() == null ? "" : row.prefabValue();
        float width = ImGui.getContentRegionAvailX() - (row.set() ? ImGui.getFontSize() * 1.8f : 0f);
        switch (row.tiledType()) {
            case "bool" -> {
                boolean value = Boolean.parseBoolean(row.set() ? row.value() : hint);
                if (ImGui.checkbox(row.set() ? "##b" : "(prefab)##b", value)) {
                    run(() -> session.setObjectProperty(o.id(), row.key(), "bool", Boolean.toString(!value)));
                }
            }
            case "object" -> {
                String text = row.set() ? "object #" + row.value() : "(none)";
                ImGui.text(text);
                ImGui.sameLine();
                if (ImGui.smallButton(pickingKey != null && pickingKey.equals(row.key()) ? "Picking..." : "Pick")) {
                    pickingKey = row.key();
                    pickingFor = o.id();
                    problem = null;
                }
                ImGui.setItemTooltip("Then click the object on the canvas (Escape cancels)");
            }
            default -> {
                if (row.kind().equals("ENUM")) {
                    ImGui.setNextItemWidth(width);
                    String preview = row.set() ? row.value() : hint.isEmpty() ? "(prefab)" : hint + " (prefab)";
                    if (ImGui.beginCombo("##e", preview)) {
                        for (String v : row.values()) {
                            if (ImGui.selectable(v, v.equals(row.value()))) {
                                run(() -> session.setObjectProperty(o.id(), row.key(), "string",
                                        ObjectInspector.check(row, v)));
                            }
                        }
                        ImGui.endCombo();
                    }
                } else {
                    ImString in = fieldInputs.computeIfAbsent(row.key(), k -> new ImString(row.set() ? row.value()
                            : "", 512));
                    ImGui.setNextItemWidth(width);
                    ImGui.inputTextWithHint("##t", hint, in);
                    if (ImGui.isItemDeactivatedAfterEdit()) {
                        String v = in.get();
                        if (v.isEmpty()) {
                            if (row.set()) {
                                run(() -> session.setObjectProperty(o.id(), row.key(), row.tiledType(), null));
                            }
                        } else if (!v.equals(row.value())) {
                            run(() -> session.setObjectProperty(o.id(), row.key(), row.tiledType(),
                                    ObjectInspector.check(row, v)));
                        }
                    }
                }
            }
        }
        if (row.set()) {
            ImGui.sameLine();
            if (ImGui.smallButton("x")) {
                run(() -> session.setObjectProperty(o.id(), row.key(), row.tiledType(), null));
            }
            ImGui.setItemTooltip("Use the prefab's value");
        }
        ImGui.popID();
    }

    // ------------------------------------------------------------------ helpers

    private interface Edit {
        boolean run();
    }

    private boolean run(Edit edit) {
        try {
            boolean done = edit.run();
            problem = null;
            return done;
        } catch (IllegalArgumentException e) {
            problem = e.getMessage();
            return false;
        }
    }

    /** Leaves the drags and picking (the layer changed). */
    void reset() {
        pressAt = null;
        boxing = false;
        moving = false;
        resizeHandle = -1;
        resizeBounds = null;
        pickingKey = null;
        hoverMap = null;
    }

    private static int color(float r, float g, float b, float a) {
        return MapEditorPanel.color(r, g, b, a);
    }
}
