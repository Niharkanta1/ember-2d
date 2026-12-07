package dev.ember2d.editor.map;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * A small game folder for the F-057 map tests: {@code tiles.tsx} (64 tiles of 16 px, 8 columns; tile 60 has the
 * property {@code terrain=rock}, tile 61 {@code terrain=dirt}; tiles 0 to 15 form the corner Wang set "ground" with
 * colours 1 dirt and 2 rock, tile id = the rock corners as bits, as kit-procgen's PaintTest), its image, and maps
 * written from layer grids (rows from the top).
 */
final class AutotileFixture {

    static final int ROCK = 61;   // gid of local tile 60
    static final int DIRT = 62;   // gid of local tile 61
    static final int FOREIGN = 64;

    private AutotileFixture() {
    }

    static String tsx() {
        StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<tileset version=\"1.10\" tiledversion=\"1.11.0\" name=\"tiles\" tilewidth=\"16\" tileheight=\"16\""
                + " tilecount=\"64\" columns=\"8\">\n"
                + " <image source=\"tiles.png\" width=\"128\" height=\"128\"/>\n"
                + " <tile id=\"60\">\n  <properties>\n   <property name=\"terrain\" value=\"rock\"/>\n  </properties>\n"
                + " </tile>\n"
                + " <tile id=\"61\">\n  <properties>\n   <property name=\"terrain\" value=\"dirt\"/>\n  </properties>\n"
                + " </tile>\n"
                + " <wangsets>\n  <wangset name=\"ground\" type=\"corner\" tile=\"-1\">\n"
                + "   <wangcolor name=\"dirt\" color=\"#aa7700\" tile=\"-1\" probability=\"1\"/>\n"
                + "   <wangcolor name=\"rock\" color=\"#777777\" tile=\"-1\" probability=\"1\"/>\n");
        for (int id = 0; id < 16; id++) {
            int tr = (id & 1) != 0 ? 2 : 1;
            int br = (id & 2) != 0 ? 2 : 1;
            int bl = (id & 4) != 0 ? 2 : 1;
            int tl = (id & 8) != 0 ? 2 : 1;
            s.append("   <wangtile tileid=\"").append(id).append("\" wangid=\"0,").append(tr).append(",0,").append(br)
                    .append(",0,").append(bl).append(",0,").append(tl).append("\"/>\n");
        }
        return s.append("  </wangset>\n </wangsets>\n</tileset>\n").toString();
    }

    /** Writes the tileset, its image and a map with the given tile layers (name → gids, rows from the top). */
    static Path write(Path dir, int width, int height, Map<String, int[]> layers) throws IOException {
        Files.writeString(dir.resolve("tiles.tsx"), tsx(), StandardCharsets.UTF_8);
        ImageIO.write(new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB), "png",
                dir.resolve("tiles.png").toFile());
        StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<map version=\"1.10\" tiledversion=\"1.11.0\" orientation=\"orthogonal\" renderorder=\"right-down\""
                + " width=\"" + width + "\" height=\"" + height + "\" tilewidth=\"16\" tileheight=\"16\" infinite=\"0\""
                + " nextlayerid=\"" + (layers.size() + 1) + "\" nextobjectid=\"1\">\n"
                + " <tileset firstgid=\"1\" source=\"tiles.tsx\"/>\n");
        int id = 1;
        for (Map.Entry<String, int[]> e : layers.entrySet()) {
            s.append(" <layer id=\"").append(id++).append("\" name=\"").append(e.getKey()).append("\" width=\"")
                    .append(width).append("\" height=\"").append(height).append("\">\n  <data encoding=\"csv\">\n");
            int[] g = e.getValue();
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    s.append(g[y * width + x]);
                    if (x < width - 1 || y < height - 1) {
                        s.append(',');
                    }
                }
                s.append('\n');
            }
            s.append("</data>\n </layer>\n");
        }
        s.append("</map>\n");
        Path map = dir.resolve("map.tmx");
        Files.writeString(map, s.toString(), StandardCharsets.UTF_8);
        return map;
    }

    static Map<String, int[]> layers(Object... nameThenGids) {
        Map<String, int[]> out = new LinkedHashMap<>();
        for (int i = 0; i < nameThenGids.length; i += 2) {
            out.put((String) nameThenGids[i], (int[]) nameThenGids[i + 1]);
        }
        return out;
    }

    static MapDocument.TileLayerRef layer(MapDocument doc, String path) {
        for (MapDocument.TileLayerRef ref : doc.tileLayers()) {
            if (ref.path().equals(path)) {
                return ref;
            }
        }
        return null;
    }
}
