package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.XmlReader;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.state.LevelChanges;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The changes a pinned level's working map holds (F-076): the map the Map tab edited, compared with the level as
 * generated. Tiles by layer and cell; objects by their {@code genId} property (written by {@code LevelExport}):
 * moved, with changed or new properties, removed when missing, added when they have none. What F-073's change format
 * cannot hold (a new tile layer, an object moved to another layer, a removed property, a resized object) is reported
 * in {@link Result#warnings} and not kept.
 */
final class PinnedDiff {

    /** Positions closer than this (cells) count as unmoved. */
    static final float EPSILON = 1e-3f;

    /** The changes and what could not be kept. */
    record Result(LevelChanges changes, List<String> warnings) {
    }

    private PinnedDiff() {
    }

    static Result of(GeneratedLevel generated, String workTmx) {
        XmlReader.Element map = new XmlReader().parse(workTmx);
        int w = map.getIntAttribute("width");
        int h = map.getIntAttribute("height");
        float ts = map.getFloatAttribute("tilewidth", generated.tileSize());
        LevelChanges changes = new LevelChanges();
        List<String> warnings = new ArrayList<>();
        if (w != generated.grid().width() || h != generated.grid().height()) {
            warnings.add("the map was resized (" + w + "x" + h + "); pinned levels keep the generated size");
        }
        TileLayers layers = generated.layers();
        Set<String> seen = new HashSet<>();
        for (XmlReader.Element layer : map.getChildrenByNameRecursively("layer")) {
            String name = layer.getAttribute("name", "");
            seen.add(name);
            TileLayers.Layer gen = layers.find(name);
            int[] cells = csv(layer, w, h);
            boolean any = false;
            for (int y = 0; y < Math.min(h, generated.grid().height()); y++) {
                for (int x = 0; x < Math.min(w, generated.grid().width()); x++) {
                    int gid = cells[(h - 1 - y) * w + x];   // TMX rows go top down
                    int was = gen == null ? 0 : gen.get(x, y);
                    if (gid != was) {
                        if (gen == null) {
                            any = true;
                        } else {
                            changes.setTile(name, x, y, gid);
                        }
                    }
                }
            }
            if (gen == null && any) {
                warnings.add("tile layer \"" + name + "\" is not in the generated level: its tiles are not kept "
                        + "(paint on a generated layer)");
            }
        }
        for (TileLayers.Layer gen : layers.all()) {
            if (!seen.contains(gen.name)) {   // a deleted layer: its cells cleared
                for (int y = 0; y < generated.grid().height(); y++) {
                    for (int x = 0; x < generated.grid().width(); x++) {
                        if (gen.get(x, y) != 0) {
                            changes.setTile(gen.name, x, y, 0);
                        }
                    }
                }
            }
        }

        Map<String, PlacedObjects.PlacedObject> byId = new HashMap<>();
        for (PlacedObjects.PlacedObject o : generated.objects().all()) {
            if (o.genId != null) {
                byId.put(o.genId, o);
            }
        }
        Set<String> kept = new HashSet<>();
        for (XmlReader.Element group : map.getChildrenByNameRecursively("objectgroup")) {
            String layerName = group.getAttribute("name", "objects");
            for (XmlReader.Element o : group.getChildrenByName("object")) {
                Map<String, Object> props = properties(o);
                Object genId = props.remove("genId");
                float width = o.getFloatAttribute("width", 0f) / ts;
                float height = o.getFloatAttribute("height", 0f) / ts;
                float x = o.getFloatAttribute("x", 0f) / ts;
                float y = h - o.getFloatAttribute("y", 0f) / ts - (o.getChildByName("point") != null ? 0f : height);
                PlacedObjects.PlacedObject gen = genId == null ? null : byId.get(String.valueOf(genId));
                if (gen == null) {
                    String type = o.getAttribute("type", o.getAttribute("class", ""));
                    String id = changes.addObject(type, layerName, x, y);
                    for (Map.Entry<String, Object> p : props.entrySet()) {
                        set(changes, id, p.getKey(), p.getValue());
                    }
                    continue;
                }
                kept.add(gen.genId);
                String genLayer = gen.layer == null ? "objects" : gen.layer;
                if (!genLayer.equals(layerName)) {
                    warnings.add("object " + gen.genId + " moved to layer \"" + layerName + "\": pinned levels keep "
                            + "its layer \"" + genLayer + "\"");
                }
                if (Math.abs(gen.x - x) > EPSILON || Math.abs(gen.y - y) > EPSILON) {
                    changes.moveObject(gen.genId, x, y);
                }
                if (Math.abs(gen.width - width) > EPSILON || Math.abs(gen.height - height) > EPSILON) {
                    warnings.add("object " + gen.genId + " was resized: pinned levels keep its size");
                }
                for (Map.Entry<String, Object> p : props.entrySet()) {
                    Object was = gen.properties.get(p.getKey());
                    if (!same(was, p.getValue())) {
                        set(changes, gen.genId, p.getKey(), p.getValue());
                    }
                }
                for (ObjectMap.Entry<String, Object> e : gen.properties.entries()) {
                    if (!props.containsKey(e.key)) {
                        warnings.add("object " + gen.genId + ": property \"" + e.key + "\" was removed; pinned "
                                + "levels can change a property but not remove it");
                    }
                }
            }
        }
        for (PlacedObjects.PlacedObject o : generated.objects().all()) {
            if (o.genId != null && !kept.contains(o.genId)) {
                changes.removeObject(o.genId);
            }
        }
        return new Result(changes, warnings);
    }

    private static int[] csv(XmlReader.Element layer, int w, int h) {
        int[] out = new int[w * h];
        XmlReader.Element data = layer.getChildByName("data");
        if (data == null || data.getText() == null) {
            return out;
        }
        if (!"csv".equals(data.getAttribute("encoding", ""))) {
            throw new IllegalArgumentException("layer \"" + layer.getAttribute("name", "") + "\": only CSV tile data "
                    + "is read (the Map tab writes CSV)");
        }
        String[] parts = data.getText().split(",");
        for (int i = 0; i < Math.min(parts.length, out.length); i++) {
            String s = parts[i].trim();
            out[i] = s.isEmpty() ? 0 : (int) Long.parseLong(s);   // gids with flip bits are above Integer.MAX_VALUE
        }
        return out;
    }

    private static Map<String, Object> properties(XmlReader.Element o) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        XmlReader.Element props = o.getChildByName("properties");
        if (props == null) {
            return out;
        }
        for (XmlReader.Element p : props.getChildrenByName("property")) {
            String value = p.getAttribute("value", p.getText() == null ? "" : p.getText());
            String type = p.getAttribute("type", "string");
            Object v = switch (type) {
                case "int" -> Integer.parseInt(value.trim());
                case "float" -> Float.parseFloat(value.trim());
                case "bool" -> Boolean.parseBoolean(value.trim());
                default -> value;
            };
            out.put(p.getAttribute("name"), v);
        }
        return out;
    }

    private static boolean same(Object a, Object b) {
        if (a instanceof Number x && b instanceof Number y && (a instanceof Float || b instanceof Float)) {
            return Math.abs(x.floatValue() - y.floatValue()) <= 1e-6f * Math.max(1f, Math.abs(x.floatValue()));
        }
        return Objects.equals(a, b);
    }

    private static void set(LevelChanges c, String id, String key, Object v) {
        if (v instanceof Integer i) {
            c.setProperty(id, key, i);
        } else if (v instanceof Float f) {
            c.setProperty(id, key, f);
        } else if (v instanceof Boolean b) {
            c.setProperty(id, key, b);
        } else {
            c.setProperty(id, key, String.valueOf(v));
        }
    }
}
