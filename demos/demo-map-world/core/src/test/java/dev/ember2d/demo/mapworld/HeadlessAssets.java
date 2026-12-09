package dev.ember2d.demo.mapworld;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.XmlReader;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * The demo's assets without a window (tests; copied from demo-level-saves, with groups and ids): JSON from the files, and Tiled maps read with a
 * small TMX reader (tiles without textures, their tileset properties, layers, objects with y up as libGDX gives
 * them), enough for room maps and generation.
 */
final class HeadlessAssets {

    static final Path ASSETS = Path.of("assets");

    private HeadlessAssets() {
    }

    static Assets create() {
        return create(new java.util.TreeSet<>());
    }

    /** Assets whose groups load at once; {@code groups} holds the groups loaded and not unloaded. */
    static Assets create(java.util.Set<String> groups) {
        Map<String, String> manifest = new java.util.LinkedHashMap<>();
        Map<String, String> types = new HashMap<>();
        for (JsonValue e = json("manifest.json").get("assets").child; e != null; e = e.next) {
            manifest.put(e.getString("id"), e.getString("path"));
            types.put(e.getString("id"), e.getString("type"));
        }
        Map<String, Object> cache = new HashMap<>();
        return (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> cache.computeIfAbsent((String) args[0], id -> "map".equals(types.get(id))
                            ? map(manifest.get(id)) : json(manifest.get(id)));
                    case "contains", "isLoaded" -> manifest.containsKey((String) args[0]);
                    case "path" -> manifest.getOrDefault((String) args[0], (String) args[0]);
                    case "ids" -> new java.util.ArrayList<>(manifest.keySet());
                    case "loadGroup" -> {
                        groups.add((String) args[0]);
                        yield done((String) args[0]);
                    }
                    case "unloadGroup" -> {
                        groups.remove((String) args[0]);
                        yield null;
                    }
                    case "generation" -> 0;
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
    }

    private static AsyncLoad done(String group) {
        return new AsyncLoad() {
            @Override
            public String group() {
                return group;
            }

            @Override
            public float progress() {
                return 1f;
            }

            @Override
            public boolean isDone() {
                return true;
            }

            @Override
            public void finish() {
            }
        };
    }

    static JsonValue json(String path) {
        try {
            return new JsonReader().parse(Files.readString(ASSETS.resolve(path)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static TiledMap map(String path) {
        try {
            Path file = ASSETS.resolve(path);
            XmlReader.Element root = new XmlReader().parse(Files.readString(file));
            int w = root.getIntAttribute("width");
            int h = root.getIntAttribute("height");
            int tw = root.getIntAttribute("tilewidth");
            int th = root.getIntAttribute("tileheight");
            TiledMap map = new TiledMap();
            MapProperties mp = map.getProperties();
            mp.put("orientation", "orthogonal");
            mp.put("width", w);
            mp.put("height", h);
            mp.put("tilewidth", tw);
            mp.put("tileheight", th);
            properties(root.getChildByName("properties"), mp);
            TiledMapTileSet set = new TiledMapTileSet();
            XmlReader.Element ts = root.getChildByName("tileset");
            int firstgid = ts.getIntAttribute("firstgid");
            XmlReader.Element tsx = new XmlReader().parse(Files.readString(file.getParent()
                    .resolve(ts.getAttribute("source"))));
            int count = tsx.getIntAttribute("tilecount");
            for (int id = 0; id < count; id++) {
                StaticTiledMapTile tile = new StaticTiledMapTile(new TextureRegion());
                tile.setId(firstgid + id);
                set.putTile(firstgid + id, tile);
            }
            for (XmlReader.Element t : tsx.getChildrenByName("tile")) {
                properties(t.getChildByName("properties"),
                        set.getTile(firstgid + t.getIntAttribute("id")).getProperties());
            }
            map.getTileSets().addTileSet(set);
            for (int i = 0; i < root.getChildCount(); i++) {
                XmlReader.Element el = root.getChild(i);
                if (el.getName().equals("layer")) {
                    TiledMapTileLayer layer = new TiledMapTileLayer(w, h, tw, th);
                    layer.setName(el.getAttribute("name"));
                    properties(el.getChildByName("properties"), layer.getProperties());
                    String[] cells = el.getChildByName("data").getText().trim().split("[,\\s]+");
                    for (int k = 0; k < cells.length; k++) {
                        int gid = Integer.parseInt(cells[k]);
                        if (gid != 0) {
                            TiledMapTileLayer.Cell cell = new TiledMapTileLayer.Cell();
                            cell.setTile(set.getTile(gid));
                            layer.setCell(k % w, h - 1 - k / w, cell);
                        }
                    }
                    map.getLayers().add(layer);
                } else if (el.getName().equals("objectgroup")) {
                    MapLayer layer = new MapLayer();
                    layer.setName(el.getAttribute("name"));
                    properties(el.getChildByName("properties"), layer.getProperties());
                    for (XmlReader.Element o : el.getChildrenByName("object")) {
                        float x = o.getFloatAttribute("x");
                        float y = o.getFloatAttribute("y");
                        float ow = o.getFloatAttribute("width", 0f);
                        float oh = o.getFloatAttribute("height", 0f);
                        MapObject object = o.getChildByName("point") == null && ow > 0f
                                ? new RectangleMapObject(x, h * th - y - oh, ow, oh) : new MapObject();
                        object.setName(o.getAttribute("name", null));
                        MapProperties op = object.getProperties();
                        op.put("x", x);
                        op.put("y", h * th - y - oh);
                        op.put("width", ow);
                        op.put("height", oh);
                        if (o.getAttribute("type", null) != null) {
                            op.put("type", o.getAttribute("type"));
                        }
                        properties(o.getChildByName("properties"), op);
                        layer.getObjects().add(object);
                    }
                    map.getLayers().add(layer);
                }
            }
            return map;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void properties(XmlReader.Element props, MapProperties out) {
        if (props == null) {
            return;
        }
        for (XmlReader.Element p : props.getChildrenByName("property")) {
            String type = p.getAttribute("type", "string");
            String value = p.getAttribute("value", "");
            out.put(p.getAttribute("name"), switch (type) {
                case "bool" -> Boolean.parseBoolean(value);
                case "int" -> Integer.parseInt(value);
                case "float" -> Float.parseFloat(value);
                default -> value;
            });
        }
    }
}
