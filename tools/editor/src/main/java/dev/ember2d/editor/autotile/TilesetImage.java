package dev.ember2d.editor.autotile;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.editor.io.XmlTree;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A TSX tileset as the Autotile tab shows it (F-057): tile size, columns, count, margin, spacing and the image, read
 * from the file; the texture is loaded on first use (GL thread) and freed by {@link #dispose}.
 */
final class TilesetImage implements Disposable {

    final Path file;
    final int tileWidth;
    final int tileHeight;
    final int columns;
    final int tileCount;
    final int margin;
    final int spacing;
    final Path image;
    final int imageWidth;
    final int imageHeight;
    private Texture texture;
    private String problem;

    private TilesetImage(Path file, XmlTree.Element root) {
        this.file = file;
        tileWidth = parse(root.attr("tilewidth"), 16);
        tileHeight = parse(root.attr("tileheight"), 16);
        tileCount = parse(root.attr("tilecount"), 0);
        margin = parse(root.attr("margin"), 0);
        spacing = parse(root.attr("spacing"), 0);
        XmlTree.Element img = root.child("image");
        image = img == null || img.attr("source") == null ? null
                : file.getParent().resolve(img.attr("source")).toAbsolutePath().normalize();
        imageWidth = img == null ? 0 : parse(img.attr("width"), 0);
        imageHeight = img == null ? 0 : parse(img.attr("height"), 0);
        int c = parse(root.attr("columns"), 0);
        columns = c > 0 ? c : Math.max(1, imageWidth / Math.max(1, tileWidth));
    }

    /** Reads a TSX file; the message names the file when it cannot be read. */
    static TilesetImage read(Path tsx) throws IOException {
        XmlTree.Element root = XmlTree.parse(Files.readString(tsx, StandardCharsets.UTF_8), tsx.toString());
        if (!"tileset".equals(root.name)) {
            throw new IOException(tsx.getFileName() + " is not a Tiled tileset");
        }
        return new TilesetImage(tsx.toAbsolutePath().normalize(), root);
    }

    private static int parse(String s, int fallback) {
        try {
            return s == null ? fallback : (int) Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** The texture, or null when the image cannot be loaded ({@link #problem()} says why). */
    Texture texture() {
        if (texture == null && problem == null) {
            if (image == null) {
                problem = "the tileset has no single image";
            } else {
                try {
                    texture = new Texture(new FileHandle(image.toFile()));
                } catch (RuntimeException e) {
                    problem = "cannot load " + image.getFileName() + ": " + e.getMessage();
                }
            }
        }
        return texture;
    }

    String problem() {
        return problem;
    }

    /** The UVs (u0, v0, u1, v1) of a local tile id, or null outside the tileset. */
    float[] uv(int local) {
        Texture t = texture();
        if (t == null || local < 0 || (tileCount > 0 && local >= tileCount)) {
            return null;
        }
        int col = local % columns;
        int row = local / columns;
        float x = margin + col * (tileWidth + spacing);
        float y = margin + row * (tileHeight + spacing);
        float w = t.getWidth();
        float h = t.getHeight();
        return new float[] {x / w, y / h, (x + tileWidth) / w, (y + tileHeight) / h};
    }

    @Override
    public void dispose() {
        if (texture != null) {
            texture.dispose();
            texture = null;
        }
    }
}
