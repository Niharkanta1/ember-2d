package dev.ember2d.editor.material;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class UniformKindTest {

    @Test
    void sizesMatchKinds() {
        for (int n = 1; n <= 4; n++) {
            assertThat(UniformKind.ofSize(n).size()).isEqualTo(n);
        }
        assertThat(UniformKind.COLOR.size()).isEqualTo(4);
        assertThatThrownBy(() -> UniformKind.ofSize(5)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void colourWidgetForHexValuesAndColourNamedVec4() {
        assertThat(UniformKind.showsAsColor("u_x", Uniform.color(1, 0, 0, 1), "vec4")).isTrue();
        assertThat(UniformKind.showsAsColor("u_tint", Uniform.of(1, 1, 1, 1), "vec4")).isTrue();
        assertThat(UniformKind.showsAsColor("u_edgeColour", Uniform.of(1, 1, 1, 1), null)).isTrue();
        assertThat(UniformKind.showsAsColor("u_rect", Uniform.of(1, 1, 1, 1), "vec4")).isFalse();
        assertThat(UniformKind.showsAsColor("u_color", Uniform.of(1, 1, 1), "vec3")).isFalse();
        assertThat(UniformKind.showsAsColor("u_color", Uniform.of(1, 1, 1, 1), "ivec4")).isFalse();
    }

    @Test
    void glslTypesAMaterialCanSet() {
        assertThat(UniformKind.forGlsl("float")).isEqualTo(UniformKind.FLOAT);
        assertThat(UniformKind.forGlsl("vec4")).isEqualTo(UniformKind.VEC4);
        assertThat(UniformKind.forGlsl("sampler2D")).isNull();
        assertThat(UniformKind.forGlsl("mat4")).isNull();
    }

    @Test
    void uniformValidatesAndCopies() {
        float[] v = {1, 2};
        Uniform u = Uniform.of(v);
        v[0] = 9;
        assertThat(u.values()).containsExactly(1, 2);
        u.values()[0] = 9;
        assertThat(u.values()).containsExactly(1, 2);
        assertThat(u.with(3, 4)).isEqualTo(Uniform.of(3, 4));
        assertThatThrownBy(() -> u.with(1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Uniform(UniformKind.VEC4, new float[4], true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Uniform.color(1, 0, 0, 1)).isNotEqualTo(new Uniform(UniformKind.COLOR, new float[] {1, 0, 0, 1}, false));
    }
}
