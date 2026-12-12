package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.project.GameManifest;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.type.ImInt;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** F-075: the Level Graph tab draws, reports parse problems, and never saves a built-in demo. */
class LevelGraphPanelTest {

    @TempDir
    Path temp;

    private static void frames(LevelGraphPanel panel, GameManifest manifest, int count) {
        ImGui.createContext();
        try {
            ImGuiIO io = ImGui.getIO();
            io.setIniFilename(null);   // never write imgui.ini from a test
            io.setDisplaySize(1400, 800);
            io.setDeltaTime(1f / 60f);
            io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
            for (int i = 0; i < count; i++) {
                ImGui.newFrame();
                ImGui.setNextWindowSize(1380, 780);
                ImGui.begin("Level Graph");
                panel.draw(() -> manifest);
                ImGui.end();
                ImGui.render();
            }
        } finally {
            ImGui.destroyContext();
        }
    }

    @Test
    void theTabDrawsAndDemosAreEditableButNeverSaved() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
        GameManifest manifest = GameManifest.read(assets.resolve("manifest.json"));
        Path file = assets.resolve("levelgen/flooded_dungeon.graph.json");
        String before = Files.readString(file, StandardCharsets.UTF_8);
        LevelGraphPanel panel = LevelGraphPanel.open(file, "Built-in demo: edits are not saved");
        frames(panel, manifest, 3);
        assertThat(panel.problems()).isEmpty();

        panel.selection().add("caves");   // the node form draws
        frames(panel, manifest, 2);
        panel.document().setParam("caves", "smooth", dev.ember2d.editor.io.JsonTree.Node.number(3));
        assertThat(panel.edited()).isTrue();
        assertThat(panel.dirty()).as("a demo is never dirty: it cannot be saved").isFalse();
        assertThat(panel.save()).isEqualTo("Built-in demo: edits are not saved");
        assertThat(Files.readString(file, StandardCharsets.UTF_8)).isEqualTo(before);

        // a broken link shows in the problems
        panel.document().disconnect("out", "in");
        assertThat(panel.problems()).anyMatch(p -> p.contains("output needs an input"));
        frames(panel, manifest, 1);
        panel.undo();
        assertThat(panel.graphProblems()).isEmpty();
    }

    @Test
    void aGameGraphSavesWithItsView() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
        GameManifest manifest = GameManifest.read(assets.resolve("manifest.json"));
        Path file = assets.resolve("levelgen/platformer.graph.json");
        LevelGraphPanel panel = LevelGraphPanel.open(file, null);
        frames(panel, manifest, 2);
        panel.document().moveNodes(java.util.Map.of("chain", new float[] {10f, 20f}));
        assertThat(panel.dirty()).isTrue();
        assertThat(panel.save()).isNull();
        assertThat(panel.dirty()).isFalse();
        GraphDocument again = GraphDocument.load(file);
        assertThat(again.node("chain").x()).isEqualTo(10f);
        assertThat(again.view()).as("the canvas view is saved under editor").isNotNull();
        assertThat(again.problems()).isEmpty();
    }

    @Test
    void aNewGraphIsDirtyUntilSaved() throws IOException {
        Path file = temp.resolve("levelgen/cave.graph.json");
        LevelGraphPanel panel = LevelGraphPanel.create(file, GraphTemplates.text(GraphTemplates.Template.CAVE, null),
                null);
        assertThat(panel.dirty()).isTrue();
        frames(panel, null, 2);
        Files.createDirectories(file.getParent());
        assertThat(panel.save()).isNull();
        assertThat(GraphDocument.load(file).problems()).isEmpty();
    }
}
