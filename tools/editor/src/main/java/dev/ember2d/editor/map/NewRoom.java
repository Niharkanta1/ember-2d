package dev.ember2d.editor.map;

import dev.ember2d.editor.io.XmlTree;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Writes a new room map (F-074, "New Room"): a small Tiled map in {@code assets/rooms/} with a {@code walls} tile
 * layer from a template, a {@code connectors} object layer ({@code spawn = false}) with the template's openings, and
 * one external tileset (use the level's tile source tileset for every room). The wall tile is the tileset's first
 * tile with {@code solid = true} or {@code kind = wall}.
 */
final class NewRoom {

    enum Template {
        /** Walls all round, no openings (add connectors with the Connector tool). */
        CLOSED_BOX,
        /** Walls all round with an opening in the middle of each side. */
        FOUR_DOORS,
        /** Walls above and below, open to the left and right. */
        CORRIDOR
    }

    record NewRoomSpec(String name, int width, int height, Path tileset, Template template, int doorWidth) {
    }

    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_-]*");

    private NewRoom() {
    }

    static List<String> problems(NewRoomSpec s) {
        List<String> out = new ArrayList<>();
        if (s.name() == null || !NAME.matcher(s.name()).matches()) {
            out.add("The name must be lower case letters, digits, '-' or '_' (it becomes map.<name>)");
        }
        if (s.width() < 3 || s.height() < 3 || s.width() > 256 || s.height() > 256) {
            out.add("Width and height must be between 3 and 256 tiles");
        }
        if (s.doorWidth() < 1 || s.doorWidth() > Math.min(s.width(), s.height()) - 2) {
            out.add("The door width must be at least 1 and leave a wall tile on each side");
        }
        if (s.tileset() == null) {
            out.add("Pick a tileset");
        }
        return out;
    }

    /** {@code assets/rooms/<name>.tmx}. */
    static Path fileFor(Path assetsDir, String name) {
        return assetsDir.resolve("rooms").resolve(name + ".tmx");
    }

    static Path create(Path assetsDir, NewRoomSpec spec) throws IOException {
        return create(assetsDir, fileFor(assetsDir, spec.name()), spec);
    }

    /** Writes the room to {@code file} (F-082: a world's room beside its world file). */
    static Path create(Path assetsDir, Path file, NewRoomSpec spec) throws IOException {
        List<String> problems = problems(spec);
        if (!problems.isEmpty()) {
            throw new IOException(String.join("; ", problems));
        }
        if (Files.exists(file)) {
            throw new IOException(MapFiles.relative(assetsDir, file) + " already exists");
        }
        int[] size = MapFiles.tileSize(spec.tileset());
        if (size == null) {
            throw new IOException("Cannot read the tileset " + spec.tileset().getFileName());
        }
        String source = MapFiles.relative(file.getParent(), spec.tileset());
        int wall = wallTile(spec.tileset());
        MapFiles.writeAll(java.util.Map.of(file, tmx(spec, source, size[0], size[1], 1 + wall)
                .getBytes(StandardCharsets.UTF_8)));
        return file;
    }

    /** The local id of the tileset's first wall tile ({@code solid = true} or {@code kind = wall}), else 0. */
    static int wallTile(Path tsx) {
        try {
            XmlTree.Element root = XmlTree.parse(Files.readString(tsx, StandardCharsets.UTF_8), tsx.toString());
            for (XmlTree.Element tile : root.elements()) {
                if (!tile.name.equals("tile")) {
                    continue;
                }
                XmlTree.Element props = tile.child("properties");
                if (props == null) {
                    continue;
                }
                for (XmlTree.Element p : props.elements()) {
                    String name = p.attr("name");
                    String value = p.attrOr("value", p.text());
                    if ("solid".equals(name) && "true".equals(value) || "kind".equals(name) && "wall".equals(value)) {
                        return Integer.parseInt(tile.attr("id"));
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            return 0;
        }
        return 0;
    }

    /** The wall cells of a template (row-major from the top), true for wall. */
    static boolean[] walls(NewRoomSpec s) {
        int w = s.width();
        int h = s.height();
        boolean[] out = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean border = x == 0 || y == 0 || x == w - 1 || y == h - 1;
                if (s.template() == Template.CORRIDOR) {
                    border = y == 0 || y == h - 1;
                }
                out[y * w + x] = border;
            }
        }
        for (int[] door : doors(s)) {
            for (int i = 0; i < door[2]; i++) {
                int x = door[0] + (door[3] == 0 ? 0 : i);
                int y = door[1] + (door[3] == 0 ? i : 0);
                out[y * w + x] = false;
            }
        }
        return out;
    }

    /** The template's openings: {x, y (from the top), length, 0 vertical / 1 horizontal, side 0 L 1 R 2 U 3 D}. */
    static List<int[]> doors(NewRoomSpec s) {
        int w = s.width();
        int h = s.height();
        int d = s.doorWidth();
        int midY = (h - d) / 2;
        int midX = (w - d) / 2;
        List<int[]> out = new ArrayList<>();
        switch (s.template()) {
            case CLOSED_BOX -> { }
            case FOUR_DOORS -> {
                out.add(new int[] {0, midY, d, 0, 0});
                out.add(new int[] {w - 1, midY, d, 0, 1});
                out.add(new int[] {midX, 0, d, 1, 2});
                out.add(new int[] {midX, h - 1, d, 1, 3});
            }
            case CORRIDOR -> {
                int open = h - 2;
                out.add(new int[] {0, 1, open, 0, 0});
                out.add(new int[] {w - 1, 1, open, 0, 1});
            }
        }
        return out;
    }

    static String tmx(NewRoomSpec s, String tilesetSource, int tileWidth, int tileHeight, int wallGid) {
        int w = s.width();
        int h = s.height();
        boolean[] walls = walls(s);
        int[] gids = new int[w * h];
        for (int i = 0; i < gids.length; i++) {
            gids[i] = walls[i] ? wallGid : 0;
        }
        List<int[]> doors = doors(s);
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<map version=\"1.10\" orientation=\"orthogonal\" renderorder=\"right-down\"")
                .append(" width=\"").append(w).append("\" height=\"").append(h).append('"')
                .append(" tilewidth=\"").append(tileWidth).append("\" tileheight=\"").append(tileHeight)
                .append("\" infinite=\"0\" nextlayerid=\"3\" nextobjectid=\"").append(doors.size() + 1)
                .append("\">\n");
        sb.append(" <tileset firstgid=\"1\" source=\"").append(XmlTree.escapeAttr(tilesetSource)).append("\"/>\n");
        sb.append(" <layer id=\"1\" name=\"walls\" width=\"").append(w).append("\" height=\"").append(h)
                .append("\">\n");
        sb.append("  <data encoding=\"csv\">\n").append(TileData.encodeCsv(gids, w)).append("\n</data>\n");
        sb.append(" </layer>\n");
        sb.append(" <objectgroup id=\"2\" name=\"connectors\">\n");
        sb.append("  <properties>\n   <property name=\"spawn\" type=\"bool\" value=\"false\"/>\n  </properties>\n");
        String[] sides = {"left", "right", "up", "down"};
        int id = 1;
        for (int[] door : doors) {
            int x = door[0] * tileWidth;
            int y = door[1] * tileHeight;
            int dw = (door[3] == 0 ? 1 : door[2]) * tileWidth;
            int dh = (door[3] == 0 ? door[2] : 1) * tileHeight;
            sb.append("  <object id=\"").append(id++).append("\" x=\"").append(x).append("\" y=\"").append(y)
                    .append("\" width=\"").append(dw).append("\" height=\"").append(dh).append("\">\n")
                    .append("   <properties>\n    <property name=\"side\" value=\"").append(sides[door[4]])
                    .append("\"/>\n   </properties>\n  </object>\n");
        }
        sb.append(" </objectgroup>\n");
        sb.append("</map>\n");
        return sb.toString();
    }
}
