package dev.ember2d.editor.levelgen;

import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.map.MapFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * The World tab's settings per world (F-082), in the game's editor settings file {@code editor-settings.json} (in the
 * game's folder, beside {@code assets}, so it is not packaged), under {@code "worlds"} by the world's path in the
 * assets: the screen cell size in pixels, the start room and the ability profiles of the checks. Other content of the
 * file is kept.
 */
final class WorldSettings {

    /** The file's name in the game's folder. */
    static final String FILE = "editor-settings.json";

    /** A world's settings; {@code start} and {@code profiles} may be null (the defaults). */
    record Entry(int cellWidth, int cellHeight, String start, String profiles) {
    }

    private WorldSettings() {
    }

    /** The game's settings file. */
    static Path fileFor(Path gameRoot) {
        return gameRoot.resolve(FILE);
    }

    /** A world's settings, or null when there are none (or the file is unreadable). */
    static Entry read(Path file, String worldPath) {
        if (file == null || !Files.isRegularFile(file)) {
            return null;
        }
        try {
            JsonTree.Node root = JsonTree.parse(Files.readString(file, StandardCharsets.UTF_8), FILE);
            JsonTree.Node worlds = root.type == JsonTree.Type.OBJECT ? root.get("worlds") : null;
            JsonTree.Node w = worlds == null || worlds.type != JsonTree.Type.OBJECT ? null : worlds.get(worldPath);
            if (w == null || w.type != JsonTree.Type.OBJECT) {
                return null;
            }
            int cw = (int) w.number("cellWidth", 0);
            int ch = (int) w.number("cellHeight", 0);
            return new Entry(cw > 0 ? cw : 0, ch > 0 ? ch : 0, w.string("start", null), w.string("profiles", null));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Writes a world's settings, keeping the rest of the file. */
    static void write(Path file, String worldPath, Entry entry) throws IOException {
        JsonTree.Node root = null;
        if (Files.isRegularFile(file)) {
            root = JsonTree.parse(Files.readString(file, StandardCharsets.UTF_8), FILE);
        }
        if (root == null || root.type != JsonTree.Type.OBJECT) {
            root = JsonTree.Node.object();
        }
        JsonTree.Node worlds = root.get("worlds");
        if (worlds == null || worlds.type != JsonTree.Type.OBJECT) {
            root.put("worlds", worlds = JsonTree.Node.object());
        }
        JsonTree.Node w = JsonTree.Node.object();
        w.put("cellWidth", JsonTree.Node.number(entry.cellWidth()));
        w.put("cellHeight", JsonTree.Node.number(entry.cellHeight()));
        if (entry.start() != null) {
            w.put("start", JsonTree.Node.string(entry.start()));
        }
        if (entry.profiles() != null) {
            w.put("profiles", JsonTree.Node.string(entry.profiles()));
        }
        worlds.put(worldPath, w);
        MapFiles.writeAll(Map.of(file, JsonTree.write(root).getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * The default cell: the game's virtual screen in pixels, rounded up to whole tiles (a 320 x 180 screen with
     * 16-pixel tiles gives 320 x 192).
     */
    static int[] defaultCell(int virtualWidth, int virtualHeight, int tileWidth, int tileHeight) {
        int tw = Math.max(1, tileWidth);
        int th = Math.max(1, tileHeight);
        return new int[] {Math.max(tw, (virtualWidth + tw - 1) / tw * tw), Math.max(th, (virtualHeight + th - 1) / th * th)};
    }
}
