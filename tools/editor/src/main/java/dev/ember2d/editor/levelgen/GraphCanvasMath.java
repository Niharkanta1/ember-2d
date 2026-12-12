package dev.ember2d.editor.levelgen;

import java.util.ArrayList;
import java.util.List;

/**
 * The Level Graph canvas's geometry (F-075), without ImGui so it can be tested: the view (zoom and pan), node boxes
 * and pins in graph units, hit tests, box select and frame all. Graph units are the {@code editor.x / y} the file
 * stores; the screen point of a graph point is {@code origin + pan + point * zoom}.
 */
public final class GraphCanvasMath {

    public static final float MIN_ZOOM = 0.25f;
    public static final float MAX_ZOOM = 2f;
    public static final float NODE_W = 160f;
    public static final float HEADER_H = 22f;
    public static final float ROW_H = 16f;
    public static final float PIN_R = 5f;
    /** The output pin's port name in hit results. */
    public static final String OUT = "out";

    private GraphCanvasMath() {
    }

    /** The canvas view: zoom and the pan (screen pixels from the canvas's top-left to graph point 0, 0). */
    public static final class View {
        public float zoom = 1f;
        public float panX = 40f;
        public float panY = 40f;

        public float screenX(float originX, float gx) {
            return originX + panX + gx * zoom;
        }

        public float screenY(float originY, float gy) {
            return originY + panY + gy * zoom;
        }

        public float graphX(float originX, float sx) {
            return (sx - originX - panX) / zoom;
        }

        public float graphY(float originY, float sy) {
            return (sy - originY - panY) / zoom;
        }

        /** Zooms by a factor, keeping the graph point under the screen point (sx, sy) in place. */
        public void zoomAt(float factor, float originX, float originY, float sx, float sy) {
            float gx = graphX(originX, sx);
            float gy = graphY(originY, sy);
            zoom = clampZoom(zoom * factor);
            panX = sx - originX - gx * zoom;
            panY = sy - originY - gy * zoom;
        }

        public void pan(float dx, float dy) {
            panX += dx;
            panY += dy;
        }
    }

    public static float clampZoom(float z) {
        return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, z));
    }

    /** A node's box in graph units. */
    public record Box(String id, float x, float y, float w, float h, List<String> ports, boolean output) {
        public boolean contains(float gx, float gy) {
            return gx >= x && gx <= x + w && gy >= y && gy <= y + h;
        }

        /** An input pin's centre (graph units). */
        public float[] inputPin(int index) {
            return new float[] {x, y + HEADER_H + ROW_H * index + ROW_H / 2f};
        }

        /** The output pin's centre, or null for the output node. */
        public float[] outputPin() {
            return output ? null : new float[] {x + w, y + HEADER_H + ROW_H / 2f};
        }
    }

    /** A pin under a point: the node and the port ({@code in}, {@code a}, {@code b}, or {@link #OUT}). */
    public record Pin(String node, String port) {
        public boolean output() {
            return OUT.equals(port);
        }
    }

    /** The boxes of the nodes, in drawing order (later ones on top). */
    public static List<Box> boxes(List<GraphDocument.Node> nodes) {
        List<Box> out = new ArrayList<>();
        for (GraphDocument.Node n : nodes) {
            if (n.id() == null) {
                continue;
            }
            List<String> ports = n.ports();
            int rows = Math.max(1, ports.size());
            out.add(new Box(n.id(), n.x(), n.y(), NODE_W, HEADER_H + ROW_H * rows + 6f, ports,
                    GraphDocument.OUTPUT.equals(n.type())));
        }
        return out;
    }

    /** The topmost box at a graph point, or null. */
    public static Box hitBox(List<Box> boxes, float gx, float gy) {
        for (int i = boxes.size() - 1; i >= 0; i--) {
            if (boxes.get(i).contains(gx, gy)) {
                return boxes.get(i);
            }
        }
        return null;
    }

    /** The pin within {@code radius} graph units of a point (the nearest), or null. */
    public static Pin hitPin(List<Box> boxes, float gx, float gy, float radius) {
        Pin best = null;
        float bestD = radius * radius;
        for (Box b : boxes) {
            for (int i = 0; i < b.ports().size(); i++) {
                float[] p = b.inputPin(i);
                float d = (p[0] - gx) * (p[0] - gx) + (p[1] - gy) * (p[1] - gy);
                if (d <= bestD) {
                    bestD = d;
                    best = new Pin(b.id(), b.ports().get(i));
                }
            }
            float[] o = b.outputPin();
            if (o != null) {
                float d = (o[0] - gx) * (o[0] - gx) + (o[1] - gy) * (o[1] - gy);
                if (d <= bestD) {
                    bestD = d;
                    best = new Pin(b.id(), OUT);
                }
            }
        }
        return best;
    }

    /** The IDs of the boxes that touch a rectangle (graph units, corners in any order). */
    public static List<String> boxSelect(List<Box> boxes, float x0, float y0, float x1, float y1) {
        float lx = Math.min(x0, x1);
        float hx = Math.max(x0, x1);
        float ly = Math.min(y0, y1);
        float hy = Math.max(y0, y1);
        List<String> out = new ArrayList<>();
        for (Box b : boxes) {
            if (b.x() <= hx && b.x() + b.w() >= lx && b.y() <= hy && b.y() + b.h() >= ly) {
                out.add(b.id());
            }
        }
        return out;
    }

    /** {minX, minY, maxX, maxY} of the boxes, or null when there are none. */
    public static float[] bounds(List<Box> boxes) {
        if (boxes.isEmpty()) {
            return null;
        }
        float[] r = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (Box b : boxes) {
            r[0] = Math.min(r[0], b.x());
            r[1] = Math.min(r[1], b.y());
            r[2] = Math.max(r[2], b.x() + b.w());
            r[3] = Math.max(r[3], b.y() + b.h());
        }
        return r;
    }

    /** Sets the view so every box fits in a canvas of the given size with a margin (F, "frame all"). */
    public static void frameAll(View view, List<Box> boxes, float canvasW, float canvasH) {
        float[] r = bounds(boxes);
        if (r == null) {
            view.zoom = 1f;
            view.panX = 40f;
            view.panY = 40f;
            return;
        }
        float margin = 40f;
        float w = Math.max(1f, r[2] - r[0]);
        float h = Math.max(1f, r[3] - r[1]);
        view.zoom = clampZoom(Math.min(1f, Math.min((canvasW - 2 * margin) / w, (canvasH - 2 * margin) / h)));
        view.panX = (canvasW - w * view.zoom) / 2f - r[0] * view.zoom;
        view.panY = (canvasH - h * view.zoom) / 2f - r[1] * view.zoom;
    }

    /**
     * The cubic Bezier control points of a link from an output pin to an input pin (screen units), bending
     * horizontally: {x0, y0, cx0, cy0, cx1, cy1, x1, y1}.
     */
    public static float[] link(float x0, float y0, float x1, float y1) {
        float bend = Math.max(30f, Math.abs(x1 - x0) * 0.5f);
        return new float[] {x0, y0, x0 + bend, y0, x1 - bend, y1, x1, y1};
    }

    /** A point on a cubic Bezier ({@link #link}) at t. */
    public static float[] bezier(float[] c, float t) {
        float u = 1f - t;
        float a = u * u * u;
        float b = 3 * u * u * t;
        float d = 3 * u * t * t;
        float e = t * t * t;
        return new float[] {a * c[0] + b * c[2] + d * c[4] + e * c[6], a * c[1] + b * c[3] + d * c[5] + e * c[7]};
    }

    /** The distance from a point to a link (sampled), for clicking links. */
    public static float distanceToLink(float[] c, float px, float py) {
        float best = Float.MAX_VALUE;
        float[] prev = bezier(c, 0f);
        for (int i = 1; i <= 24; i++) {
            float[] p = bezier(c, i / 24f);
            best = Math.min(best, segment(px, py, prev[0], prev[1], p[0], p[1]));
            prev = p;
        }
        return best;
    }

    private static float segment(float px, float py, float ax, float ay, float bx, float by) {
        float dx = bx - ax;
        float dy = by - ay;
        float len2 = dx * dx + dy * dy;
        float t = len2 == 0f ? 0f : Math.max(0f, Math.min(1f, ((px - ax) * dx + (py - ay) * dy) / len2));
        float cx = ax + t * dx - px;
        float cy = ay + t * dy - py;
        return (float) Math.sqrt(cx * cx + cy * cy);
    }
}
