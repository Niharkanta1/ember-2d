package dev.ember2d.editor.prefab;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.ComponentSchemaDocumentTest;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Prefab checks against the component schema, and old versions (F-053). */
class PrefabValidatorTest {

    @Test
    void reportsEachProblemWithFileComponentAndField() throws IOException {
        ComponentSchemaDocument schema = ComponentSchemaDocument.parse(ComponentSchemaDocumentTest.SCHEMA, "s");
        PrefabDocument doc = new PrefabDocument("signs/big", 1, new LinkedHashMap<>(Map.of(
                "Text", "{\"text\": 3, \"align\": \"MIDDLE\", \"sizee\": 2, \"size\": 2}",
                "Ghost", "{}")));

        assertThat(PrefabValidator.validate(doc, schema)).containsExactlyInAnyOrder(
                "prefabs/signs/big.json: Text.text: expected a string",
                "prefabs/signs/big.json: Text.align: expected one of LEFT, CENTER, RIGHT",
                "prefabs/signs/big.json: Text.sizee: unknown field",
                "prefabs/signs/big.json: unknown component 'Ghost'");
        assertThat(PrefabValidator.validate(doc, null)).as("no schema: nothing more to check").isEmpty();
        assertThat(PrefabValidator.validate(new PrefabDocument("ok", 1,
                Map.of("Text", "{\"text\": \"Hi\", \"align\": \"RIGHT\"}")), schema)).isEmpty();
    }

    @Test
    void filesBelowTheHighestVersionAreFlagged() {
        Map<String, Integer> versions = new LinkedHashMap<>();
        versions.put("player", 2);
        versions.put("enemy/pig", 1);
        versions.put("coin", 2);

        assertThat(PrefabValidator.highest(versions)).isEqualTo(2);
        assertThat(PrefabValidator.highest(Map.of())).isEqualTo(1);
        assertThat(PrefabValidator.oldVersions(versions)).singleElement().asString()
                .startsWith("prefabs/enemy/pig.json: version 1 is older than version 2")
                .contains("addMigration");
        assertThat(PrefabValidator.oldVersions(Map.of("a", 1, "b", 1))).isEmpty();
    }
}
