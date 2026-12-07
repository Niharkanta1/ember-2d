package dev.ember2d.editor.scene;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Typed component fields without UI (F-049): rows, set/reset, checks and scene problems. */
class TypedFieldsTest {

    private static final String SCHEMA = """
            {"version": 1, "components": [
              {"name": "Text", "fields": [
                {"name": "text", "kind": "STRING", "default": ""},
                {"name": "align", "kind": "ENUM", "values": ["LEFT", "CENTER"], "default": "LEFT"},
                {"name": "size", "kind": "FLOAT", "default": 1}]},
              {"name": "Kitchen", "fields": [
                {"name": "i", "kind": "INT", "default": 0},
                {"name": "b", "kind": "BOOLEAN", "default": false},
                {"name": "tint", "kind": "COLOR", "default": "#ffffffff"},
                {"name": "v", "kind": "VECTOR2", "default": [0, 0]},
                {"name": "r", "kind": "RECTANGLE", "default": null},
                {"name": "path", "kind": "FLOATS", "default": null},
                {"name": "target", "kind": "ENTITY_REF", "default": null},
                {"name": "regions", "kind": "STRING_MAP", "default": {}},
                {"name": "params", "kind": "MATERIAL_PARAMS", "default": null},
                {"name": "thing", "kind": "UNSUPPORTED", "type": "Object"}]}]}
            """;

    private final ComponentSchemaDocument schema;

    TypedFieldsTest() throws IOException {
        schema = ComponentSchemaDocument.parse(SCHEMA, "schema");
    }

    private ComponentSchemaDocument.ComponentTypeSchema type(String name) {
        return schema.component(name).orElseThrow();
    }

    private static JsonValue parse(String json) {
        return new JsonReader().parse(json);
    }

    @Test
    void rowsShowSetValuesDefaultsAndUnknownFields() {
        List<TypedFieldEditor.Row> rows = TypedFieldEditor.rows(type("Text"),
                "{\"text\": \"Hi\", \"txet\": \"oops\"}", null);
        assertThat(rows).extracting(TypedFieldEditor.Row::name).containsExactly("text", "align", "size", "txet");
        assertThat(rows.get(0).set()).isTrue();
        assertThat(rows.get(0).valueJson()).isEqualTo("\"Hi\"");
        assertThat(rows.get(1).set()).isFalse();
        assertThat(rows.get(1).valueJson()).isEqualTo("\"LEFT\"");
        assertThat(rows.get(3).unknown()).isTrue();
        assertThat(rows.get(3).error()).isEqualTo("Unknown field 'txet' in Text");
    }

    @Test
    void prefabValuesAreTheDefaultsOfPrefabEntities() {
        List<TypedFieldEditor.Row> rows = TypedFieldEditor.rows(type("Text"), "{}", "{\"align\": \"CENTER\"}");
        assertThat(rows.get(1).valueJson()).isEqualTo("\"CENTER\"");
        assertThat(rows.get(1).set()).isFalse();
    }

    @Test
    void setAndResetKeepEveryOtherFieldsValue() {
        String payload = "{\"nested\": {\"a\": [1, 2, {\"b\": null}]}, \"text\": \"Hi\", \"flag\": true}";
        String updated = TypedFieldEditor.set(payload, "align", "\"CENTER\"");
        JsonValue before = parse(payload);
        JsonValue after = parse(updated);
        assertThat(after.get("nested").toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json))
                .isEqualTo(before.get("nested").toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json));
        assertThat(after.getString("text")).isEqualTo("Hi");
        assertThat(after.getBoolean("flag")).isTrue();
        assertThat(after.getString("align")).isEqualTo("CENTER");
        assertThat(after.child.name).isEqualTo("nested");   // order kept, new field last

        String replaced = TypedFieldEditor.set(updated, "text", "\"Bye\"");
        assertThat(parse(replaced).get(1).name).isEqualTo("text");
        assertThat(parse(replaced).getString("text")).isEqualTo("Bye");

        String reset = TypedFieldEditor.reset(replaced, "align");
        assertThat(parse(reset).has("align")).isFalse();
        assertThat(parse(reset).getString("text")).isEqualTo("Bye");
    }

    @Test
    void checksFollowWhatTheRuntimeAccepts() {
        ComponentSchemaDocument.ComponentTypeSchema k = type("Kitchen");
        String good = """
                {"i": 3, "b": true, "tint": "#ff8800", "v": {"x": 1, "y": 2}, "r": {"x": 0, "y": 0, "width": 2,
                 "height": 1}, "path": [0, 1.5], "regions": {"a": "b"}, "params": {"u_phase": 0.3}}""";
        assertThat(TypedFieldEditor.rows(k, good, null)).allMatch(r -> r.error() == null || !r.set());

        String bad = """
                {"i": 1.5, "b": "yes", "tint": "orange", "v": [1], "r": [0, 0], "path": ["x"], "target": "Player",
                 "regions": {"a": 1}, "params": 3, "thing": 1}""";
        List<TypedFieldEditor.Row> rows = TypedFieldEditor.rows(k, bad, null);
        assertThat(rows).filteredOn(TypedFieldEditor.Row::set).allMatch(r -> r.error() != null);
        assertThat(rows.stream().filter(r -> r.name().equals("target")).findFirst().orElseThrow().error())
                .contains("Tiled object reference");
        assertThat(TypedFieldEditor.check(type("Text").field("align").orElseThrow(), parse("{\"x\": \"RIGHT\"}")
                .get("x"))).contains("LEFT, CENTER");
        assertThat(TypedFieldEditor.check(k.field("i").orElseThrow(), parse("{\"x\": null}").get("x")))
                .isEqualTo("must not be null");
    }

    @Test
    void widgetValuesConvertToTheDataForms() {
        assertThat(TypedFieldEditor.colorOf("\"#ff000080\"")).containsExactly(1f, 0f, 0f, 128 / 255f);
        assertThat(TypedFieldEditor.colorOf("{\"r\": 0.5}")).containsExactly(0.5f, 0f, 0f, 1f);
        assertThat(TypedFieldEditor.colorJson(new float[] {1f, 0.5f, 0f, 1f})).isEqualTo("\"#ff8000ff\"");
        assertThat(TypedFieldEditor.vectorOf("[1, 2.5]")).containsExactly(1f, 2.5f);
        assertThat(TypedFieldEditor.vectorJson(new float[] {3f, 0.25f})).isEqualTo("[3, 0.25]");
        assertThat(TypedFieldEditor.rectangleJson(new float[] {0f, 1f, 4f, 2f}))
                .isEqualTo("{\"x\": 0, \"y\": 1, \"width\": 4, \"height\": 2}");
        assertThat(TypedFieldEditor.floatsOf("[1, 2]")).containsExactly(1f, 2f);
        assertThat(TypedFieldEditor.floatsJson(new float[] {1f, 0.5f})).isEqualTo("[1, 0.5]");
        assertThat(TypedFieldEditor.string("say \"hi\"")).isEqualTo("\"say \\\"hi\\\"\"");
        assertThat(TypedFieldEditor.text("\"Hi\"")).isEqualTo("Hi");
        assertThat(TypedFieldEditor.text("null")).isEmpty();
        assertThat(TypedFieldEditor.number(0.1f)).isEqualTo("0.1");
    }

    @Test
    void sceneProblemsNameTheEntityComponentAndField() {
        EcsSceneDocument document = EcsSceneDocument.empty().addEntity();
        String id = document.entities().get(0).id();
        document = document.updateEntity(id, "Sign", List.of())
                .addComponent(id, "Text").updateComponent(id, "Text", "{\"align\": \"UP\", \"txet\": 1}")
                .addComponent(id, "Mystery");
        assertThat(TypedFieldEditor.problems(schema, document)).containsExactly(
                "Entity Sign: Text.align: expected one of LEFT, CENTER",
                "Entity Sign: Unknown field 'txet' in Text",
                "Entity Sign: unknown component 'Mystery'");
    }
}
