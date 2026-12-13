package dev.ember2d.editor.map;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * File helpers for the map editor (F-056): the game's maps, tilesets and images, PNG sizes, relative paths for
 * Tiled's {@code source} attributes, and saving several files so that a failed write leaves the old files.
 */
public final class MapFiles {

    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private MapFiles() {
    }

    /** Every TMX and TMJ map under the game's assets folder, sorted. */
    public static List<Path> maps(Path assetsDir) {
        return find(assetsDir, ".tmx", ".tmj");
    }

    /** Every external TSX and TSJ tileset under the game's assets folder, sorted. */
    static List<Path> tilesets(Path assetsDir) {
        return find(assetsDir, ".tsx", ".tsj");
    }

    /** Every PNG image under the game's assets folder, sorted. */
    static List<Path> images(Path assetsDir) {
        return find(assetsDir, ".png");
    }

    private static List<Path> find(Path dir, String... extensions) {
        if (dir == null || !Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(Files::isRegularFile).filter(f -> {
                String name = f.getFileName().toString().toLowerCase(Locale.ROOT);
                for (String ext : extensions) {
                    if (name.endsWith(ext)) {
                        return true;
                    }
                }
                return false;
            }).map(p -> p.toAbsolutePath().normalize()).sorted().toList();
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    /** A TSX tileset's tile width and height, or null when it cannot be read. */
    static int[] tileSize(Path tsx) {
        try {
            dev.ember2d.editor.io.XmlTree.Element root = dev.ember2d.editor.io.XmlTree.parse(
                    Files.readString(tsx, java.nio.charset.StandardCharsets.UTF_8), tsx.toString());
            return new int[] {Integer.parseInt(root.attr("tilewidth")), Integer.parseInt(root.attr("tileheight"))};
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The width and height of a PNG image, read from its header. */
    static int[] pngSize(Path png) throws IOException {
        byte[] head = new byte[24];
        try (InputStream in = Files.newInputStream(png)) {
            if (in.readNBytes(head, 0, head.length) < head.length) {
                throw new IOException(png.getFileName() + " is not a PNG image");
            }
        }
        for (int i = 0; i < PNG_SIGNATURE.length; i++) {
            if (head[i] != PNG_SIGNATURE[i]) {
                throw new IOException(png.getFileName() + " is not a PNG image");
            }
        }
        if (head[12] != 'I' || head[13] != 'H' || head[14] != 'D' || head[15] != 'R') {
            throw new IOException(png.getFileName() + " has no PNG header");
        }
        return new int[] {readInt(head, 16), readInt(head, 20)};
    }

    private static int readInt(byte[] b, int at) {
        return ((b[at] & 0xFF) << 24) | ((b[at + 1] & 0xFF) << 16) | ((b[at + 2] & 0xFF) << 8) | (b[at + 3] & 0xFF);
    }

    /**
     * Why the Map tab could not save a map file without losing anything (its round-trip gate, F-056), or an empty
     * list when it can (F-076: baked maps are checked before they are written).
     *
     * @throws IOException when the file cannot be read or parsed
     */
    public static List<String> roundTripProblems(Path mapFile) throws IOException {
        MapDocument.RoundTrip gate = MapDocument.load(mapFile).check();
        return gate.safe() ? List.of() : List.copyOf(gate.reasons());
    }

    /** {@code file} relative to {@code fromDir}, with forward slashes (as Tiled writes {@code source}). */
    public static String relative(Path fromDir, Path file) {
        Path rel = fromDir.toAbsolutePath().normalize().relativize(file.toAbsolutePath().normalize());
        return rel.toString().replace('\\', '/');
    }

    /**
     * Writes every file through a temporary file in the same folder, then moves them into place. If any temporary
     * write fails, nothing is replaced. The moves are atomic per file where the file system allows it.
     */
    public static void writeAll(Map<Path, byte[]> files) throws IOException {
        Map<Path, Path> temps = new LinkedHashMap<>();
        try {
            for (Map.Entry<Path, byte[]> e : files.entrySet()) {
                Path target = e.getKey().toAbsolutePath().normalize();
                Path dir = target.getParent();
                Files.createDirectories(dir);
                Path temp = Files.createTempFile(dir, "." + target.getFileName(), ".tmp");
                temps.put(target, temp);
                Files.write(temp, e.getValue());
            }
            List<Path> moved = new ArrayList<>();
            for (Map.Entry<Path, Path> e : temps.entrySet()) {
                try {
                    Files.move(e.getValue(), e.getKey(), StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(e.getValue(), e.getKey(), StandardCopyOption.REPLACE_EXISTING);
                }
                moved.add(e.getValue());
            }
            temps.values().removeAll(moved);
        } finally {
            for (Path temp : temps.values()) {
                Files.deleteIfExists(temp);
            }
        }
    }
}
