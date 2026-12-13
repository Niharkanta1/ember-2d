package dev.ember2d.editor.map;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * New Room for the World tab (F-082): a room map from an F-074 New Room template ({@link NewRoom}), written beside the
 * world file so the world can list it by its file name.
 */
public final class NewWorldRoom {

    /** The templates of New Room. */
    public enum Template {
        /** Walls all round, no openings. */
        CLOSED_BOX(NewRoom.Template.CLOSED_BOX),
        /** Walls all round with an opening in the middle of each side. */
        FOUR_DOORS(NewRoom.Template.FOUR_DOORS),
        /** Walls above and below, open to the left and right. */
        CORRIDOR(NewRoom.Template.CORRIDOR);

        final NewRoom.Template template;

        Template(NewRoom.Template template) {
            this.template = template;
        }
    }

    private NewWorldRoom() {
    }

    /** The game's tilesets ({@code *.tsx} under assets). */
    public static List<Path> tilesets(Path assetsDir) {
        return MapFiles.tilesets(assetsDir);
    }

    /** A tileset's tile size in pixels, or null when it cannot be read. */
    public static int[] tileSize(Path tsx) {
        return MapFiles.tileSize(tsx);
    }

    /** What is wrong with these settings (empty when a room can be made). */
    public static List<String> problems(String name, int width, int height, Path tileset, Template template,
            int doorWidth) {
        return NewRoom.problems(new NewRoom.NewRoomSpec(name, width, height, tileset, template.template, doorWidth));
    }

    /**
     * Writes {@code <folder>/<name>.tmx}.
     *
     * @throws IOException for bad settings, an existing file or a failed write
     */
    public static Path create(Path assetsDir, Path folder, String name, int width, int height, Path tileset,
            Template template, int doorWidth) throws IOException {
        Path file = folder.resolve(name + ".tmx");
        if (java.nio.file.Files.exists(file)) {
            throw new IOException(MapFiles.relative(assetsDir, file) + " already exists");
        }
        return NewRoom.create(assetsDir, file,
                new NewRoom.NewRoomSpec(name, width, height, tileset, template.template, doorWidth));
    }
}
