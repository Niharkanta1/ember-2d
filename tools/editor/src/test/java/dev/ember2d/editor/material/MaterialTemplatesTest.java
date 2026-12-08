package dev.ember2d.editor.material;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.internal.MaterialSources;
import dev.ember2d.tools.assets.ManifestTool;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MaterialTemplatesTest {

    @Test
    void builtInCopiesMatchTheRuntimeSources() {
        assertThat(MaterialTemplates.DISSOLVE.source()).isEqualTo(MaterialSources.DISSOLVE);
        assertThat(MaterialTemplates.SCROLL.source()).isEqualTo(MaterialSources.SCROLL);
        assertThat(MaterialTemplates.WATER.source()).isEqualTo(MaterialSources.WATER);
        assertThat(MaterialTemplates.forBuiltIn(MaterialLibrary.WATER)).isSameAs(MaterialTemplates.WATER);
        assertThat(MaterialTemplates.forBuiltIn(MaterialLibrary.WIND)).isNull();
        assertThat(MaterialTemplates.isBuiltIn(MaterialLibrary.WIND)).isTrue();
        assertThat(MaterialTemplates.isBuiltIn("material.glow")).isFalse();
        assertThat(MaterialTemplates.builtInUniforms(MaterialLibrary.WIND)).containsKeys("u_strength", "u_speed");
    }

    @Test
    void everyTemplateDeclaresItsUniformsAndIsGlslEs() {
        for (MaterialTemplates.Template t : MaterialTemplates.all()) {
            String src = t.source();
            assertThat(src).as(t.key()).startsWith("#ifdef GL_ES\nprecision mediump float;\n#endif\n");
            assertThat(ShaderUniforms.parse(src).keySet()).as(t.key()).containsAll(t.uniforms().keySet());
            for (Map.Entry<String, Uniform> e : t.uniforms().entrySet()) {
                assertThat(UniformKind.forGlsl(ShaderUniforms.parse(src).get(e.getKey())).size()).as(e.getKey())
                        .isEqualTo(e.getValue().kind().size());
            }
        }
    }

    @Test
    void createWritesFilesWithTheManifestIds(@TempDir Path assets) throws IOException {
        Files.writeString(assets.resolve("manifest.json"), "{\"version\": 1, \"assets\": []}");
        Map<String, MaterialTemplates.Created> created = new HashMap<>();
        for (MaterialTemplates.Template t : MaterialTemplates.all()) {
            MaterialTemplates.Created c = MaterialTemplates.create(assets, t, "materials", "m_" + t.key());
            created.put(t.key(), c);
            MaterialDocument doc = MaterialDocument.load(c.material());
            assertThat(doc.fragment()).isEqualTo(c.fragmentId());
            assertThat(doc.uniforms()).isEqualTo(t.uniforms());
            assertThat(Files.readString(c.fragment(), StandardCharsets.UTF_8)).isEqualTo(t.source());
        }
        ManifestTool.update(assets, false);
        JsonValue root = new JsonReader().parse(Files.readString(assets.resolve("manifest.json")));
        Map<String, String> byPath = new HashMap<>();
        for (JsonValue e = root.get("assets").child; e != null; e = e.next) {
            byPath.put(e.getString("path"), e.getString("id"));
        }
        for (MaterialTemplates.Created c : created.values()) {
            String rel = rel(assets, c.material());
            assertThat(byPath.get(rel)).isEqualTo(c.materialId());
            assertThat(byPath.get(rel(assets, c.fragment())))
                    .isEqualTo(c.fragmentId());
        }
        assertThat(created.get("outline").materialId()).isEqualTo("material.m_outline");
    }

    @Test
    void createRefusesBadNamesAndExistingFiles(@TempDir Path assets) throws IOException {
        assertThatThrownBy(() -> MaterialTemplates.create(assets, MaterialTemplates.BLANK, "", "a b"))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> MaterialTemplates.create(assets, MaterialTemplates.BLANK, "../x", "a"))
                .isInstanceOf(IOException.class);
        MaterialTemplates.create(assets, MaterialTemplates.BLANK, "", "glow");
        assertThatThrownBy(() -> MaterialTemplates.create(assets, MaterialTemplates.BLANK, "", "glow"))
                .isInstanceOf(FileAlreadyExistsException.class);
    }

    private static String rel(Path dir, Path file) {
        return dir.relativize(file).toString().replace(java.io.File.separatorChar, '/');
    }
}
