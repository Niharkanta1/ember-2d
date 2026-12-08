package dev.ember2d.editor.scene;

import static org.assertj.core.api.Assertions.assertThatCode;

import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.type.ImInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Draws typed fields in a real ImGui context without a window (no GL): every component of a demo's schema, unset and
 * with real prefab values. A field without a default (Sprite.params) once threw and closed the editor.
 */
class TypedFieldsPanelDrawTest {

    @BeforeEach
    void createContext() {
        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setDisplaySize(1280, 720);
        io.setDeltaTime(1f / 60f);
        io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
    }

    @AfterEach
    void destroyContext() {
        ImGui.destroyContext();
    }

    private static Path repoRoot() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.exists(p.resolve("settings.gradle"))) {
            p = p.getParent();
        }
        return p;
    }

    private static ComponentSchemaDocument schema() throws IOException {
        String json = """
                { "version": 1, "components": [ { "name": "Sprite", "fields": [
                  {"name": "regionId", "kind": "STRING", "default": null},
                  {"name": "tint", "kind": "COLOR", "default": "#ffffffff"},
                  {"name": "z", "kind": "FLOAT", "default": 0},
                  {"name": "origin", "kind": "VECTOR2", "default": [0, 0]},
                  {"name": "params", "kind": "MATERIAL_PARAMS", "default": null},
                  {"name": "region", "kind": "UNSUPPORTED", "type": "TextureRegion"} ] } ] }""";
        return ComponentSchemaDocument.parse(json, "inline");
    }

    private static void drawFrames(Runnable body) {
        for (int frame = 0; frame < 2; frame++) {
            ImGui.newFrame();
            ImGui.begin("Inspector");
            body.run();
            ImGui.end();
            ImGui.render();
        }
    }

    @Test
    void fieldsWithoutADefaultDraw() throws IOException {
        ComponentSchemaDocument.ComponentTypeSchema sprite = schema().component("Sprite").orElseThrow();
        String pig = "{ \"regionId\": \"tex.pig_walk\", \"origin\": [18, 0], \"z\": 1 }";

        assertThatCode(() -> drawFrames(() -> {
            TypedFieldsPanel.draw(TypedFieldEditor.rows(sprite, pig, null));
            TypedFieldsPanel.draw(TypedFieldEditor.rows(sprite, "{}", null));
        })).doesNotThrowAnyException();
    }

    @Test
    void everyComponentOfEveryBuiltDemoSchemaDraws() throws IOException {
        List<Path> files;
        try (var demos = Files.list(repoRoot().resolve("demos"))) {
            files = demos.map(d -> d.resolve("core/build/ember/component-schema.json")).filter(Files::isRegularFile)
                    .sorted().toList();
        }
        org.junit.jupiter.api.Assumptions.assumeFalse(files.isEmpty(), "no demo schema built");
        for (Path file : files) {
            ComponentSchemaDocument schema = ComponentSchemaDocument.read(file);
            for (String payload : List.of("{}", "{ \"unknownField\": 1 }")) {
                assertThatCode(() -> drawFrames(() -> {
                    for (String name : schema.componentNames()) {
                        ImGui.pushID(name);
                        TypedFieldsPanel.draw(TypedFieldEditor.rows(schema.component(name).orElseThrow(), payload,
                                null));
                        ImGui.popID();
                    }
                })).as(file + " " + payload).doesNotThrowAnyException();
            }
        }
    }
}
