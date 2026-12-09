package dev.ember2d.editor.input;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Input tab's checks and save rules, without drawing (F-063). */
class InputPanelTest {

    @TempDir
    Path temp;

    @Test
    void checksListRuntimeProblemsConflictsAndEmptyActionsAsInfo() throws IOException {
        InputDocument d = InputDocument.empty("input.json").withAction("gameplay", "jump")
                .withAction("gameplay", "fire").withBindings("gameplay", "fire", List.of("SPACE"))
                .withAction("gameplay", "dash").withBindings("gameplay", "dash", List.of("SPACE"));
        assertThat(InputPanel.checks(d)).containsExactly(
                new InputPanel.Check("SPACE is bound to fire and dash in gameplay", false),
                new InputPanel.Check("Action jump in gameplay has no bindings yet", true));
        assertThat(InputPanel.checks(InputDocumentTest.shooter())).isEmpty();
    }

    @Test
    void aFileTheGameWouldNotLoadIsNotSavedAndBuiltInDemosAreNeverSaved() throws IOException {
        Path f = temp.resolve("input.json");
        String bad = "{\n  \"version\": 1,\n  \"contexts\": {\"gameplay\": {\"actions\": {\"jump\": [\"NOPE\"]}}}\n}\n";
        Files.writeString(f, bad);
        InputPanel panel = InputPanel.open(f, "g", null);
        assertThat(panel.readOnly()).isFalse();
        assertThat(panel.problems()).singleElement().asString().startsWith("Input bindings (g): ").contains("NOPE");
        assertThat(panel.save(null)).startsWith("Not saved: the game would not load this file");
        assertThat(Files.readString(f)).isEqualTo(bad);

        Path ok = temp.resolve("ok.json");
        Files.writeString(ok, InputDocument.empty("ok.json").toJson());
        InputPanel demo = InputPanel.open(ok, "demo-input", "Built-in demo: not saved");
        assertThat(demo.save(null)).isEqualTo("Built-in demo: not saved");
        assertThat(demo.dirty()).isFalse();
    }

    @Test
    void aFileThatIsNotJsonOpensReadOnly() throws IOException {
        Path f = temp.resolve("input.json");
        Files.writeString(f, "{ not json");
        InputPanel panel = InputPanel.open(f, "g", null);
        assertThat(panel.readOnly()).isTrue();
        assertThat(panel.problems()).hasSize(1);
        assertThat(InputPanel.swapped(List.of("A", "B", "C"), 0, 2)).containsExactly("C", "B", "A");
    }
}
