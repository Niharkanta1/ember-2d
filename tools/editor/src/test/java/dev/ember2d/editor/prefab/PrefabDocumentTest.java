package dev.ember2d.editor.prefab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The prefab document and the runtime's file rules (F-053). */
class PrefabDocumentTest {

    @Test
    void componentOperationsKeepOrderAndValues() {
        PrefabDocument doc = PrefabDocument.empty("enemies/slime", 2)
                .addComponent("Health")
                .addComponent("Sprite")
                .updateComponent("Health", "{\"max\": 3}")
                .updateComponent("Sprite", "{\"regionId\": \"tex.slime\", \"flipX\": true}");

        assertThat(doc.components().keySet()).containsExactly("Health", "Sprite");
        assertThat(doc.components().get("Health")).isEqualTo("{\"max\":3}");
        assertThat(doc.removeComponent("Health").components().keySet()).containsExactly("Sprite");
        assertThat(doc.withId("blob").id()).isEqualTo("blob");
        assertThatThrownBy(() -> doc.addComponent("Health")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> doc.updateComponent("Nope", "{}")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> doc.updateComponent("Health", "[1]")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> doc.updateComponent("Health", "{bad")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PrefabDocument.empty("x", 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void toJsonWritesVersionThenComponentsWithTheLineEnding() throws IOException {
        PrefabDocument doc = new PrefabDocument("coin", 1,
                Map.of("Collider", "{\"width\": 0.5, \"sensor\": true}"));

        String lf = doc.toJson("\n");
        assertThat(lf).startsWith("{\n \"version\": 1,\n \"components\": {").endsWith("}\n").doesNotContain("\r");
        assertThat(lf.indexOf("version")).isLessThan(lf.indexOf("components"));
        assertThat(doc.toJson("\r\n")).contains("\r\n").doesNotContain("\r\r");
        assertThat(PrefabDocument.parse("coin", lf, "coin.json")).isEqualTo(doc);
    }

    @Test
    void parseFollowsTheRuntimeRules() throws IOException {
        PrefabDocument doc = PrefabDocument.parse("p",
                "{\"version\": 3, \"components\": {\"B\": {\"x\": 1.5}, \"A\": {}}}", "prefabs/p.json");
        assertThat(doc.version()).isEqualTo(3);
        assertThat(doc.components().keySet()).containsExactly("B", "A");

        assertThatThrownBy(() -> PrefabDocument.parse("p", "{\"components\": {}}", "prefabs/p.json"))
                .isInstanceOf(IOException.class).hasMessageContaining("prefabs/p.json")
                .hasMessageContaining("\"version\" is required");
        assertThatThrownBy(() -> PrefabDocument.parse("p", "{\"version\": 1.5, \"components\": {}}", "f"))
                .hasMessageContaining("version");
        assertThatThrownBy(() -> PrefabDocument.parse("p", "{\"version\": 1, \"components\": {}, \"x\": 1}", "f"))
                .hasMessageContaining("unknown field \"x\"");
        assertThatThrownBy(() -> PrefabDocument.parse("p", "{\"version\": 1}", "f"))
                .hasMessageContaining("\"components\" must be an object");
        assertThatThrownBy(() -> PrefabDocument.parse("p", "{\"version\": 1, \"components\": {\"A\": 3}}", "f"))
                .hasMessageContaining("A: must be an object");
        assertThatThrownBy(() -> PrefabDocument.parse("p", "[1]", "f")).hasMessageContaining("JSON object");
        assertThatThrownBy(() -> PrefabDocument.parse("p", "{oops", "f")).hasMessageContaining("invalid JSON");
    }
}
