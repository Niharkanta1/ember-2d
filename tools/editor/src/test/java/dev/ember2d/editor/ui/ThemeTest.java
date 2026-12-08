package dev.ember2d.editor.ui;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ThemeTest {

    @Test
    void textAndStatusColoursMeetContrastOnEverySurface() {
        for (Theme.Kind kind : Theme.Kind.values()) {
            Theme.Palette p = Theme.palette(kind);
            for (int surface : new int[] {p.bg0(), p.bg1(), p.bg2()}) {
                for (int text : new int[] {p.text(), p.textDim(), p.warning(), p.error(), p.success()}) {
                    assertThat(Theme.contrast(text, surface))
                            .as("%s text %06X on %06X", kind, text, surface).isGreaterThanOrEqualTo(4.5);
                }
                assertThat(Theme.contrast(p.accent(), surface)).as("%s accent on %06X", kind, surface)
                        .isGreaterThanOrEqualTo(3.0);
            }
        }
    }

    @Test
    void kindsParseFromSettings() {
        assertThat(Theme.Kind.of("light")).isEqualTo(Theme.Kind.LIGHT);
        assertThat(Theme.Kind.of("LIGHT")).isEqualTo(Theme.Kind.LIGHT);
        assertThat(Theme.Kind.of("purple")).isEqualTo(Theme.Kind.DARK);
        assertThat(Theme.Kind.of(null)).isEqualTo(Theme.Kind.DARK);
        assertThat(Theme.Kind.LIGHT.id()).isEqualTo("light");
    }

    @Test
    void contrastMatchesTheWcagExamples() {
        assertThat(Theme.contrast(0x000000, 0xFFFFFF)).isCloseTo(21.0, org.assertj.core.data.Offset.offset(0.01));
        assertThat(Theme.contrast(0x777777, 0xFFFFFF)).isCloseTo(4.48, org.assertj.core.data.Offset.offset(0.01));
        assertThat(Theme.mix(0x000000, 0xFFFFFF, 0.5f)).isEqualTo(0x808080);
    }
}
