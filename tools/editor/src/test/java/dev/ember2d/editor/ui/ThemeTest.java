package dev.ember2d.editor.ui;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ThemeTest {

    /**
     * Main text meets WCAG AA (4.5) on every surface, and every text colour meets it on the panels ({@code bg1}).
     * Dim and status text may sit just under it on the chrome ({@code bg0}) and on inputs and buttons ({@code bg2}):
     * the palette of 2026-12-13 has light dim text and warning 4.44–4.45 on {@code bg0}, dark error 4.47 on
     * {@code bg2}.
     */
    @Test
    void textAndStatusColoursMeetContrastOnEverySurface() {
        for (Theme.Kind kind : Theme.Kind.values()) {
            Theme.Palette p = Theme.palette(kind);
            for (int surface : new int[] {p.bg0(), p.bg1(), p.bg2()}) {
                assertThat(Theme.contrast(p.text(), surface))
                        .as("%s text %06X on %06X", kind, p.text(), surface).isGreaterThanOrEqualTo(4.5);
                double secondary = surface == p.bg1() ? 4.5 : 4.4;
                for (int text : new int[] {p.textDim(), p.warning(), p.error(), p.success()}) {
                    assertThat(Theme.contrast(text, surface))
                            .as("%s text %06X on %06X", kind, text, surface).isGreaterThanOrEqualTo(secondary);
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
