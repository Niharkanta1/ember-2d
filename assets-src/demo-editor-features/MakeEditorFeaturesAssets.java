import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.TreeSet;
import javax.imageio.ImageIO;

/**
 * Generates the sample assets of demo-editor-features: tilesets for every autotile layout, their tables, maps painted
 * with them, and the animation art. Run from the repository root:
 * {@code java assets-src/demo-editor-features/MakeEditorFeaturesAssets.java}
 *
 * <p>Original art is drawn here. The Pixel Adventure pieces (terrain, Ninja Frog, fruits; CC0, by Pixel Frog) are
 * copied from {@code assets/platformer-pixel-adventure}. The tile-shapes sample is copied from demo-tile-shapes.
 * The clip sets and state machines are written by hand (anim/), except frog.clips.json, which the makeClips task
 * writes from gfx/frog.
 *
 * <p>Maps are painted with the same rules as the game's TerrainPainter; MapsTest checks that they match it.
 */
public final class MakeEditorFeaturesAssets {

    static final Path OUT = Path.of("demos/demo-editor-features/core/assets");
    static final Path PIXEL = Path.of("assets/platformer-pixel-adventure");
    static final int T = 16;

    public static void main(String[] args) throws IOException {
        Files.createDirectories(OUT.resolve("maps"));
        Files.createDirectories(OUT.resolve("tiles"));
        Files.createDirectories(OUT.resolve("gfx/frog"));
        Files.createDirectories(OUT.resolve("anim"));
        Files.createDirectories(OUT.resolve("aseprite"));
        edge16();
        corner15();
        blob47();
        terrain();
        showcase();
        shapes();
        frog();
        items();
        torch();
        chest();
        System.out.println("Wrote " + OUT);
    }

    // ------------------------------------------------------------------ shared helpers

    static int rgb(int r, int g, int b) {
        return 0xFF000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    /** A fixed pseudo-random 0..99 per pixel, so speckles have no visible pattern and tiles stay reproducible. */
    static int hash(int x, int y, int salt) {
        int h = x * 374761393 + y * 668265263 + salt * 982451653;
        h = (h ^ (h >>> 13)) * 1274126177;
        return Math.floorMod(h ^ (h >>> 16), 100);
    }

    static int shade(int argb, int d) {
        return rgb(((argb >> 16) & 255) + d, ((argb >> 8) & 255) + d, (argb & 255) + d);
    }

    static void png(BufferedImage img, String rel) throws IOException {
        ImageIO.write(img, "png", OUT.resolve(rel).toFile());
    }

    static void text(String rel, String s) throws IOException {
        Files.writeString(OUT.resolve(rel), s.replace("\r\n", "\n"), StandardCharsets.UTF_8);
    }

    /** A terrain grid from rows of text: '#' is the terrain (or terrain 2 when {@code two}), '.' nothing. */
    static int[][] grid(String... rows) {
        int[][] g = new int[rows.length][rows[0].length()];
        for (int y = 0; y < rows.length; y++) {
            for (int x = 0; x < rows[y].length(); x++) {
                char c = rows[y].charAt(x);
                g[y][x] = c == '#' ? 1 : c == '+' ? 2 : 0;
            }
        }
        return g;
    }

    /** The terrain at a cell, row 0 at the top; outside the grid the cell's own terrain, as the painter does. */
    static int at(int[][] g, int x, int y, int outside) {
        if (y < 0 || y >= g.length || x < 0 || x >= g[0].length) {
            return outside;
        }
        return g[y][x];
    }

    /** wang16 mask: N 1, E 2, S 4, W 8 (N is the row above). */
    static int mask16(int[][] g, int x, int y) {
        int t = g[y][x];
        int m = 0;
        m |= at(g, x, y - 1, t) == t ? 1 : 0;
        m |= at(g, x + 1, y, t) == t ? 2 : 0;
        m |= at(g, x, y + 1, t) == t ? 4 : 0;
        m |= at(g, x - 1, y, t) == t ? 8 : 0;
        return m;
    }

    /** blob47 mask: N 1, NE 2, E 4, SE 8, S 16, SW 32, W 64, NW 128, corners only with both edges. */
    static int mask47(int[][] g, int x, int y) {
        int t = g[y][x];
        int[] dx = {0, 1, 1, 1, 0, -1, -1, -1};
        int[] dy = {-1, -1, 0, 1, 1, 1, 0, -1};
        int m = 0;
        for (int d = 0; d < 8; d++) {
            if (at(g, x + dx[d], y + dy[d], t) == t) {
                m |= 1 << d;
            }
        }
        return reduce(m);
    }

    static int reduce(int m) {
        int[][] corners = {{2, 1, 4}, {8, 4, 16}, {32, 16, 64}, {128, 64, 1}};
        for (int[] c : corners) {
            if ((m & c[0]) != 0 && ((m & c[1]) == 0 || (m & c[2]) == 0)) {
                m &= ~c[0];
            }
        }
        return m;
    }

    static List<Integer> blobMasks() {
        TreeSet<Integer> s = new TreeSet<>();
        for (int m = 0; m < 256; m++) {
            s.add(reduce(m));
        }
        return new ArrayList<>(s);
    }

    static String csv(int[][] gids) {
        StringBuilder sb = new StringBuilder();
        for (int y = 0; y < gids.length; y++) {
            for (int x = 0; x < gids[y].length; x++) {
                sb.append(gids[y][x]);
                if (y < gids.length - 1 || x < gids[y].length - 1) {
                    sb.append(',');
                }
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    static String layer(int id, String name, int[][] gids, String extra, String props) {
        return " <layer id=\"" + id + "\" name=\"" + name + "\" width=\"" + gids[0].length + "\" height=\""
                + gids.length + "\"" + extra + ">\n" + (props == null ? "" : props)
                + "  <data encoding=\"csv\">\n" + csv(gids) + "</data>\n </layer>\n";
    }

    static String mapHeader(String comment, int w, int h, int nextLayer, int nextObject) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!-- " + comment + " -->\n"
                + "<map version=\"1.10\" tiledversion=\"1.11.0\" orientation=\"orthogonal\" renderorder=\"right-down\""
                + " width=\"" + w + "\" height=\"" + h + "\" tilewidth=\"16\" tileheight=\"16\" infinite=\"0\""
                + " nextlayerid=\"" + nextLayer + "\" nextobjectid=\"" + nextObject + "\">\n";
    }

    static int[][] fill(int w, int h, int gid) {
        int[][] g = new int[h][w];
        for (int[] row : g) {
            java.util.Arrays.fill(row, gid);
        }
        return g;
    }

    static final String[] BITMASK_SHAPES = {
        "........................",
        ".####.......#...........",
        ".####.......#....###....",
        ".####.....#####..#.#....",
        "............#....###....",
        "..#.........#...........",
        "..#....######...........",
        "..###..######....##.....",
        "..#....##..##....##.....",
        "..#....######.......#...",
        ".......######..#######..",
        "...................#....",
        ".#.#.#.............#....",
        "........................",
    };

    // ------------------------------------------------------------------ wang16: a stone path, 16 tiles + floor

    static void edge16() throws IOException {
        int cols = 4;
        int rows = 5;
        BufferedImage img = new BufferedImage(cols * T, rows * T, BufferedImage.TYPE_INT_ARGB);
        int stone = rgb(150, 152, 165);
        int edge = rgb(58, 56, 72);
        Random r = new Random(16);
        for (int m = 0; m < 16; m++) {
            boolean n = (m & 1) != 0;
            boolean e = (m & 2) != 0;
            boolean s = (m & 4) != 0;
            boolean w = (m & 8) != 0;
            int ox = (m % cols) * T;
            int oy = (m / cols) * T;
            for (int y = 0; y < T; y++) {
                for (int x = 0; x < T; x++) {
                    if (!path(x, y, n, e, s, w)) {
                        continue;
                    }
                    boolean border = !path(x - 1, y, n, e, s, w) || !path(x + 1, y, n, e, s, w)
                            || !path(x, y - 1, n, e, s, w) || !path(x, y + 1, n, e, s, w);
                    int c = border ? edge : shade(stone, r.nextInt(3) == 0 ? -14 : (x + y) % 7 == 0 ? 10 : 0);
                    img.setRGB(ox + x, oy + y, c);
                }
            }
        }
        // tile 16: the floor under the path
        int floor = rgb(44, 40, 52);
        for (int y = 0; y < T; y++) {
            for (int x = 0; x < T; x++) {
                img.setRGB(x, 4 * T + y, r.nextInt(9) == 0 ? shade(floor, 12) : floor);
            }
        }
        png(img, "maps/edge16.png");
        text("maps/edge16.tsx", """
                <?xml version="1.0" encoding="UTF-8"?>
                <!-- wang16 sample: tile id = mask (N 1, E 2, S 4, W 8); tile 15 is the terrain's marker, tile 16 the
                     floor. Table: tiles/edge16.autotile.json. -->
                <tileset version="1.10" tiledversion="1.11.0" name="edge16" tilewidth="16" tileheight="16" tilecount="20" columns="4">
                 <image source="edge16.png" width="64" height="80"/>
                 <tile id="15">
                  <properties>
                   <property name="terrain" value="path"/>
                  </properties>
                 </tile>
                </tileset>
                """);
        StringBuilder table = new StringBuilder("{\n \"version\": 1,\n \"layout\": \"wang16\",\n \"terrain\": \"path\",\n \"tiles\": {\n");
        for (int m = 0; m < 16; m++) {
            table.append("  \"").append(m).append("\": ").append(m).append(m < 15 ? ",\n" : "\n");
        }
        table.append(" }\n}\n");
        text("tiles/edge16.autotile.json", table.toString());
        // wang16 suits one-wide paths: every crossing, bend, end and lone cell has its own tile
        int[][] g = grid(
                "........................",
                ".#########.......#......",
                ".#.......#.......#......",
                ".#...#####...#########..",
                ".#...#.......#...#...#..",
                ".#...#...#...#...#...#..",
                ".#####...#...#####...#..",
                ".....#...#.......#...#..",
                ".....#####.......#####..",
                ".........#..............",
                "..#......#######..###.#.",
                ".###.....#.....#...#....",
                "..#......#.....#..###...",
                "........................");
        int[][] terrain = new int[g.length][g[0].length];
        int[][] ground = new int[g.length][g[0].length];
        for (int y = 0; y < g.length; y++) {
            for (int x = 0; x < g[0].length; x++) {
                if (g[y][x] == 1) {
                    terrain[y][x] = 1 + 15;
                    ground[y][x] = 1 + mask16(g, x, y);
                }
            }
        }
        text("maps/edge16.tmx", mapHeader("wang16 sample: \"terrain\" holds the rough shape (tile 15, terrain=path);"
                + " \"ground\" is it painted with tiles/edge16.autotile.json (Layers > Re-autotile gives the same).",
                24, 14, 4, 1)
                + " <tileset firstgid=\"1\" source=\"edge16.tsx\"/>\n"
                + layer(1, "floor", fill(24, 14, 17), "", null)
                + layer(2, "terrain", terrain, " visible=\"0\"", null)
                + layer(3, "ground", ground, "", null)
                + "</map>\n");
    }

    static boolean path(int x, int y, boolean n, boolean e, boolean s, boolean w) {
        int a = 3;
        int b = 12;
        boolean midX = x >= a && x <= b;
        boolean midY = y >= a && y <= b;
        return (midX && midY) || (n && midX && y < a) || (s && midX && y > b) || (w && midY && x < a)
                || (e && midY && x > b);
    }

    // ------------------------------------------------------------------ corner: grass over dirt, 15 + 1 tiles

    static void corner15() throws IOException {
        BufferedImage img = new BufferedImage(4 * T, 4 * T, BufferedImage.TYPE_INT_ARGB);
        int dirt = rgb(146, 98, 60);
        int grass = rgb(92, 168, 70);
        for (int id = 0; id < 16; id++) {
            // bits: top-left 1, top-right 2, bottom-right 4, bottom-left 8 (set = grass)
            float tl = (id & 1) != 0 ? 1f : 0f;
            float tr = (id & 2) != 0 ? 1f : 0f;
            float br = (id & 4) != 0 ? 1f : 0f;
            float bl = (id & 8) != 0 ? 1f : 0f;
            int ox = (id % 4) * T;
            int oy = (id / 4) * T;
            for (int y = 0; y < T; y++) {
                for (int x = 0; x < T; x++) {
                    float u = (x + 0.5f) / T;
                    float v = (y + 0.5f) / T;
                    float g = value(tl, tr, br, bl, u, v, x, y);
                    int c;
                    if (g > 0.5f) {
                        boolean rim = value(tl, tr, br, bl, u, v + 1f / T, x, y + 1) <= 0.5f
                                || value(tl, tr, br, bl, u + 1f / T, v, x + 1, y) <= 0.5f
                                || value(tl, tr, br, bl, u - 1f / T, v, x - 1, y) <= 0.5f;
                        int n = hash(x, y, 3);
                        c = rim ? shade(grass, -38) : n < 10 ? shade(grass, 20) : n < 18 ? shade(grass, -12) : grass;
                    } else {
                        int n = hash(x, y, 5);
                        c = n < 9 ? shade(dirt, -22) : n < 15 ? shade(dirt, 14) : dirt;
                    }
                    img.setRGB(ox + x, oy + y, c);
                }
            }
        }
        png(img, "maps/corner15.png");
        StringBuilder tsx = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8"?>
                <!-- Corner Wang set sample (the "2x2" style: 15 grass tiles plus all-dirt). Tile id bits: top-left 1,
                     top-right 2, bottom-right 4, bottom-left 8 = grass. Tiles 0 and 15 are the terrain markers. -->
                <tileset version="1.10" tiledversion="1.11.0" name="corner15" tilewidth="16" tileheight="16" tilecount="16" columns="4">
                 <image source="corner15.png" width="64" height="64"/>
                 <tile id="0">
                  <properties>
                   <property name="terrain" value="dirt"/>
                  </properties>
                 </tile>
                 <tile id="15">
                  <properties>
                   <property name="terrain" value="grass"/>
                  </properties>
                 </tile>
                 <wangsets>
                  <wangset name="meadow" type="corner" tile="-1">
                   <wangcolor name="dirt" color="#92623c" tile="0" probability="1"/>
                   <wangcolor name="grass" color="#5ca846" tile="15" probability="1"/>
                """);
        for (int id = 0; id < 16; id++) {
            int tl = (id & 1) != 0 ? 2 : 1;
            int tr = (id & 2) != 0 ? 2 : 1;
            int br = (id & 4) != 0 ? 2 : 1;
            int bl = (id & 8) != 0 ? 2 : 1;
            tsx.append("   <wangtile tileid=\"").append(id).append("\" wangid=\"0,").append(tr).append(",0,")
                    .append(br).append(",0,").append(bl).append(",0,").append(tl).append("\"/>\n");
        }
        tsx.append("  </wangset>\n </wangsets>\n</tileset>\n");
        text("maps/corner15.tsx", tsx.toString());

        int[][] g = grid(
                "........................",
                "..+++.........+.........",
                "..+++........+++........",
                "..+++.........+.........",
                "...........+............",
                "......++++......++......",
                "......++++......++......",
                "......++++..............",
                "...+..........+++++.....",
                "..............+...+.....",
                "..++..........+++++.....",
                "..++....................",
                ".........+..+...........",
                "........................");
        int[][] terrain = new int[g.length][g[0].length];
        int[][] ground = new int[g.length][g[0].length];
        for (int y = 0; y < g.length; y++) {
            for (int x = 0; x < g[0].length; x++) {
                int t = g[y][x] == 2 ? 2 : 1;
                g[y][x] = t;
            }
        }
        for (int y = 0; y < g.length; y++) {
            for (int x = 0; x < g[0].length; x++) {
                int t = g[y][x];
                terrain[y][x] = 1 + (t == 2 ? 15 : 0);
                // a corner takes the highest terrain of its four cells (row 0 is the top)
                int tl = Math.max(Math.max(t, at(g, x - 1, y, t)), Math.max(at(g, x, y - 1, t), at(g, x - 1, y - 1, t)));
                int tr = Math.max(Math.max(t, at(g, x + 1, y, t)), Math.max(at(g, x, y - 1, t), at(g, x + 1, y - 1, t)));
                int br = Math.max(Math.max(t, at(g, x + 1, y, t)), Math.max(at(g, x, y + 1, t), at(g, x + 1, y + 1, t)));
                int bl = Math.max(Math.max(t, at(g, x - 1, y, t)), Math.max(at(g, x, y + 1, t), at(g, x - 1, y + 1, t)));
                int id = (tl == 2 ? 1 : 0) | (tr == 2 ? 2 : 0) | (br == 2 ? 4 : 0) | (bl == 2 ? 8 : 0);
                ground[y][x] = 1 + id;
            }
        }
        text("maps/corner15.tmx", mapHeader("Corner Wang set sample: \"terrain\" holds dirt and grass (tiles 0 and 15);"
                + " \"ground\" is it painted with the \"meadow\" Wang set of corner15.tsx (Layers > Re-autotile).",
                24, 14, 3, 1)
                + " <tileset firstgid=\"1\" source=\"corner15.tsx\"/>\n"
                + layer(1, "terrain", terrain, " visible=\"0\"", null)
                + layer(2, "ground", ground, "", null)
                + "</map>\n");
    }

    static float value(float tl, float tr, float br, float bl, float u, float v, int x, int y) {
        float top = tl + (tr - tl) * u;
        float bottom = bl + (br - bl) * u;
        float g = top + (bottom - top) * v;
        // a wobble that is zero on the tile's border, so neighbouring tiles always meet
        float wobble = 0.1f * (float) (Math.sin(Math.PI * u) * Math.sin(Math.PI * v)
                * Math.sin(u * 7.0 + v * 4.0));
        return g + wobble;
    }

    // ------------------------------------------------------------------ blob47: a pond, 47 tiles + 2 variants + grass

    static void blob47() throws IOException {
        List<Integer> masks = blobMasks();
        int cols = 8;
        int rows = 7;
        BufferedImage img = new BufferedImage(cols * T, rows * T, BufferedImage.TYPE_INT_ARGB);
        int water = rgb(52, 116, 196);
        int sand = rgb(226, 204, 142);
        for (int i = 0; i < masks.size() + 2; i++) {
            int m = i < masks.size() ? masks.get(i) : 255;
            int ox = (i % cols) * T;
            int oy = (i / cols) * T;
            for (int y = 0; y < T; y++) {
                for (int x = 0; x < T; x++) {
                    if (!pond(x, y, m)) {
                        continue;
                    }
                    boolean shore = false;
                    for (int d = 1; d <= 2 && !shore; d++) {
                        shore = !pond(x - d, y, m) || !pond(x + d, y, m) || !pond(x, y - d, m) || !pond(x, y + d, m);
                    }
                    int c = shore ? sand : hash(x, y, 11) < 8 ? shade(water, 26) : water;
                    img.setRGB(ox + x, oy + y, c);
                }
            }
            if (i == masks.size()) {            // variant: a lily pad
                for (int y = 5; y < 10; y++) {
                    for (int x = 5; x < 11; x++) {
                        if ((x - 7.5) * (x - 7.5) + (y - 7) * (y - 7) < 7 && !(x == 8 && y < 7)) {
                            img.setRGB(ox + x, oy + y, rgb(70, 160, 64));
                        }
                    }
                }
            } else if (i == masks.size() + 1) { // variant: a sparkle
                int[][] p = {{7, 5}, {6, 6}, {7, 6}, {8, 6}, {7, 7}, {11, 10}};
                for (int[] q : p) {
                    img.setRGB(ox + q[0], oy + q[1], rgb(220, 240, 255));
                }
            }
        }
        // tile 49: grass under the pond
        int grass = rgb(84, 160, 66);
        int ox = (49 % cols) * T;
        int oy = (49 / cols) * T;
        for (int y = 0; y < T; y++) {
            for (int x = 0; x < T; x++) {
                img.setRGB(ox + x, oy + y, hash(x, y, 13) < 14 ? shade(grass, -20) : grass);
            }
        }
        png(img, "maps/blob47.png");
        int full = masks.indexOf(255);
        text("maps/blob47.tsx", """
                <?xml version="1.0" encoding="UTF-8"?>
                <!-- blob47 sample: tiles 0-46 are the 47 masks in increasing order, 47 and 48 are variants of the
                     full tile (46, the terrain's marker), 49 is grass. Table: tiles/blob47.autotile.json. -->
                <tileset version="1.10" tiledversion="1.11.0" name="blob47" tilewidth="16" tileheight="16" tilecount="56" columns="8">
                 <image source="blob47.png" width="128" height="112"/>
                 <tile id="%d">
                  <properties>
                   <property name="terrain" value="water"/>
                  </properties>
                 </tile>
                </tileset>
                """.formatted(full));
        StringBuilder table = new StringBuilder("{\n \"version\": 1,\n \"layout\": \"blob47\",\n \"terrain\": \"water\",\n \"tiles\": {\n");
        for (int i = 0; i < masks.size(); i++) {
            int m = masks.get(i);
            table.append("  \"").append(m).append("\": ");
            if (m == 255) {
                table.append("{\"tiles\": [").append(i).append(", 47, 48], \"weights\": [6, 1, 1]}");
            } else {
                table.append(i);
            }
            table.append(i < masks.size() - 1 ? ",\n" : "\n");
        }
        table.append(" }\n}\n");
        text("tiles/blob47.autotile.json", table.toString());

        int[][] g = grid(
                "........................",
                ".#######.......####.....",
                ".#######......######....",
                ".##...##......######....",
                ".##.#.##.......####.....",
                ".##...##..........#.....",
                ".#######...#......#.....",
                ".###.###..###...#####...",
                "...........#....#####...",
                "..####..........##.##...",
                "..#..#...#.#....#####...",
                "..####....#.............",
                ".........#.#..#######...",
                "........................");
        int[][] terrain = new int[g.length][g[0].length];
        int[][] painted = new int[g.length][g[0].length];
        int fulls = 0;
        for (int y = 0; y < g.length; y++) {
            for (int x = 0; x < g[0].length; x++) {
                if (g[y][x] == 1) {
                    terrain[y][x] = 1 + full;
                    int m = mask47(g, x, y);
                    int id = masks.indexOf(m);
                    if (m == 255) {                 // the variants, for show; the game picks them at random
                        fulls++;
                        id = fulls % 4 == 1 ? 47 : fulls % 4 == 3 ? 48 : id;
                    }
                    painted[y][x] = 1 + id;
                }
            }
        }
        text("maps/blob47.tmx", mapHeader("blob47 sample: \"terrain\" holds the pond's rough shape (tile " + full
                + ", terrain=water); \"water\" is it painted with tiles/blob47.autotile.json. The full tile's variants"
                + " are chosen at random, so Re-autotile may place them elsewhere.", 24, 14, 4, 1)
                + " <tileset firstgid=\"1\" source=\"blob47.tsx\"/>\n"
                + layer(1, "grass", fill(24, 14, 50), "", null)
                + layer(2, "terrain", terrain, " visible=\"0\"", null)
                + layer(3, "water", painted, "", null)
                + "</map>\n");
    }

    /** Pond pixels for a blob47 mask: the centre, the sides that connect, the corners whose edges and diagonal do. */
    static boolean pond(int x, int y, int m) {
        int b = 3;
        int zx = x < b ? 0 : x > T - 1 - b ? 2 : 1;
        int zy = y < b ? 0 : y > T - 1 - b ? 2 : 1;
        boolean n = (m & 1) != 0;
        boolean ne = (m & 2) != 0;
        boolean e = (m & 4) != 0;
        boolean se = (m & 8) != 0;
        boolean s = (m & 16) != 0;
        boolean sw = (m & 32) != 0;
        boolean w = (m & 64) != 0;
        boolean nw = (m & 128) != 0;
        return switch (zy * 3 + zx) {
            case 0 -> nw;
            case 1 -> n;
            case 2 -> ne;
            case 3 -> w;
            case 4 -> true;
            case 5 -> e;
            case 6 -> sw;
            case 7 -> s;
            default -> se;
        };
    }

    // ------------------------------------------------------------------ Pixel Adventure terrain: the 3x3 "simple" style

    /** Pixel Adventure's grass block (tiles 6-8, 28-30, 50-52): top-left, top, top-right / left, centre, right / ... */
    static final int[][] BLOCK = {{6, 7, 8}, {28, 29, 30}, {50, 51, 52}};

    static void terrain() throws IOException {
        Files.copy(PIXEL.resolve("Terrain/Terrain (16x16).png"), OUT.resolve("maps/terrain.png"),
                StandardCopyOption.REPLACE_EXISTING);
        StringBuilder tsx = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8"?>
                <!-- Pixel Adventure terrain (CC0, Pixel Frog). The grass block's 9 tiles are solid; tile 29 is the
                     "grass" terrain's marker. Table: tiles/simple13.autotile.json. -->
                <tileset version="1.10" tiledversion="1.11.0" name="terrain" tilewidth="16" tileheight="16" tilecount="242" columns="22">
                 <image source="terrain.png" width="352" height="176"/>
                """);
        for (int[] row : BLOCK) {
            for (int id : row) {
                tsx.append(" <tile id=\"").append(id).append("\">\n  <properties>\n");
                if (id == 29) {
                    tsx.append("   <property name=\"terrain\" value=\"grass\"/>\n");
                }
                tsx.append("   <property name=\"solid\" type=\"bool\" value=\"true\"/>\n  </properties>\n </tile>\n");
            }
        }
        tsx.append("</tileset>\n");
        text("maps/terrain.tsx", tsx.toString());

        // blob47 with the 9 block tiles reused; masks with both opposite sides open have no tile and use the fill
        StringBuilder table = new StringBuilder("{\n \"version\": 1,\n \"layout\": \"blob47\",\n \"terrain\": \"grass\",\n"
                + " \"fill\": 29,\n \"tiles\": {\n");
        List<String> entries = new ArrayList<>();
        for (int m : blobMasks()) {
            int id = simple(m);
            if (id >= 0) {
                entries.add("  \"" + m + "\": " + id);
            }
        }
        table.append(String.join(",\n", entries)).append("\n }\n}\n");
        text("tiles/simple13.autotile.json", table.toString());

        int[][] g = grid(BITMASK_SHAPES);
        int[][] terrain = new int[g.length][g[0].length];
        int[][] ground = new int[g.length][g[0].length];
        for (int y = 0; y < g.length; y++) {
            for (int x = 0; x < g[0].length; x++) {
                if (g[y][x] == 1) {
                    terrain[y][x] = 1 + 29;
                    int id = simple(mask47(g, x, y));
                    ground[y][x] = 1 + (id < 0 ? 29 : id);
                }
            }
        }
        text("maps/simple13.tmx", mapHeader("3x3 \"simple\" style sample: Pixel Adventure's grass block as a blob47"
                + " table with reused tiles and a fill (tiles/simple13.autotile.json). One-wide lines and lone cells"
                + " have no tile of their own and get the fill.", 24, 14, 3, 1)
                + " <tileset firstgid=\"1\" source=\"terrain.tsx\"/>\n"
                + layer(1, "terrain", terrain, " visible=\"0\"", null)
                + layer(2, "ground", ground, "", null)
                + "</map>\n");
    }

    /** The block tile for a blob47 mask, by its open sides only; -1 when both opposite sides are open. */
    static int simple(int m) {
        boolean n = (m & 1) != 0;
        boolean e = (m & 4) != 0;
        boolean s = (m & 16) != 0;
        boolean w = (m & 64) != 0;
        if ((!n && !s) || (!e && !w)) {
            return -1;
        }
        int row = !n ? 0 : !s ? 2 : 1;
        int col = !w ? 0 : !e ? 2 : 1;
        return BLOCK[row][col];
    }

    // ------------------------------------------------------------------ showcase: layers, parallax, objects

    static void showcase() throws IOException {
        int w = 48;
        int h = 14;
        BufferedImage sky = new BufferedImage(512, 224, BufferedImage.TYPE_INT_ARGB);
        Random r = new Random(7);
        for (int y = 0; y < 224; y++) {
            for (int x = 0; x < 512; x++) {
                float t = y / 223f;
                sky.setRGB(x, y, rgb((int) (96 + 90 * t), (int) (150 + 70 * t), (int) (226 + 20 * t)));
            }
        }
        for (int c = 0; c < 7; c++) {
            int cx = r.nextInt(512);
            int cy = 20 + r.nextInt(90);
            for (int k = 0; k < 5; k++) {
                int bx = cx + k * 9 - 18;
                int by = cy + (k % 2 == 0 ? 0 : -5);
                for (int y = -8; y <= 8; y++) {
                    for (int x = -11; x <= 11; x++) {
                        if (x * x / 121f + y * y / 64f < 1f) {
                            sky.setRGB(Math.floorMod(bx + x, 512), Math.max(0, Math.min(223, by + y)), rgb(250, 252, 255));
                        }
                    }
                }
            }
        }
        png(sky, "maps/sky.png");

        String[] ground = {
            "................................................",
            "................................................",
            "................................................",
            "................................................",
            "................................................",
            "...........................####.................",
            "...........................####.................",
            "..................###...........................",
            "..................###..................######...",
            ".........######........................######...",
            ".........######.................................",
            "#######################....#####################",
            "#######################....#####################",
            "#######################....#####################",
        };
        String[] hills = {
            "................................................",
            "................................................",
            "................................................",
            "................................................",
            "................................................",
            "................................................",
            "......######..................#######...........",
            "....##########...............#########..........",
            "...############.....######..###########.........",
            "..##############...####################.........",
            ".################.##########################....",
            "################################################",
            "################################################",
            "################################################",
        };
        int[][] g = grid(ground);
        int[][] hg = grid(hills);
        int[][] groundGids = new int[h][w];
        int[][] hillGids = new int[h][w];
        int[][] front = new int[h][w];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (g[y][x] == 1) {
                    int id = simple(mask47(g, x, y));
                    groundGids[y][x] = 1 + (id < 0 ? 29 : id);
                }
                if (hg[y][x] == 1) {
                    int id = simple(mask47(hg, x, y));
                    hillGids[y][x] = 1 + (id < 0 ? 29 : id);
                }
            }
        }
        for (int x = 2; x < 9; x++) {          // a strip of foreground grass drawn after the sprites
            front[13][x] = 1 + 29;
        }
        front[12][3] = 1 + 6;
        front[12][4] = 1 + 7;
        front[12][5] = 1 + 8;
        String props = "  <properties>\n   <property name=\"renderLayer\" value=\"front\"/>\n  </properties>\n";
        String objects = """
                 <objectgroup id="5" name="objects">
                  <object id="1" name="Spawn" type="spawn" x="40" y="176"><point/></object>
                  <object id="2" name="Chest" type="chest" x="456" y="128"><point/></object>
                  <object id="3" name="Torch" type="torch" x="200" y="144"><point/></object>
                  <object id="4" name="Torch" type="torch" x="440" y="80"><point/></object>
                  <object id="5" name="Pit" type="hazard" x="368" y="176" width="64" height="48"/>
                  <object id="6" name="Apple" type="fruit" x="296" y="64"><point/></object>
                 </objectgroup>
                """;
        text("maps/showcase.tmx", mapHeader("Showcase map: a sky image at parallax 0.2, hills at parallax 0.5 and half"
                + " opacity, solid ground (tile flags in terrain.tsx), a foreground layer with renderLayer=front and an"
                + " object layer.", w, h, 6, 7)
                + " <tileset firstgid=\"1\" source=\"terrain.tsx\"/>\n"
                + " <imagelayer id=\"1\" name=\"sky\" parallaxx=\"0.2\" parallaxy=\"0.2\">\n"
                + "  <image source=\"sky.png\" width=\"512\" height=\"224\"/>\n </imagelayer>\n"
                + layer(2, "hills", hillGids, " opacity=\"0.5\" parallaxx=\"0.5\"", null)
                + layer(3, "ground", groundGids, "", null)
                + layer(4, "front", front, "", props)
                + objects
                + "</map>\n");
    }

    // ------------------------------------------------------------------ per-tile shapes: copied from demo-tile-shapes

    static void shapes() throws IOException {
        Path src = Path.of("demos/demo-tile-shapes/core/assets/maps");
        Files.copy(src.resolve("tiles.png"), OUT.resolve("maps/shapes.png"), StandardCopyOption.REPLACE_EXISTING);
        String tsx = Files.readString(src.resolve("tiles.tsx"), StandardCharsets.UTF_8)
                .replace("name=\"tiles\"", "name=\"shapes\"").replace("source=\"tiles.png\"", "source=\"shapes.png\"");
        text("maps/shapes.tsx", tsx);
        String tmx = Files.readString(src.resolve("room.tmx"), StandardCharsets.UTF_8)
                .replace("source=\"tiles.tsx\"", "source=\"shapes.tsx\"")
                .replace("every slope, block, rock, pillar and plank gets its shapes from tiles.tsx",
                        "every slope, block, rock, pillar and plank gets its shapes from shapes.tsx (a copy of"
                                + " demo-tile-shapes' room)");
        text("maps/shapes.tmx", tmx);
    }

    // ------------------------------------------------------------------ animation art

    static void frog() throws IOException {
        for (String name : List.of("Idle", "Run", "Jump", "Double Jump", "Fall", "Hit", "Wall Jump")) {
            Files.copy(PIXEL.resolve("Ninja Frog/" + name + " (32x32).png"),
                    OUT.resolve("gfx/frog/" + name + " (32x32).png"), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Fruits packed into one page with a libGDX atlas: regions "apple", "cherries", "melon", "collected". */
    static void items() throws IOException {
        String[][] strips = {{"apple", "Apple"}, {"cherries", "Cherries"}, {"melon", "Melon"}, {"collected", "Collected"}};
        BufferedImage page = new BufferedImage(544, 128, BufferedImage.TYPE_INT_ARGB);
        StringBuilder atlas = new StringBuilder("items.png\nsize:544,128\nfilter:Nearest,Nearest\nrepeat:none\n");
        for (int s = 0; s < strips.length; s++) {
            BufferedImage strip = ImageIO.read(PIXEL.resolve("Items/Fruits/" + strips[s][1] + ".png").toFile());
            page.getGraphics().drawImage(strip, 0, s * 32, null);
            for (int f = 0; f < strip.getWidth() / 32; f++) {
                atlas.append(strips[s][0]).append("\nbounds:").append(f * 32).append(',').append(s * 32)
                        .append(",32,32\nindex:").append(f).append('\n');
            }
        }
        png(page, "gfx/items.png");
        text("gfx/items.atlas", atlas.toString());
    }

    /** A torch drawn here, with an Aseprite-style JSON export (array format, in aseprite/): tags "burn" and "flare". */
    static void torch() throws IOException {
        int frames = 8;
        BufferedImage img = new BufferedImage(frames * T, T, BufferedImage.TYPE_INT_ARGB);
        int[] heights = {5, 6, 7, 6, 9, 11, 12, 10};
        for (int f = 0; f < frames; f++) {
            int ox = f * T;
            for (int y = 9; y < 16; y++) {               // the stick
                img.setRGB(ox + 7, y, rgb(110, 70, 40));
                img.setRGB(ox + 8, y, rgb(90, 56, 32));
            }
            for (int x = 5; x <= 10; x++) {               // the head
                img.setRGB(ox + x, 9, rgb(70, 60, 60));
            }
            int fh = heights[f];
            for (int y = 0; y < fh; y++) {
                int yy = 8 - y;
                if (yy < 0) {
                    break;
                }
                float k = 1f - (float) y / fh;
                int half = Math.max(0, Math.round(3 * k - (f % 2 == 0 && y > 2 ? 1 : 0)));
                int lean = (f % 4 == 1 && y > 1) ? 1 : (f % 4 == 3 && y > 1) ? -1 : 0;
                for (int x = 7 - half; x <= 8 + half; x++) {
                    int c = Math.abs(x - 7.5f + lean) < 1.2f ? rgb(255, 236, 150) : rgb(250, 140, 40);
                    img.setRGB(ox + x + lean, yy, c);
                }
            }
        }
        png(img, "gfx/torch.png");
        int[] durations = {100, 120, 100, 140, 60, 60, 80, 60};
        StringBuilder json = new StringBuilder("{\n \"frames\": [\n");
        for (int f = 0; f < frames; f++) {
            json.append(String.format(Locale.ROOT, """
                      {
                       "filename": "torch %d.aseprite",
                       "frame": {"x": %d, "y": 0, "w": 16, "h": 16},
                       "rotated": false,
                       "trimmed": false,
                       "spriteSourceSize": {"x": 0, "y": 0, "w": 16, "h": 16},
                       "sourceSize": {"w": 16, "h": 16},
                       "duration": %d
                      }%s
                    """, f, f * T, durations[f], f < frames - 1 ? "," : ""));
        }
        json.append("""
                 ],
                 "meta": {
                  "app": "https://www.aseprite.org/",
                  "version": "1.3.8",
                  "image": "../gfx/torch.png",
                  "format": "RGBA8888",
                  "size": {"w": 128, "h": 16},
                  "scale": "1",
                  "frameTags": [
                   {"name": "burn", "from": 0, "to": 3, "direction": "forward"},
                   {"name": "flare", "from": 4, "to": 7, "direction": "pingpong"}
                  ]
                 }
                }
                """);
        text("aseprite/torch.json", json.toString());
    }

    /** A chest drawn here: 5 frames, closed (0) to open (3), and a rattle frame (4). */
    static void chest() throws IOException {
        BufferedImage img = new BufferedImage(5 * T, T, BufferedImage.TYPE_INT_ARGB);
        int wood = rgb(150, 92, 46);
        int dark = rgb(84, 50, 26);
        int gold = rgb(240, 196, 70);
        for (int f = 0; f < 5; f++) {
            int ox = f * T;
            int lift = f == 4 ? 0 : f;                     // lid height: 0 closed .. 3 open
            int shift = f == 4 ? 1 : 0;                    // the rattle frame leans right
            for (int y = 8; y < 15; y++) {                 // the box
                for (int x = 2; x < 14; x++) {
                    boolean edge = y == 8 || y == 14 || x == 2 || x == 13;
                    img.setRGB(ox + x, y, edge ? dark : ((y == 11) ? dark : wood));
                }
            }
            int top = 4 - lift;                            // the lid
            for (int y = top; y < top + 4; y++) {
                for (int x = 2; x < 14; x++) {
                    boolean edge = y == top || y == top + 3 || x == 2 || x == 13;
                    int xx = Math.min(15, x + shift);
                    img.setRGB(ox + xx, y, edge ? dark : wood);
                }
            }
            if (lift > 0) {                                // gold shows when it opens
                for (int x = 4; x < 12; x++) {
                    for (int y = top + 4; y < 9; y++) {
                        img.setRGB(ox + x, y, (x + y) % 3 == 0 ? rgb(255, 240, 160) : gold);
                    }
                }
            }
            img.setRGB(ox + 7 + shift, top + 3, gold);     // the lock
            img.setRGB(ox + 8 + shift, top + 3, gold);
        }
        png(img, "gfx/chest.png");
    }
}
