package dev.ember2d.kit.procgen.build;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import dev.ember2d.core.PublicApi;
import java.util.Iterator;

/**
 * Writes a built map as a Tiled {@code .tmx} (F-040), for opening a generated level in Tiled: tile layers as CSV,
 * the tilesets embedded (their image path as the source map gave it, so write the file next to that map), tile
 * properties, object layers with class, position and properties. Dev tools write it; nothing here touches files.
 */
@PublicApi
public final class TmxWriter {

    private TmxWriter() {
    }

    public static String write(TiledMap map) {
        MapProperties p = map.getProperties();
        int width = p.get("width", Integer.class);
        int height = p.get("height", Integer.class);
        int tw = p.get("tilewidth", Integer.class);
        int th = p.get("tileheight", Integer.class);
        StringBuilder out = new StringBuilder(1024 + width * height * 4);
        out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        out.append("<map version=\"1.10\" tiledversion=\"1.11.0\" orientation=\"orthogonal\" renderorder=\"right-down\" ")
                .append("width=\"").append(width).append("\" height=\"").append(height).append("\" tilewidth=\"")
                .append(tw).append("\" tileheight=\"").append(th).append("\" infinite=\"0\">\n");
        for (TiledMapTileSet set : map.getTileSets()) {
            tileset(set, out);
        }
        int layerId = 1;
        int objectId = 1;
        for (MapLayer layer : map.getLayers()) {
            if (layer instanceof TiledMapTileLayer tiles) {
                out.append(" <layer id=\"").append(layerId++).append("\" name=\"").append(escape(layer.getName()))
                        .append("\" width=\"").append(width).append("\" height=\"").append(height).append("\">\n");
                properties(layer.getProperties(), "  ", out);
                out.append("  <data encoding=\"csv\">\n");
                for (int row = 0; row < height; row++) {
                    int y = height - 1 - row;   // TMX rows go top down
                    for (int x = 0; x < width; x++) {
                        TiledMapTileLayer.Cell cell = tiles.getCell(x, y);
                        out.append(cell == null || cell.getTile() == null ? 0 : cell.getTile().getId());
                        if (x < width - 1 || row < height - 1) {
                            out.append(',');
                        }
                    }
                    out.append('\n');
                }
                out.append("</data>\n </layer>\n");
            } else {
                out.append(" <objectgroup id=\"").append(layerId++).append("\" name=\"")
                        .append(escape(layer.getName())).append("\">\n");
                properties(layer.getProperties(), "  ", out);
                for (MapObject o : layer.getObjects()) {
                    MapProperties op = o.getProperties();
                    float x = op.get("x", 0f, Float.class);
                    float y = op.get("y", 0f, Float.class);
                    out.append("  <object id=\"").append(objectId++).append('"');
                    if (o.getName() != null) {
                        out.append(" name=\"").append(escape(o.getName())).append('"');
                    }
                    String type = op.get("type", String.class);
                    if (type != null) {
                        out.append(" type=\"").append(escape(type)).append('"');
                    }
                    out.append(" x=\"").append(x).append("\" y=\"").append(height * th - y).append("\">");
                    StringBuilder props = new StringBuilder();
                    properties(op, "", props);
                    out.append(props.toString().replace("\n", "")).append("<point/></object>\n");
                }
                out.append(" </objectgroup>\n");
            }
        }
        out.append("</map>\n");
        return out.toString();
    }

    private static void tileset(TiledMapTileSet set, StringBuilder out) {
        MapProperties p = set.getProperties();
        int firstgid = p.get("firstgid", 1, Integer.class);
        int tw = p.get("tilewidth", 0, Integer.class);
        int th = p.get("tileheight", 0, Integer.class);
        int iw = p.get("imagewidth", 0, Integer.class);
        int ih = p.get("imageheight", 0, Integer.class);
        int columns = tw > 0 ? iw / tw : 0;
        out.append(" <tileset firstgid=\"").append(firstgid).append("\" name=\"").append(escape(set.getName()))
                .append("\" tilewidth=\"").append(tw).append("\" tileheight=\"").append(th).append("\" tilecount=\"")
                .append(set.size()).append("\" columns=\"").append(columns).append("\">\n");
        String image = p.get("imagesource", String.class);
        if (image != null) {
            out.append("  <image source=\"").append(escape(image)).append("\" width=\"").append(iw)
                    .append("\" height=\"").append(ih).append("\"/>\n");
        }
        Iterator<TiledMapTile> it = set.iterator();
        while (it.hasNext()) {
            TiledMapTile tile = it.next();
            MapProperties tp = tile.getProperties();
            StringBuilder props = new StringBuilder();
            properties(tp, "   ", props);
            if (props.length() > 0) {
                out.append("  <tile id=\"").append(tile.getId() - firstgid).append("\">\n").append(props)
                        .append("  </tile>\n");
            }
        }
        out.append(" </tileset>\n");
    }

    private static void properties(MapProperties p, String indent, StringBuilder out) {
        StringBuilder inner = new StringBuilder();
        Iterator<String> keys = p.getKeys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (key.equals("id") || key.equals("x") || key.equals("y") || key.equals("width") || key.equals("height")
                    || key.equals("type") || key.equals("probability")) {
                continue;
            }
            Object v = p.get(key);
            String type = v instanceof Boolean ? "bool" : v instanceof Integer ? "int"
                    : v instanceof Float || v instanceof Double ? "float" : null;
            if (v == null || !(type != null || v instanceof String)) {
                continue;
            }
            inner.append(indent).append(" <property name=\"").append(escape(key)).append('"');
            if (type != null) {
                inner.append(" type=\"").append(type).append('"');
            }
            inner.append(" value=\"").append(escape(String.valueOf(v))).append("\"/>\n");
        }
        if (inner.length() > 0) {
            out.append(indent).append("<properties>\n").append(inner).append(indent).append("</properties>\n");
        }
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
