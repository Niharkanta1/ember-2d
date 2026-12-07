package dev.ember2d.editor.sceneview;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.SerializationException;
import com.badlogic.gdx.utils.XmlReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The layers of a Tiled map file (TMX or TMJ) with their parallax factors and offsets, read as plain data for the
 * editor's read-only view (F-046). Parallax and offsets are edited in Tiled (F-009).
 */
public final class MapLayers {

    /**
     * One layer. {@code depth} is the group nesting (0 at the top); factors and offsets are the layer's own values;
     * {@code effectiveParallaxX/Y} multiply in the enclosing groups' factors, as Tiled does.
     */
    public record Layer(String name, String kind, int depth, float parallaxX, float parallaxY, float offsetX,
                        float offsetY, float effectiveParallaxX, float effectiveParallaxY) {
    }

    private MapLayers() {
    }

    /** Reads the layers of a {@code .tmx} or {@code .tmj} file, top to bottom as listed in the file. */
    public static List<Layer> read(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        List<Layer> layers = new ArrayList<>();
        try {
            if (name.endsWith(".tmj") || name.endsWith(".json")) {
                JsonValue root = new JsonReader().parse(text);
                readJson(root == null ? null : root.get("layers"), 0, 1f, 1f, layers);
            } else {
                XmlReader.Element root = new XmlReader().parse(text);
                readXml(root, 0, 1f, 1f, layers);
            }
        } catch (SerializationException e) {
            throw new IOException("Cannot read map " + file + ": " + e.getMessage(), e);
        }
        return List.copyOf(layers);
    }

    private static void readXml(XmlReader.Element parent, int depth, float px, float py, List<Layer> out) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            XmlReader.Element e = parent.getChild(i);
            String kind = switch (e.getName()) {
                case "layer" -> "tiles";
                case "objectgroup" -> "objects";
                case "imagelayer" -> "image";
                case "group" -> "group";
                default -> null;
            };
            if (kind == null) {
                continue;
            }
            float x = e.getFloatAttribute("parallaxx", 1f);
            float y = e.getFloatAttribute("parallaxy", 1f);
            out.add(new Layer(e.getAttribute("name", ""), kind, depth, x, y, e.getFloatAttribute("offsetx", 0f),
                    e.getFloatAttribute("offsety", 0f), px * x, py * y));
            if (kind.equals("group")) {
                readXml(e, depth + 1, px * x, py * y, out);
            }
        }
    }

    private static void readJson(JsonValue layers, int depth, float px, float py, List<Layer> out) {
        if (layers == null || !layers.isArray()) {
            return;
        }
        for (JsonValue e = layers.child; e != null; e = e.next) {
            String kind = switch (e.getString("type", "")) {
                case "tilelayer" -> "tiles";
                case "objectgroup" -> "objects";
                case "imagelayer" -> "image";
                case "group" -> "group";
                default -> null;
            };
            if (kind == null) {
                continue;
            }
            float x = e.getFloat("parallaxx", 1f);
            float y = e.getFloat("parallaxy", 1f);
            out.add(new Layer(e.getString("name", ""), kind, depth, x, y, e.getFloat("offsetx", 0f),
                    e.getFloat("offsety", 0f), px * x, py * y));
            if (kind.equals("group")) {
                readJson(e.get("layers"), depth + 1, px * x, py * y, out);
            }
        }
    }
}
