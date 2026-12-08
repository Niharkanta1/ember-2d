package dev.ember2d.editor.material;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import dev.ember2d.render.MaterialLibrary;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.type.ImInt;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Draws Material tabs in a real ImGui context without a window (no GL, so the preview is off). */
class MaterialPanelDrawTest {

    @TempDir
    Path assets;
    private final List<Path> saved = new ArrayList<>();
    private final List<String> copied = new ArrayList<>();

    @BeforeEach
    void createContext() throws IOException {
        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setDisplaySize(1280, 720);
        io.setDeltaTime(1f / 60f);
        io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
        Files.createDirectories(assets.resolve("materials"));
        Files.writeString(assets.resolve("materials/glow.frag"), MaterialTemplates.TINT_FLASH.source()
                + "uniform vec2 u_extra;\nuniform sampler2D u_noise;\n");
        Files.writeString(assets.resolve("materials/glow.material.json"), """
                {"fragment": "shader.materials/glow.frag", "uniforms": {"u_tint": "#ffd27aff", "u_strength": 0.6}}
                """);
    }

    @AfterEach
    void destroyContext() {
        ImGui.destroyContext();
    }

    private MaterialPanel.Host host() {
        return new MaterialPanel.Host() {
            @Override
            public Path assetsDir() {
                return assets;
            }

            @Override
            public String materialIdFor(Path file) {
                return "material.glow";
            }

            @Override
            public Path fileFor(String assetId) {
                return assetId.equals("shader.materials/glow.frag") ? assets.resolve("materials/glow.frag") : null;
            }

            @Override
            public List<String> idsOfType(String type) {
                return switch (type) {
                    case "shader" -> List.of("shader.materials/glow.frag");
                    case "texture" -> List.of("texture.noise");
                    default -> List.of();
                };
            }

            @Override
            public String externalShaderEditor() {
                return null;
            }

            @Override
            public void saved(Path file) {
                saved.add(file);
            }

            @Override
            public void copyAsNew(String builtInId) {
                copied.add(builtInId);
            }
        };
    }

    private static void drawFrames(MaterialPanel panel, MaterialPanel.Host host) {
        for (int frame = 0; frame < 2; frame++) {
            ImGui.newFrame();
            ImGui.begin("Material");
            panel.draw(host);
            ImGui.end();
            ImGui.render();
        }
    }

    @Test
    void gameMaterialDrawsAndListsShaderUniformsNotInTheFile() {
        MaterialPanel panel = MaterialPanel.open(assets.resolve("materials/glow.material.json"), null, assets);
        try {
            assertThatCode(() -> drawFrames(panel, host())).doesNotThrowAnyException();
            assertThat(panel.fragmentSource()).contains("u_strength");
            assertThat(panel.declaredNotInFile()).containsExactly("u_extra", "u_noise");
            assertThat(panel.showsAsColor("u_tint", panel.document().uniforms().get("u_tint"))).isTrue();
            panel.setShowAsColor("u_tint", false);
            assertThat(panel.showsAsColor("u_tint", panel.document().uniforms().get("u_tint"))).isFalse();
            assertThat(panel.dirty()).isFalse();
            assertThat(panel.problems()).isEmpty();
        } finally {
            panel.dispose();
        }
    }

    @Test
    void editsUndoAndSaveByteForByteWhenChangedBack() throws IOException {
        Path file = assets.resolve("materials/glow.material.json");
        String before = Files.readString(file);
        MaterialPanel panel = MaterialPanel.open(file, null, assets);
        try {
            MaterialDocument doc = panel.document();
            panel.record(doc.withUniform("u_strength", Uniform.of(1.2f)), "u_strength");
            assertThat(panel.dirty()).isTrue();
            assertThat(panel.undoLabel()).isEqualTo("u_strength");
            panel.undo();
            assertThat(panel.dirty()).isFalse();
            panel.redo();
            assertThat(panel.save(host())).isNull();
            assertThat(saved).containsExactly(file);
            assertThat(MaterialDocument.load(file).uniforms().get("u_strength")).isEqualTo(Uniform.of(1.2f));
            panel.record(panel.document().withUniform("u_strength", Uniform.of(0.6f)), "u_strength");
            panel.save(host());
            assertThat(Files.readString(file)).isEqualTo(before);   // changed back: the original bytes
        } finally {
            panel.dispose();
        }
    }

    @Test
    void shaderChangeOnDiskIsSeenByThePoll() throws IOException {
        MaterialPanel panel = MaterialPanel.open(assets.resolve("materials/glow.material.json"), null, assets);
        try {
            assertThat(panel.poll(host(), 0f)).isTrue();   // first read
            assertThat(panel.poll(host(), MaterialPanel.POLL_SECONDS)).isFalse();
            Path frag = assets.resolve("materials/glow.frag");
            Files.writeString(frag, Files.readString(frag) + "uniform float u_more;\n");
            Files.setLastModifiedTime(frag, FileTime.fromMillis(Files.getLastModifiedTime(frag).toMillis() + 2000));
            assertThat(panel.poll(host(), 0.1f)).isFalse();   // not yet half a second
            assertThat(panel.poll(host(), MaterialPanel.POLL_SECONDS)).isTrue();
            assertThat(panel.declaredNotInFile()).contains("u_more");
        } finally {
            panel.dispose();
        }
    }

    @Test
    void builtInDrawsAndOffersACopy() {
        for (String id : List.of(MaterialLibrary.WATER, MaterialLibrary.DISSOLVE, MaterialLibrary.SCROLL,
                MaterialLibrary.WIND)) {
            MaterialPanel panel = MaterialPanel.builtIn(id, assets);
            try {
                assertThatCode(() -> drawFrames(panel, host())).doesNotThrowAnyException();
                assertThat(panel.file()).isNull();
                assertThat(panel.saveBlockedReason()).contains("Built-in");
                panel.record(panel.document().withUniform(panel.document().uniforms().keySet().iterator().next(),
                        Uniform.of(0.5f)), "x");
                assertThat(panel.edited()).isTrue();
                assertThat(panel.dirty()).isFalse();
                assertThat(panel.save(host())).isNotNull();
            } finally {
                panel.dispose();
            }
        }
    }

    @Test
    void brokenFileOpensReadOnly() throws IOException {
        Path broken = assets.resolve("materials/broken.material.json");
        Files.writeString(broken, "{ not json");
        MaterialPanel panel = MaterialPanel.open(broken, null, assets);
        try {
            assertThatCode(() -> drawFrames(panel, host())).doesNotThrowAnyException();
            assertThat(panel.readOnly()).isTrue();
            assertThat(panel.problems()).singleElement().asString().contains("broken.material.json");
            assertThat(panel.save(host())).isNotNull();
        } finally {
            panel.dispose();
        }
    }

    @Test
    void demoMaterialMovesButIsNeverSaved() throws IOException {
        Path file = assets.resolve("materials/glow.material.json");
        String before = Files.readString(file);
        MaterialPanel panel = MaterialPanel.open(file, "Built-in demo", assets);
        try {
            panel.record(panel.document().withUniform("u_strength", Uniform.of(2f)), "u_strength");
            assertThatCode(() -> drawFrames(panel, host())).doesNotThrowAnyException();
            assertThat(panel.edited()).isTrue();
            assertThat(panel.dirty()).isFalse();
            panel.requestSave(host());
            assertThat(panel.save(host())).isEqualTo("Built-in demo");
            assertThat(Files.readString(file)).isEqualTo(before);
            assertThat(saved).isEmpty();
        } finally {
            panel.dispose();
        }
    }

    @Test
    void newValuesAndExternalCommand() {
        assertThat(MaterialPanel.newValue("u_tint", "vec4")).isEqualTo(Uniform.of(1, 1, 1, 1));
        assertThat(MaterialPanel.newValue("u_rect", "vec4")).isEqualTo(Uniform.of(0, 0, 0, 0));
        assertThat(MaterialPanel.newValue("u_a", "float")).isEqualTo(Uniform.of(0f));
        Path f = Path.of("glow.frag").toAbsolutePath();
        assertThat(ExternalEditor.command("code -g {file}:{line}", f, 14)).containsExactly("code", "-g", f + ":14");
        assertThat(ExternalEditor.command("notepad", f, 0)).containsExactly("notepad", f.toString());
    }
}
