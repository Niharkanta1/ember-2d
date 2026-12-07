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
 * Writes a new Tiled map (F-056, "New Map"): orthogonal, finite, CSV layers, one external tileset, and the layers of
 * a preset with their render layers and parallax. Tiled's element and attribute order, {@code version="1.10"}, no
 * {@code tiledversion}, so Tiled 1.10–1.11 opens it without changes. {@code world} is the default render layer and is
 * not written.
 */
final class NewMap {

    /** The starting layers. */
    enum LayerPreset { EMPTY, SIDE_VIEW, TOP_DOWN }

    /** What the dialog asks for. {@code tileset} is the TSX file. */
    record NewMapSpec(String name, int width, int height, int tileWidth, int tileHeight, Path tileset,
                      LayerPreset preset) {
    }

    /** One preset layer: name, render layer (null = world) and parallax factor (both axes). */
    record PresetLayer(String name, String renderLayer, float parallax) {
    }

    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_-]*");

    private NewMap() {
    }

    static List<PresetLayer> layers(LayerPreset preset) {
        return switch (preset) {
            case EMPTY -> List.of(new PresetLayer("ground", null, 1f));
            case SIDE_VIEW -> List.of(new PresetLayer("sky", "background", 0.25f),
                    new PresetLayer("far", "background", 0.5f), new PresetLayer("ground", null, 1f),
                    new PresetLayer("front", "foreground", 1f), new PresetLayer("collision", null, 1f));
            case TOP_DOWN -> List.of(new PresetLayer("floor", "floor", 1f), new PresetLayer("walls", null, 1f),
                    new PresetLayer("above", "foreground", 1f), new PresetLayer("collision", null, 1f));
        };
    }

    /** What is wrong with the settings; empty when the map can be written. */
    static List<String> problems(NewMapSpec s) {
        List<String> out = new ArrayList<>();
        if (s.name() == null || !NAME.matcher(s.name()).matches()) {
            out.add("The name must be lower case letters, digits, '-' or '_' (it becomes map.<name>)");
        }
        if (s.width() < 1 || s.height() < 1 || s.width() > 4096 || s.height() > 4096) {
            out.add("Width and height must be between 1 and 4096 tiles");
        }
        if (s.tileWidth() < 1 || s.tileHeight() < 1) {
            out.add("Tile width and height must be at least 1");
        }
        if (s.tileset() == null) {
            out.add("Pick a tileset");
        }
        return out;
    }

    /** Where a new map goes: {@code assets/maps/<name>.tmx}. */
    static Path fileFor(Path assetsDir, String name) {
        return assetsDir.resolve("maps").resolve(name + ".tmx");
    }

    /**
     * Writes the new map under {@code assets/maps/} with the tileset referenced relative to it, and returns its
     * file. Refuses bad settings and an existing file.
     */
    static Path create(Path assetsDir, NewMapSpec spec) throws IOException {
        List<String> problems = problems(spec);
        if (!problems.isEmpty()) {
            throw new IOException(String.join("; ", problems));
        }
        Path file = fileFor(assetsDir, spec.name());
        if (Files.exists(file)) {
            throw new IOException(MapFiles.relative(assetsDir, file) + " already exists");
        }
        String source = MapFiles.relative(file.getParent(), spec.tileset());
        MapFiles.writeAll(java.util.Map.of(file, tmx(spec, source, 1).getBytes(StandardCharsets.UTF_8)));
        return file;
    }

    /** The TMX text; {@code tilesetSource} is the tileset path relative to the map. */
    static String tmx(NewMapSpec s, String tilesetSource, int firstGid) {
        List<PresetLayer> layers = layers(s.preset());
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<map version=\"1.10\" orientation=\"orthogonal\" renderorder=\"right-down\"")
                .append(" width=\"").append(s.width()).append("\" height=\"").append(s.height()).append('"')
                .append(" tilewidth=\"").append(s.tileWidth()).append("\" tileheight=\"").append(s.tileHeight())
                .append("\" infinite=\"0\" nextlayerid=\"").append(layers.size() + 1)
                .append("\" nextobjectid=\"1\">\n");
        sb.append(" <tileset firstgid=\"").append(firstGid).append("\" source=\"")
                .append(XmlTree.escapeAttr(tilesetSource)).append("\"/>\n");
        String data = TileData.encodeCsv(new int[s.width() * s.height()], s.width());
        int id = 1;
        for (PresetLayer layer : layers) {
            sb.append(" <layer id=\"").append(id++).append("\" name=\"").append(layer.name()).append('"')
                    .append(" width=\"").append(s.width()).append("\" height=\"").append(s.height()).append('"');
            if (layer.parallax() != 1f) {
                String p = LayerOps.format(layer.parallax());
                sb.append(" parallaxx=\"").append(p).append("\" parallaxy=\"").append(p).append('"');
            }
            sb.append(">\n");
            if (layer.renderLayer() != null) {
                sb.append("  <properties>\n   <property name=\"renderLayer\" value=\"").append(layer.renderLayer())
                        .append("\"/>\n  </properties>\n");
            }
            sb.append("  <data encoding=\"csv\">\n").append(data).append("\n</data>\n");
            sb.append(" </layer>\n");
        }
        sb.append("</map>\n");
        return sb.toString();
    }
}
