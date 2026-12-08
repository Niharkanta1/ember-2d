package dev.ember2d.editor.material;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ShaderUniformsTest {

    @Test
    void findsUserUniformsInOrderWithoutEngineOnes() {
        String src = """
                #ifdef GL_ES
                precision mediump float;
                #endif
                uniform sampler2D u_texture;
                uniform float u_time;
                uniform lowp vec4 u_tint;
                uniform float u_a, u_b = 2.0;
                uniform vec2 u_offsets[4];
                // uniform float u_commented;
                /* uniform vec3 u_blocked; */
                uniform sampler2D u_noise;
                void main() {}
                """;
        assertThat(ShaderUniforms.parse(src)).containsExactly(
                java.util.Map.entry("u_tint", "vec4"),
                java.util.Map.entry("u_a", "float"),
                java.util.Map.entry("u_b", "float"),
                java.util.Map.entry("u_offsets", "vec2"),
                java.util.Map.entry("u_noise", "sampler2D"));
    }

    @Test
    void nullSourceHasNone() {
        assertThat(ShaderUniforms.parse(null)).isEmpty();
    }
}
