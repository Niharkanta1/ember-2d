package dev.ember2d.editor.map;

import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * "Re-autotile layer" (F-057): what {@link TerrainPainter#autotile} does on a loaded map, done on the document. Each
 * tile of the terrain layer names its terrain with the tile property {@code terrain}; the whole grid is painted with
 * {@link TerrainPainter#paint} and {@code RandomXS(seed)}, and the output layer's gids are replaced (the layer is
 * added after the terrain layer when missing). One undo step; the terrain layer's visibility in the file is kept.
 */
final class Reautotile {

    private Reautotile() {
    }

    /** Several changes undone and redone as one step. */
    record Compound(String label, List<MapDocument.Change> parts) implements MapDocument.Change {
        @Override
        public void apply(MapDocument document, boolean undo) {
            if (undo) {
                for (int i = parts.size() - 1; i >= 0; i--) {
                    parts.get(i).apply(document, true);
                }
            } else {
                for (MapDocument.Change c : parts) {
                    c.apply(document, false);
                }
            }
        }
    }

    /**
     * Paints the output layer; returns the change, already applied.
     *
     * @throws IllegalArgumentException when the terrain layer is missing or not a tile layer (nothing changes)
     */
    static MapDocument.Change run(MapDocument doc, String terrainLayer, String outLayer, TerrainPainter painter,
                                  int firstGid, long seed) {
        MapDocument.TileLayerRef in = find(doc, terrainLayer);
        if (in == null) {
            throw new IllegalArgumentException("No tile layer \"" + terrainLayer + "\" to autotile");
        }
        if (outLayer == null || outLayer.isBlank() || outLayer.equals(terrainLayer)) {
            throw new IllegalArgumentException("Pick an output layer other than the terrain layer");
        }
        int w = in.width();
        int h = in.height();
        int[] terrain = new int[w * h];
        Map<Integer, Integer> byGid = new HashMap<>();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int gid = doc.gid(in, x, y) & TilePaint.GID_MASK;
                terrain[(h - 1 - y) * w + x] = gid == 0 ? 0 : byGid.computeIfAbsent(gid,
                        g -> terrainOf(doc, g, painter));
            }
        }
        int[] painted = new int[w * h];
        painter.paint(terrain, w, h, firstGid, painted, new RandomXS(seed));

        List<MapDocument.Change> parts = new ArrayList<>();
        String label = "Re-autotile " + outLayer;
        MapDocument.TileLayerRef out = find(doc, outLayer);
        if (out == null) {
            if (doc.layer(outLayer) != null) {
                throw new IllegalArgumentException("\"" + outLayer + "\" is not a tile layer");
            }
            Object terrainNode = doc.layer(terrainLayer);
            Object parent = doc.parentOf(terrainNode);
            String parentPath = parent == null || parent == doc.root() ? "" : doc.pathOf(parent);
            List<Object> siblings = doc.childLayers(parent == null ? doc.root() : parent);
            int index = 0;
            for (int i = 0; i < siblings.size(); i++) {
                if (siblings.get(i) == terrainNode) {
                    index = i + 1;
                }
            }
            String name = outLayer.contains("/") ? outLayer.substring(outLayer.lastIndexOf('/') + 1) : outLayer;
            parts.add(new LayerOps(doc).add(parentPath, index, name, MapDocument.LayerKind.TILES));
            out = find(doc, parentPath.isEmpty() ? name : parentPath + "/" + name);
        }
        int[] idx = new int[w * h];
        int[] gids = new int[w * h];
        for (int y = 0; y < h && y < out.height(); y++) {
            for (int x = 0; x < w && x < out.width(); x++) {
                idx[y * w + x] = y * out.width() + x;
                gids[y * w + x] = painted[(h - 1 - y) * w + x];
            }
        }
        parts.add(doc.setTiles(out, idx, gids, label));
        return new Compound(label, List.copyOf(parts));
    }

    /** The Wang set names of a TSX tileset (empty when it has none or cannot be read). */
    static List<String> wangSets(java.nio.file.Path tsx) {
        List<String> out = new ArrayList<>();
        try {
            dev.ember2d.editor.io.XmlTree.Element root = dev.ember2d.editor.io.XmlTree.parse(
                    java.nio.file.Files.readString(tsx, java.nio.charset.StandardCharsets.UTF_8), tsx.toString());
            dev.ember2d.editor.io.XmlTree.Element sets = root.child("wangsets");
            if (sets != null) {
                for (dev.ember2d.editor.io.XmlTree.Element set : sets.elements()) {
                    if (set.name.equals("wangset") && set.attr("name") != null) {
                        out.add(set.attr("name"));
                    }
                }
            }
        } catch (java.io.IOException | RuntimeException e) {
            return List.of();
        }
        return out;
    }

    private static MapDocument.TileLayerRef find(MapDocument doc, String path) {
        for (MapDocument.TileLayerRef ref : doc.tileLayers()) {
            if (ref.path().equals(path)) {
                return ref;
            }
        }
        return null;
    }

    /** The painter's number for the tile's {@code terrain} property; 0 when it has none or the painter lacks it. */
    private static int terrainOf(MapDocument doc, int gid, TerrainPainter painter) {
        MapDocument.Tileset ts = doc.tilesetOf(gid);
        if (ts == null) {
            return 0;
        }
        String name = TilesetProperties.properties(doc, ts, gid - ts.firstGid()).get("terrain");
        return name == null ? 0 : painter.terrain(name);
    }
}
