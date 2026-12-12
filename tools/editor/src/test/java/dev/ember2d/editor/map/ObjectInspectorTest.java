package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.editor.scene.ComponentSchemaDocument;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The object inspector's rows (F-074): prefab fields typed by the component schema, values, hints and checks. */
class ObjectInspectorTest {

    static final String SCHEMA = """
            {"version": 1, "setup": "com.example.Setup",
             "components": [
               {"name": "Health", "fields": [
                 {"name": "max", "kind": "INT", "default": 3},
                 {"name": "armor", "kind": "FLOAT", "default": 0},
                 {"name": "boss", "kind": "BOOLEAN", "default": false}]},
               {"name": "Walker", "fields": [
                 {"name": "speed", "kind": "FLOAT", "default": 1},
                 {"name": "mode", "kind": "ENUM", "values": ["WALK", "RUN"], "default": "WALK"},
                 {"name": "target", "kind": "ENTITY_REF"},
                 {"name": "tint", "kind": "COLOR", "default": "#ffffffff"},
                 {"name": "tags", "kind": "STRING_MAP"},
                 {"name": "brain", "kind": "UNSUPPORTED", "type": "Brain"}]},
               {"name": "Sprite", "fields": [{"name": "regionId", "kind": "STRING", "default": ""}]}],
             "prefabs": {
               "walker": {"Health": {"max": 5}, "Walker": {"speed": 2.5},
                          "Sprite": {"regionId": "atlas/walker", "origin": [8, 0], "flipX": true}},
               "plain": {}}}
            """;

    private static ComponentSchemaDocument schema() throws IOException {
        return ComponentSchemaDocument.parse(SCHEMA, "schema.json");
    }

    private static MapObjectData object(String type, Map<String, MapObjectData.TypedValue> props) {
        return new MapObjectData(1, "w", type, 0f, 0f, 16f, 16f, 0f, MapObjectData.Shape.RECTANGLE, props);
    }

    private static ObjectInspector.FieldRow row(ObjectInspector.Rows rows, String component, String field) {
        return rows.fields().stream().filter(r -> r.component().equals(component) && r.field().equals(field))
                .findFirst().orElseThrow();
    }

    @Test
    void prefabFieldsAreTypedForTiled() throws IOException {
        ObjectInspector.Rows rows = ObjectInspector.rows(object("walker", Map.of()), schema());
        assertThat(rows.problem()).isNull();
        assertThat(rows.fields()).extracting(r -> r.component() + "." + r.field()).containsExactly("Health.max",
                "Health.armor", "Health.boss", "Walker.speed", "Walker.mode", "Walker.target", "Walker.tint",
                "Walker.tags", "Walker.brain", "Sprite.regionId");
        assertThat(row(rows, "Health", "max").tiledType()).isEqualTo("int");
        assertThat(row(rows, "Health", "armor").tiledType()).isEqualTo("float");
        assertThat(row(rows, "Health", "boss").tiledType()).isEqualTo("bool");
        assertThat(row(rows, "Walker", "mode").tiledType()).isEqualTo("string");
        assertThat(row(rows, "Walker", "target").tiledType()).isEqualTo("object");
        assertThat(row(rows, "Walker", "tint").tiledType()).isEqualTo("color");
        assertThat(row(rows, "Walker", "tags").problem()).isNotNull();
        assertThat(row(rows, "Walker", "brain").problem()).contains("Brain");
        // hints: the prefab's value, else the field default
        assertThat(row(rows, "Health", "max").prefabValue()).isEqualTo("5");
        assertThat(row(rows, "Walker", "speed").prefabValue()).isEqualTo("2.5");
        assertThat(row(rows, "Health", "armor").prefabValue()).isEqualTo("0");
        assertThat(row(rows, "Walker", "mode").prefabValue()).isEqualTo("WALK");
        assertThat(rows.fields()).noneMatch(ObjectInspector.FieldRow::set);
    }

    @Test
    void setValuesAreFoundByFullOrBareNameAndTheRestAreCustom() throws IOException {
        Map<String, MapObjectData.TypedValue> props = new LinkedHashMap<>();
        props.put("Health.max", new MapObjectData.TypedValue("int", "9"));
        props.put("speed", new MapObjectData.TypedValue("float", "4"));   // a bare, unique field name
        props.put("requires", new MapObjectData.TypedValue("string", "dash"));
        props.put("note", new MapObjectData.TypedValue("string", "hello"));
        ObjectInspector.Rows rows = ObjectInspector.rows(object("walker", props), schema());
        assertThat(row(rows, "Health", "max").value()).isEqualTo("9");
        assertThat(row(rows, "Health", "max").key()).isEqualTo("Health.max");
        assertThat(row(rows, "Walker", "speed").value()).isEqualTo("4");
        assertThat(row(rows, "Walker", "speed").key()).isEqualTo("speed");
        assertThat(row(rows, "Health", "armor").key()).isEqualTo("Health.armor");
        assertThat(rows.custom()).extracting(ObjectInspector.CustomRow::name).containsExactly("requires", "note");
    }

    @Test
    void aClassPropertySetsItsComponentsFields() throws IOException {
        Map<String, MapObjectData.TypedValue> props = Map.of("Health", new MapObjectData.TypedValue("class", ""));
        ObjectInspector.Rows rows = ObjectInspector.rows(object("walker", props), schema());
        assertThat(row(rows, "Health", "max").fromClass()).isTrue();
        assertThat(row(rows, "Walker", "speed").fromClass()).isFalse();
        assertThat(rows.custom()).isEmpty();
    }

    @Test
    void unknownTypesAndAMissingSchemaAreSaid() throws IOException {
        Map<String, MapObjectData.TypedValue> props = Map.of("x1", new MapObjectData.TypedValue("int", "1"));
        assertThat(ObjectInspector.rows(object("ghost", props), schema()).problem()).contains("not a prefab");
        ObjectInspector.Rows none = ObjectInspector.rows(object("walker", props), null);
        assertThat(none.problem()).contains("schema");
        assertThat(none.custom()).hasSize(1);
        assertThat(ObjectInspector.rows(object("", props), schema()).problem()).isNull();
    }

    @Test
    void valuesAreCheckedAsTheRuntimeTakesThem() throws IOException {
        ObjectInspector.Rows rows = ObjectInspector.rows(object("walker", Map.of()), schema());
        assertThat(ObjectInspector.check(row(rows, "Health", "max"), " 12 ")).isEqualTo("12");
        assertThatThrownBy(() -> ObjectInspector.check(row(rows, "Health", "max"), "1.5"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ObjectInspector.check(row(rows, "Health", "max"), "99999999999"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(ObjectInspector.check(row(rows, "Health", "armor"), "0.50")).isEqualTo("0.5");
        assertThat(ObjectInspector.check(row(rows, "Health", "boss"), "true")).isEqualTo("true");
        assertThatThrownBy(() -> ObjectInspector.check(row(rows, "Health", "boss"), "1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(ObjectInspector.check(row(rows, "Walker", "mode"), "RUN")).isEqualTo("RUN");
        assertThatThrownBy(() -> ObjectInspector.check(row(rows, "Walker", "mode"), "FLY"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("WALK, RUN");
        assertThat(ObjectInspector.check(row(rows, "Walker", "tint"), "#AABBCC")).isEqualTo("#aabbcc");
        assertThat(ObjectInspector.check(row(rows, "Walker", "target"), "7")).isEqualTo("7");
        assertThatThrownBy(() -> ObjectInspector.check(row(rows, "Walker", "target"), "0"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ObjectInspector.check(row(rows, "Walker", "tags"), "{}"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void thePrefabSpriteIsFoundForTheCanvas() throws IOException {
        ObjectInspector.SpriteInfo sprite = ObjectInspector.sprite(schema(), "walker");
        assertThat(sprite).isEqualTo(new ObjectInspector.SpriteInfo("atlas/walker", 8f, 0f, true, false));
        assertThat(ObjectInspector.sprite(schema(), "plain")).isNull();
        assertThat(ObjectInspector.sprite(null, "walker")).isNull();
        assertThat(List.of(ObjectInspector.tiledType("LONG"), ObjectInspector.tiledType("DOUBLE"),
                ObjectInspector.tiledType("VECTOR2"), ObjectInspector.tiledType("RECTANGLE"),
                ObjectInspector.tiledType("FLOATS"))).containsExactly("int", "float", "object", "object", "object");
        assertThat(ObjectInspector.tiledType("MATERIAL_PARAMS")).isNull();
    }
}
