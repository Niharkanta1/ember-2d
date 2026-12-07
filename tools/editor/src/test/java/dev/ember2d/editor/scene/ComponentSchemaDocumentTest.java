package dev.ember2d.editor.scene;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.editor.project.ProjectInspector;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Reading the component schema file (F-049). */
public class ComponentSchemaDocumentTest {

    public static final String SCHEMA = """
            {"version": 1, "setup": "com.example.Setup",
             "components": [
               {"name": "Text", "fields": [
                 {"name": "text", "kind": "STRING", "default": ""},
                 {"name": "align", "kind": "ENUM", "values": ["LEFT", "CENTER", "RIGHT"], "default": "LEFT"},
                 {"name": "color", "kind": "COLOR", "default": "#ffffffff"},
                 {"name": "size", "kind": "FLOAT", "default": 1}]},
               {"name": "Odd", "fields": [{"name": "thing", "kind": "UNSUPPORTED", "type": "Object"}]}],
             "prefabs": {"sign": {"Text": {"text": "Hello", "align": "CENTER"}}}}
            """;

    @TempDir
    Path dir;

    @Test
    void readsComponentsFieldsAndPrefabs() throws IOException {
        ComponentSchemaDocument schema = ComponentSchemaDocument.parse(SCHEMA, "schema.json");
        assertThat(schema.setup()).isEqualTo("com.example.Setup");
        assertThat(schema.componentNames()).containsExactly("Text", "Odd");
        ComponentSchemaDocument.ComponentTypeSchema text = schema.component("Text").orElseThrow();
        assertThat(text.fields()).extracting(ComponentSchemaDocument.FieldSchema::name)
                .containsExactly("text", "align", "color", "size");
        assertThat(text.field("align").orElseThrow().values()).containsExactly("LEFT", "CENTER", "RIGHT");
        assertThat(text.field("align").orElseThrow().defaultJson()).isEqualTo("\"LEFT\"");
        assertThat(schema.component("Odd").orElseThrow().field("thing").orElseThrow().supported()).isFalse();
        assertThat(schema.prefabComponents("sign")).containsKey("Text");
        assertThat(schema.prefabComponents("nothing")).isEmpty();
        assertThat(schema.prefabComponents(null)).isEmpty();
        assertThat(schema.component("Missing")).isEmpty();
    }

    @Test
    void aWrongVersionOrAMalformedFileIsRejectedWithTheSource() {
        assertThatThrownBy(() -> ComponentSchemaDocument.parse("{\"version\": 2, \"components\": []}", "s.json"))
                .isInstanceOf(IOException.class).hasMessageContaining("s.json").hasMessageContaining("version 2");
        assertThatThrownBy(() -> ComponentSchemaDocument.parse("{not json", "s.json"))
                .isInstanceOf(IOException.class).hasMessageContaining("not valid JSON");
        assertThatThrownBy(() -> ComponentSchemaDocument.parse("{\"version\": 1}", "s.json"))
                .isInstanceOf(IOException.class).hasMessageContaining("components");
        assertThatThrownBy(() -> ComponentSchemaDocument.parse(
                "{\"version\": 1, \"components\": [{\"name\": \"A\", \"fields\": [{\"kind\": \"INT\"}]}]}", "s.json"))
                .isInstanceOf(IOException.class).hasMessageContaining("A");
    }

    @Test
    void theSchemaIsStaleWhenMissingOrOlderThanCodeOrPrefabs() throws IOException {
        ProjectInspector.GameProject game = new ProjectInspector.GameProject("my-game", dir, true);
        Path schema = ComponentSchemaDocument.fileFor(game);
        assertThat(schema).isEqualTo(dir.resolve("core/build/ember/component-schema.json"));
        Path source = Files.createDirectories(dir.resolve("core/src/main/java")).resolve("A.java");
        Files.writeString(source, "class A {}");
        Path prefab = Files.createDirectories(dir.resolve("core/assets/prefabs")).resolve("p.json");
        Files.writeString(prefab, "{}");
        assertThat(ComponentSchemaDocument.stale(schema, game)).isTrue();

        Files.createDirectories(schema.getParent());
        Files.writeString(schema, SCHEMA);
        Instant now = Instant.now();
        Files.setLastModifiedTime(source, FileTime.from(now.minusSeconds(60)));
        Files.setLastModifiedTime(prefab, FileTime.from(now.minusSeconds(60)));
        Files.setLastModifiedTime(schema, FileTime.from(now.minusSeconds(10)));
        assertThat(ComponentSchemaDocument.stale(schema, game)).isFalse();

        Files.setLastModifiedTime(prefab, FileTime.from(now));
        assertThat(ComponentSchemaDocument.stale(schema, game)).isTrue();
        Files.setLastModifiedTime(prefab, FileTime.from(now.minusSeconds(60)));
        Files.setLastModifiedTime(source, FileTime.from(now));
        assertThat(ComponentSchemaDocument.stale(schema, game)).isTrue();
    }

    @Test
    void readsAFile() throws IOException {
        Path file = dir.resolve("schema.json");
        Files.writeString(file, SCHEMA);
        assertThat(ComponentSchemaDocument.read(file).componentNames()).contains("Text");
    }
}
