package dev.ember2d.editor.material;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.render.MaterialParams;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MaterialDocumentTest {

    private static final String GLOW = """
            {"fragment": "shader.glow", "uniforms": {"u_strength": 1.5, "u_dir": [1, 0],
             "u_color": "#ff8000ff"}, "textures": {"u_noise": "texture.noise"}, "note": {"a": [1, 2]}}
            """;

    @Test
    void readsAllKeysInFileOrder() throws IOException {
        MaterialDocument doc = MaterialDocument.parse(GLOW, "glow.material.json");
        assertThat(doc.fragment()).isEqualTo("shader.glow");
        assertThat(doc.vertex()).isNull();
        assertThat(doc.uniforms()).containsOnlyKeys("u_strength", "u_dir", "u_color");
        assertThat(doc.uniforms().keySet()).containsExactly("u_strength", "u_dir", "u_color");
        assertThat(doc.uniforms().get("u_strength")).isEqualTo(Uniform.of(1.5f));
        assertThat(doc.uniforms().get("u_dir").kind()).isEqualTo(UniformKind.VEC2);
        Uniform color = doc.uniforms().get("u_color");
        assertThat(color.kind()).isEqualTo(UniformKind.COLOR);
        assertThat(color.hexColor()).isTrue();
        assertThat(color.values()[0]).isEqualTo(1f);
        assertThat(color.values()[1]).isEqualTo(128f / 255f, org.assertj.core.data.Offset.offset(1e-6f));
        assertThat(doc.textures()).containsEntry("u_noise", "texture.noise");
    }

    @Test
    void unchangedDocumentWritesTheOriginalTextBack() throws IOException {
        MaterialDocument doc = MaterialDocument.parse(GLOW, "glow");
        assertThat(doc.toJson()).isEqualTo(GLOW);
        MaterialDocument roundTrip = doc.withUniform("u_strength", Uniform.of(3f))
                .withUniform("u_strength", Uniform.of(1.5f));
        assertThat(roundTrip.toJson()).isEqualTo(GLOW);
    }

    @Test
    void changedDocumentWritesOrderedJsonAndKeepsUnknownKeys() throws IOException {
        MaterialDocument doc = MaterialDocument.parse(GLOW, "glow").withUniform("u_strength", Uniform.of(2f))
                .withVertex("shader.wave");
        String json = doc.toJson();
        assertThat(json).isEqualTo("""
                {
                  "fragment": "shader.glow",
                  "vertex": "shader.wave",
                  "uniforms": {
                    "u_strength": 2,
                    "u_dir": [1, 0],
                    "u_color": "#ff8000ff"
                  },
                  "textures": {
                    "u_noise": "texture.noise"
                  },
                  "note": {"a":[1,2]}
                }
                """);
        MaterialDocument again = MaterialDocument.parse(json, "again");
        assertThat(again.sameContent(doc)).isTrue();
    }

    @Test
    void editsRemoveUniformsAndTextures() throws IOException {
        MaterialDocument doc = MaterialDocument.parse(GLOW, "glow").withoutUniform("u_dir").withTexture("u_noise", null)
                .withVertex("");
        assertThat(doc.uniforms()).containsOnlyKeys("u_strength", "u_color");
        assertThat(doc.textures()).isEmpty();
        assertThat(doc.vertex()).isNull();
        assertThat(doc.toJson()).contains("\"textures\": {}");
    }

    @Test
    void newDocumentHasOnlyTheFragment() {
        MaterialDocument doc = MaterialDocument.create("shader.x");
        assertThat(doc.toJson()).isEqualTo("{\n  \"fragment\": \"shader.x\",\n  \"uniforms\": {},\n  \"textures\": {}\n}\n");
    }

    @Test
    void toParamsGivesTheRuntimeValues() throws IOException {
        MaterialParams p = MaterialDocument.parse(GLOW, "glow").toParams();
        assertThat(p.size()).isEqualTo(3);
        assertThat(p.get("u_strength", 0f)).isEqualTo(1.5f);
        assertThat(p.has("u_color")).isTrue();
    }

    @Test
    void badFilesSayWhatIsWrong() {
        assertThatThrownBy(() -> MaterialDocument.parse("[1]", "a")).isInstanceOf(IOException.class)
                .hasMessageContaining("JSON object");
        assertThatThrownBy(() -> MaterialDocument.parse("{\"uniforms\": {\"u\": [1,2,3,4,5]}}", "b"))
                .hasMessageContaining("uniform \"u\"");
        assertThatThrownBy(() -> MaterialDocument.parse("{\"uniforms\": {\"u\": [1, \"x\"]}}", "c"))
                .hasMessageContaining("not a number");
        assertThatThrownBy(() -> MaterialDocument.parse("{\"fragment\": 3}", "d"))
                .hasMessageContaining("\"fragment\" is a string");
        assertThatThrownBy(() -> MaterialDocument.parse("{\"uniforms\": {\"u\": \"#zz\"}}", "e"))
                .hasMessageContaining("not a colour");
    }

    @Test
    void numbersAreWrittenShort() {
        assertThat(MaterialDocument.number(2f)).isEqualTo("2");
        assertThat(MaterialDocument.number(-0.25f)).isEqualTo("-0.25");
        assertThat(MaterialDocument.number(0.1f)).isEqualTo("0.1");
    }

    @Test
    void saveWritesAtomicallyAndLoadsBack(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("sub/glow.material.json");
        MaterialDocument doc = MaterialDocument.parse(GLOW, "glow").withUniform("u_strength", Uniform.of(4f));
        doc.save(file);
        assertThat(MaterialDocument.load(file).sameContent(doc)).isTrue();
        try (var files = Files.list(file.getParent())) {
            assertThat(files).hasSize(1);
        }
    }
}
