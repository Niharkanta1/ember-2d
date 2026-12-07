package dev.ember2d.editor.map;

import dev.ember2d.editor.io.XmlTree;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes a new external Tiled tileset (TSX) for one image cut into a grid (F-056, "New Tileset from Image"): a
 * {@code <tileset>} with its {@code <image>}, column and tile count; no per-tile data. Tiled's attribute order,
 * {@code version="1.10"}, no {@code tiledversion}. The TSX goes beside the image, so the image source is its file
 * name.
 */
final class NewTileset {

    /** What the dialog asks for, plus the image size read from the PNG. */
    record NewTilesetSpec(String name, Path image, int imageWidth, int imageHeight, int tileWidth, int tileHeight,
                          int margin, int spacing) {
    }

    private NewTileset() {
    }

    static int columns(NewTilesetSpec s) {
        return fit(s.imageWidth(), s.tileWidth(), s.margin(), s.spacing());
    }

    static int rows(NewTilesetSpec s) {
        return fit(s.imageHeight(), s.tileHeight(), s.margin(), s.spacing());
    }

    static int tileCount(NewTilesetSpec s) {
        return columns(s) * rows(s);
    }

    private static int fit(int size, int tile, int margin, int spacing) {
        if (tile <= 0 || size <= 0) {
            return 0;
        }
        return Math.max(0, (size - 2 * margin + spacing) / (tile + spacing));
    }

    private static int leftOver(int size, int tile, int margin, int spacing) {
        int n = fit(size, tile, margin, spacing);
        return n == 0 ? size : size - 2 * margin - n * tile - (n - 1) * spacing;
    }

    /** What is wrong with the settings (errors stop the dialog; an uneven size is a warning, listed too). */
    static List<String> problems(NewTilesetSpec s) {
        List<String> out = new ArrayList<>();
        if (s.name() == null || s.name().isBlank()) {
            out.add("The tileset needs a name");
        }
        if (s.tileWidth() <= 0 || s.tileHeight() <= 0) {
            out.add("Tile width and height must be at least 1");
            return out;
        }
        if (s.margin() < 0 || s.spacing() < 0) {
            out.add("Margin and spacing cannot be negative");
            return out;
        }
        if (s.imageWidth() <= 0 || s.imageHeight() <= 0) {
            out.add("The image size is unknown");
            return out;
        }
        if (tileCount(s) == 0) {
            out.add("The image is smaller than one tile");
            return out;
        }
        int w = leftOver(s.imageWidth(), s.tileWidth(), s.margin(), s.spacing());
        int h = leftOver(s.imageHeight(), s.tileHeight(), s.margin(), s.spacing());
        if (w != 0) {
            out.add("The image width " + s.imageWidth() + " does not divide evenly: " + w + " px left over");
        }
        if (h != 0) {
            out.add("The image height " + s.imageHeight() + " does not divide evenly: " + h + " px left over");
        }
        return out;
    }

    /** Only the "does not divide evenly" kind of problem: the tileset can still be written. */
    static boolean onlyWarnings(List<String> problems) {
        for (String p : problems) {
            if (!p.contains("does not divide evenly")) {
                return false;
            }
        }
        return true;
    }

    static String tsx(NewTilesetSpec s) {
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<tileset version=\"1.10\" name=\"").append(XmlTree.escapeAttr(s.name())).append('"')
                .append(" tilewidth=\"").append(s.tileWidth()).append('"')
                .append(" tileheight=\"").append(s.tileHeight()).append('"');
        if (s.spacing() != 0) {
            sb.append(" spacing=\"").append(s.spacing()).append('"');
        }
        if (s.margin() != 0) {
            sb.append(" margin=\"").append(s.margin()).append('"');
        }
        sb.append(" tilecount=\"").append(tileCount(s)).append('"')
                .append(" columns=\"").append(columns(s)).append("\">\n");
        sb.append(" <image source=\"").append(XmlTree.escapeAttr(s.image().getFileName().toString()))
                .append("\" width=\"").append(s.imageWidth()).append("\" height=\"").append(s.imageHeight())
                .append("\"/>\n");
        sb.append("</tileset>\n");
        return sb.toString();
    }
}
