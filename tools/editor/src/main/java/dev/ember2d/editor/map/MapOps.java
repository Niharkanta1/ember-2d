package dev.ember2d.editor.map;

import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.io.XmlTree;
import java.util.Objects;

/**
 * Map-wide edits on a {@link MapDocument} (F-056): custom map properties and resizing with an anchor. Each method
 * applies the edit and returns one undoable change. Tile width and height are not edited.
 */
final class MapOps {

    private final MapDocument doc;

    MapOps(MapDocument doc) {
        this.doc = Objects.requireNonNull(doc, "doc");
    }

    /** Sets a custom map property ({@code type} string, bool, int or float), or removes it (value null). */
    MapDocument.Change setProperty(String name, String type, String value) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A property needs a name");
        }
        return doc.edit("Map property " + name, () -> MapDocument.setProperty(doc.root(), name, type, value, 0));
    }

    /**
     * Resizes the map to {@code width × height} tiles. The anchor says where the old content stays: 0 = left/top,
     * 0.5 = centre, 1 = right/bottom. Tiles that fall outside are dropped; objects move with the tiles.
     */
    MapDocument.Change resize(int width, int height, float anchorX, float anchorY) {
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("A map needs at least one tile in each direction");
        }
        int oldW = doc.width();
        int oldH = doc.height();
        int dx = Math.round((width - oldW) * anchorX);
        int dy = Math.round((height - oldH) * anchorY);
        return doc.edit("Resize map", () -> {
            MapDocument.setAttr(doc.root(), "width", Integer.toString(width), "number");
            MapDocument.setAttr(doc.root(), "height", Integer.toString(height), "number");
            for (Object layer : doc.allLayers(doc.root())) {
                if (MapDocument.userData(layer) instanceof MapDocument.Grid g) {
                    int[] gids = new int[width * height];
                    for (int y = 0; y < g.height; y++) {
                        for (int x = 0; x < g.width; x++) {
                            int nx = x + dx;
                            int ny = y + dy;
                            if (nx >= 0 && ny >= 0 && nx < width && ny < height) {
                                gids[ny * width + nx] = g.gids[y * g.width + x];
                            }
                        }
                    }
                    MapDocument.Grid resized = new MapDocument.Grid(width, height, gids, g.encoding, g.compression,
                            g.original);
                    resized.dirty = true;
                    MapDocument.userData(layer, resized);
                    MapDocument.setAttr(layer, "width", Integer.toString(width), "number");
                    MapDocument.setAttr(layer, "height", Integer.toString(height), "number");
                } else if (doc.kind(layer) == MapDocument.LayerKind.OBJECTS) {
                    moveObjects(layer, dx * doc.tileWidth(), dy * doc.tileHeight());
                }
            }
        });
    }

    private static void moveObjects(Object layer, int px, int py) {
        if (px == 0 && py == 0) {
            return;
        }
        if (layer instanceof XmlTree.Element e) {
            for (XmlTree.Element o : e.elements()) {
                if (o.name.equals("object")) {
                    shift(o, "x", px);
                    shift(o, "y", py);
                }
            }
        } else {
            JsonTree.Node objects = ((JsonTree.Node) layer).get("objects");
            if (objects != null && objects.items != null) {
                for (JsonTree.Node o : objects.items) {
                    shift(o, "x", px);
                    shift(o, "y", py);
                }
            }
        }
    }

    private static void shift(Object node, String key, int by) {
        String v = MapDocument.attr(node, key);
        float value = v == null ? 0f : Float.parseFloat(v);
        MapDocument.setAttr(node, key, LayerOps.format(value + by), "number");
    }
}
