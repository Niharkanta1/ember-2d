package dev.ember2d.editor.material;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ShaderDiagnosticsTest {

    @Test
    void readsKhronosStyleWithSectionHeader() {
        String log = "Fragment shader:\nERROR: 0:12: 'x' : undeclared identifier\nWARNING: 0:3: unused\n"
                + "ERROR: 1 compilation errors.  No code generated.\n";
        assertThat(ShaderDiagnostics.parse(log, "a.vert", "a.frag")).containsExactly(
                new ShaderError("a.frag", 12, "'x' : undeclared identifier"),
                new ShaderError("a.frag", 3, "warning: unused"));
    }

    @Test
    void readsNvidiaAndVertexSection() {
        String log = "Vertex shader\n0(7) : error C0000: syntax error, unexpected '}'\n";
        assertThat(ShaderDiagnostics.parse(log, "a.vert", "a.frag")).containsExactly(
                new ShaderError("a.vert", 7, "syntax error, unexpected '}'"));
    }

    @Test
    void readsMesa() {
        String log = "0:5(10): error: `foo' undeclared\n";
        assertThat(ShaderDiagnostics.parse(log, "v", "f")).containsExactly(new ShaderError("f", 5, "`foo' undeclared"));
    }

    @Test
    void keepsUnknownLinesAndSkipsNoise() {
        List<ShaderError> errors = ShaderDiagnostics.parse("\nnull\nLink failed: varyings differ\n", "v", "f");
        assertThat(errors).containsExactly(new ShaderError("f", 0, "Link failed: varyings differ"));
        assertThat(ShaderDiagnostics.parse(null, "v", "f")).isEmpty();
        assertThat(new ShaderError("f", 4, "m").toString()).isEqualTo("f:4: m");
    }
}
