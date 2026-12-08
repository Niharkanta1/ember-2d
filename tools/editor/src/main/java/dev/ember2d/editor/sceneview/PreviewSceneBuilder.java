package dev.ember2d.editor.sceneview;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.SerializationException;
import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.TypedFieldEditor;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.MaterialParams;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Turns the open scene into what the Scene View draws (F-050): one item per entity with its {@code Sprite} and
 * {@code Text} values, the prefab's payloads (from the component schema, F-049) under the scene's own fields. Entities
 * with nothing drawable become markers. No GL: the panel resolves regions and fonts.
 */
final class PreviewSceneBuilder {

    /** What the Scene View draws for one entity; {@code sprite} and {@code text} are null when not drawn. */
    record PreviewItem(String entityId, String name, float x, float y, float rotation, float scaleX, float scaleY,
                       SpriteItem sprite, TextItem text) {

        boolean marker() {
            return sprite == null && text == null;
        }
    }

    /** A sprite's drawing values; {@code missing} when its asset is not in the manifest (drawn as a magenta box). */
    record SpriteItem(String regionId, boolean flipX, boolean flipY, float originX, float originY, float[] tint,
                      String layer, float z, boolean missing, String materialId, String paramsJson) {
    }

    /** A text's drawing values; {@code missing} when its font is not in the manifest. */
    record TextItem(String font, String text, float[] color, float scale, String align, float wrapWidth,
                    float offsetX, float offsetY, String layer, boolean missing) {
    }

    static final String DEFAULT_LAYER = "world";

    private PreviewSceneBuilder() {
    }

    /**
     * Builds the items in scene order.
     *
     * @param schema      the component schema for prefab payloads; null when there is none
     * @param assetListed whether the game's manifest lists an asset ID
     * @param problems    receives one message per asset ID the manifest does not list
     */
    static List<PreviewItem> build(EcsSceneDocument document, ComponentSchemaDocument schema,
            Predicate<String> assetListed, Consumer<String> problems) {
        List<PreviewItem> items = new ArrayList<>();
        for (EcsSceneDocument.EntityDocument entity : document.entities()) {
            Map<String, JsonValue> components = merged(entity, schema);
            String label = entity.name() == null || entity.name().isBlank() ? entity.id() : entity.name();
            float rotation = 0f;
            float scaleX = 1f;
            float scaleY = 1f;
            JsonValue transform = components.get("Transform");
            if (transform != null) {   // only prefabs carry a Transform; scenes use "position"
                rotation = transform.getFloat("rotation", 0f);
                float[] scale = vector(transform.get("scale"));
                if (scale != null) {
                    scaleX = scale[0];
                    scaleY = scale[1];
                }
            }
            SpriteItem sprite = sprite(components.get("Sprite"), label, assetListed, problems);
            TextItem text = text(components.get("Text"), label, assetListed, problems);
            items.add(new PreviewItem(entity.id(), label, entity.x(), entity.y(), rotation, scaleX, scaleY, sprite,
                    text));
        }
        return items;
    }

    /**
     * The scene's {@code ParticleSource} entities (F-061): the effect ID and the entity's position plus the source's
     * offset, with prefab payloads merged as for sprites.
     */
    static List<SceneParticles.Item> particles(EcsSceneDocument document, ComponentSchemaDocument schema) {
        List<SceneParticles.Item> out = new ArrayList<>();
        for (EcsSceneDocument.EntityDocument entity : document.entities()) {
            JsonValue source = merged(entity, schema).get("ParticleSource");
            if (source == null) {
                continue;
            }
            String effect = string(source, "effect");
            if (effect == null || effect.isBlank()) {
                continue;
            }
            out.add(new SceneParticles.Item(entity.id(), effect, entity.x() + source.getFloat("offsetX", 0f),
                    entity.y() + source.getFloat("offsetY", 0f)));
        }
        return out;
    }

    /**
     * Every asset ID the items need: region assets ({@code atlas} of {@code atlas/region}), fonts and game materials
     * (F-059; built-in materials are not assets).
     */
    static List<String> assetIds(List<PreviewItem> items) {
        List<String> ids = new ArrayList<>();
        for (PreviewItem item : items) {
            if (item.sprite() != null && !item.sprite().missing()) {
                add(ids, assetOf(item.sprite().regionId()));
                String material = item.sprite().materialId();
                if (material != null && !BUILT_IN_MATERIALS.contains(material)) {
                    add(ids, material);
                }
            }
            if (item.text() != null && !item.text().missing()) {
                add(ids, item.text().font());
            }
        }
        return ids;
    }

    private static final java.util.Set<String> BUILT_IN_MATERIALS = java.util.Set.of(MaterialLibrary.WIND,
            MaterialLibrary.DISSOLVE, MaterialLibrary.SCROLL, MaterialLibrary.WATER);

    /** A sprite's {@code params} JSON as runtime values (numbers, 1 to 4 numbers, {@code "#rrggbbaa"}). */
    static MaterialParams params(String json) {
        MaterialParams params = new MaterialParams();
        JsonValue root = json == null ? null : parse(json);
        for (JsonValue v = root == null ? null : root.child; v != null; v = v.next) {
            try {
                if (v.isNumber()) {
                    params.set(v.name, v.asFloat());
                } else if (v.isString() && v.asString().startsWith("#")) {
                    params.set(v.name, Color.valueOf(v.asString()));
                } else if (v.isArray() && v.size >= 1 && v.size <= 4) {
                    float[] f = v.asFloatArray();
                    switch (f.length) {
                        case 1 -> params.set(v.name, f[0]);
                        case 2 -> params.set(v.name, f[0], f[1]);
                        case 3 -> params.set(v.name, f[0], f[1], f[2]);
                        default -> params.set(v.name, f[0], f[1], f[2], f[3]);
                    }
                }
            } catch (RuntimeException e) {
                // a value the runtime would not read either: left out
            }
        }
        return params;
    }

    /** The asset ID of a region ID: the part before '/', or the whole ID for a texture. */
    static String assetOf(String regionId) {
        int slash = regionId.indexOf('/');
        return slash < 0 ? regionId : regionId.substring(0, slash);
    }

    private static void add(List<String> ids, String id) {
        if (!ids.contains(id)) {
            ids.add(id);
        }
    }

    /** The prefab's payloads with the scene's fields on top (a field the scene sets replaces the prefab's). */
    private static Map<String, JsonValue> merged(EcsSceneDocument.EntityDocument entity, ComponentSchemaDocument schema) {
        Map<String, JsonValue> result = new LinkedHashMap<>();
        if (entity.prefab() != null && schema != null) {
            for (Map.Entry<String, String> e : schema.prefabComponents(entity.prefab()).entrySet()) {
                JsonValue payload = parse(e.getValue());
                if (payload != null) {
                    result.put(e.getKey(), payload);
                }
            }
        }
        for (Map.Entry<String, String> e : entity.components().entrySet()) {
            JsonValue payload = parse(e.getValue());
            if (payload == null) {
                continue;
            }
            JsonValue base = result.get(e.getKey());
            if (base == null) {
                result.put(e.getKey(), payload);
                continue;
            }
            for (JsonValue field = payload.child; field != null; field = field.next) {
                base.remove(field.name);
                // a fresh copy: addChild relinks the node, which would cut the payload's own list
                base.addChild(field.name, new JsonReader().parse("{\"v\": " + TypedFieldEditor.json(field) + "}")
                        .get("v"));
            }
        }
        return result;
    }

    private static SpriteItem sprite(JsonValue sprite, String label, Predicate<String> assetListed,
            Consumer<String> problems) {
        if (sprite == null || !sprite.getBoolean("visible", true)) {
            return null;
        }
        String regionId = string(sprite, "regionId");
        if (regionId == null || regionId.isBlank()) {
            return null;   // set from code (an animation, a region): not previewed
        }
        boolean missing = !assetListed.test(assetOf(regionId));
        if (missing) {
            problems.accept("Entity " + label + ": Sprite.regionId '" + regionId + "' is not in the manifest");
        }
        float[] origin = vector(sprite.get("origin"));
        float[] tint = color(sprite.get("tint"));
        String materialId = string(sprite, "materialId");
        JsonValue params = sprite.get("params");
        return new SpriteItem(regionId, sprite.getBoolean("flipX", false), sprite.getBoolean("flipY", false),
                origin == null ? 0f : origin[0], origin == null ? 0f : origin[1], tint,
                layer(sprite), sprite.getFloat("z", 0f), missing,
                materialId == null || materialId.isBlank() ? null : materialId,
                params != null && params.isObject() ? TypedFieldEditor.json(params) : null);
    }

    private static TextItem text(JsonValue text, String label, Predicate<String> assetListed,
            Consumer<String> problems) {
        if (text == null) {
            return null;
        }
        String font = string(text, "font");
        String value = string(text, "text");
        if (font == null || font.isBlank() || value == null || value.isEmpty()) {
            return null;   // the game draws nothing without a font or text
        }
        boolean missing = !assetListed.test(font);
        if (missing) {
            problems.accept("Entity " + label + ": Text.font '" + font + "' is not in the manifest");
        }
        float[] offset = vector(text.get("offset"));
        String align = string(text, "align");
        return new TextItem(font, value, color(text.get("color")), text.getFloat("scale", 1f),
                align == null ? "LEFT" : align, text.getFloat("wrapWidth", 0f),
                offset == null ? 0f : offset[0], offset == null ? 0f : offset[1], layer(text), missing);
    }

    private static String layer(JsonValue payload) {
        String layer = string(payload, "layer");
        return layer == null || layer.isBlank() ? DEFAULT_LAYER : layer;
    }

    private static String string(JsonValue payload, String field) {
        JsonValue v = payload.get(field);
        return v == null || !v.isString() ? null : v.asString();
    }

    private static float[] vector(JsonValue value) {
        return value == null ? null : TypedFieldEditor.vectorOf(TypedFieldEditor.json(value));
    }

    private static float[] color(JsonValue value) {
        float[] c = value == null ? null : TypedFieldEditor.colorOf(TypedFieldEditor.json(value));
        return c == null ? new float[] {1f, 1f, 1f, 1f} : c;
    }

    private static JsonValue parse(String json) {
        try {
            JsonValue value = new JsonReader().parse(json);
            return value != null && value.isObject() ? value : null;
        } catch (SerializationException e) {
            return null;
        }
    }
}
