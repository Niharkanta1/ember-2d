package dev.ember2d.data;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The editor's component schema export (F-049). */
class ComponentSchemaTest {

    private static JsonValue schema(ComponentRegistry registry, Map<String, JsonValue> prefabs) {
        return new JsonReader().parse(ComponentSchema.toJson("x.Setup", registry, prefabs));
    }

    private static JsonValue component(JsonValue schema, String name) {
        for (JsonValue c = schema.get("components").child; c != null; c = c.next) {
            if (c.getString("name").equals(name)) {
                return c;
            }
        }
        throw new AssertionError("no component " + name);
    }

    private static JsonValue field(JsonValue component, String name) {
        for (JsonValue f = component.get("fields").child; f != null; f = f.next) {
            if (f.getString("name").equals(name)) {
                return f;
            }
        }
        throw new AssertionError("no field " + name);
    }

    @Test
    void everyFieldKindIsWrittenWithItsDefault() {
        ComponentRegistry registry = new ComponentRegistry();
        new TestComponents.Setup().register(registry);
        JsonValue schema = schema(registry, Map.of());
        assertThat(schema.getInt("version")).isEqualTo(ComponentSchema.VERSION);
        assertThat(schema.getString("setup")).isEqualTo("x.Setup");

        JsonValue kitchen = component(schema, "Kitchen");
        assertThat(field(kitchen, "i").getString("kind")).isEqualTo("INT");
        assertThat(field(kitchen, "i").getLong("default")).isEqualTo(1);
        assertThat(field(kitchen, "l").getString("kind")).isEqualTo("LONG");
        assertThat(field(kitchen, "f").getString("kind")).isEqualTo("FLOAT");
        assertThat(field(kitchen, "d").getString("kind")).isEqualTo("DOUBLE");
        assertThat(field(kitchen, "b").getString("kind")).isEqualTo("BOOLEAN");
        assertThat(field(kitchen, "b").getBoolean("default")).isFalse();
        assertThat(field(kitchen, "s").getString("kind")).isEqualTo("STRING");
        assertThat(field(kitchen, "s").getString("default")).isEqualTo("x");
        assertThat(field(kitchen, "color").getString("kind")).isEqualTo("COLOR");
        assertThat(field(kitchen, "color").get("default").isNull()).isTrue();
        assertThat(field(kitchen, "tint").getString("default")).isEqualTo("#ffffffff");
        assertThat(field(kitchen, "v").getString("kind")).isEqualTo("VECTOR2");
        assertThat(field(kitchen, "v").get("default").asFloatArray()).containsExactly(0f, 0f);
        assertThat(field(kitchen, "r").getString("kind")).isEqualTo("RECTANGLE");
        assertThat(field(kitchen, "path").getString("kind")).isEqualTo("FLOATS");
        assertThat(field(kitchen, "ref").getString("kind")).isEqualTo("ENTITY_REF");
        assertThat(field(kitchen, "ref").get("default").isNull()).isTrue();
    }

    @Test
    void enumValuesAreListedInDeclarationOrder() {
        ComponentRegistry registry = new ComponentRegistry();
        new TestComponents.Setup().register(registry);
        JsonValue mode = field(component(schema(registry, Map.of()), "Kitchen"), "mode");
        assertThat(mode.getString("kind")).isEqualTo("ENUM");
        assertThat(mode.get("values").asStringArray()).containsExactly("CALM", "ANGRY");
        assertThat(mode.getString("default")).isEqualTo("CALM");
    }

    @Test
    void unsupportedFieldsAreMarkedWithTheirType() {
        ComponentRegistry registry = new ComponentRegistry();
        new TestComponents.Setup().register(registry);
        JsonValue kitchen = component(schema(registry, Map.of()), "Kitchen");
        assertThat(field(kitchen, "anything").getString("kind")).isEqualTo("UNSUPPORTED");
        assertThat(field(kitchen, "anything").getString("type")).isEqualTo("Object");
        assertThat(field(kitchen, "fixed").getString("type")).isEqualTo("int (final)");
    }

    @Test
    void engineComponentsComeFirstAndRectangleAndColourDefaultsUseTheDataForms() {
        ComponentRegistry registry = new ComponentRegistry();
        JsonValue schema = schema(registry, Map.of());
        assertThat(schema.get("components").child.getString("name")).isEqualTo("Transform");
        JsonValue text = component(schema, "Text");
        assertThat(field(text, "color").getString("default")).matches("#[0-9a-f]{8}");
    }

    @Test
    void prefabComponentsAreIncludedSortedById() {
        ComponentRegistry registry = new ComponentRegistry();
        Map<String, JsonValue> prefabs = new LinkedHashMap<>();
        prefabs.put("slime", new JsonReader().parse("{\"version\":1,\"components\":{\"Text\":{\"text\":\"hi\"}}}"));
        prefabs.put("coin", new JsonReader().parse("{\"components\":{}}"));
        JsonValue out = schema(registry, prefabs).get("prefabs");
        assertThat(out.child.name).isEqualTo("coin");
        assertThat(out.get("slime").get("Text").getString("text")).isEqualTo("hi");
    }

    @Test
    void mainWritesTheFileWithPrefabsFromTheManifest(@TempDir Path dir) throws IOException {
        Path assets = Files.createDirectories(dir.resolve("assets/prefabs"));
        Files.writeString(assets.resolve("coin.json"), "{\"version\":1,\"components\":{\"Coin\":{\"value\":5}}}");
        Files.writeString(dir.resolve("assets/manifest.json"),
                "{\"assets\":[{\"id\":\"coin\",\"type\":\"prefab\",\"path\":\"prefabs/coin.json\"}]}");
        File out = dir.resolve("build/ember/component-schema.json").toFile();

        ComponentSchema.main(new String[] {TestComponents.Setup.class.getName(),
                dir.resolve("assets").toString(), out.getPath()});

        JsonValue schema = new JsonReader().parse(Files.readString(out.toPath(), StandardCharsets.UTF_8));
        assertThat(schema.get("prefabs").get("coin").get("Coin").getInt("value")).isEqualTo(5);
        assertThat(component(schema, "Coin")).isNotNull();
    }

    @Test
    void aGameWithoutAManifestStillGetsASchema(@TempDir Path dir) throws IOException {
        File out = dir.resolve("schema.json").toFile();
        ComponentSchema.main(new String[] {TestComponents.Setup.class.getName(), dir.toString(), out.getPath()});
        JsonValue schema = new JsonReader().parse(Files.readString(out.toPath()));
        assertThat(schema.get("prefabs").size).isZero();
    }
}
