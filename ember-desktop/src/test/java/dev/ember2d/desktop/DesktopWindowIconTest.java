package dev.ember2d.desktop;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** The Ember2D window icons games get when they have no icon.png ship with ember-desktop. */
class DesktopWindowIconTest {

    @Test
    void theDefaultIconsAreOnTheClasspath() throws IOException {
        int[] sizes = {128, 48, 32, 16};
        for (int i = 0; i < DesktopWindow.EMBER_ICONS.length; i++) {
            try (InputStream in = DesktopWindow.class.getClassLoader().getResourceAsStream(
                    DesktopWindow.EMBER_ICONS[i])) {
                assertThat(in).as(DesktopWindow.EMBER_ICONS[i]).isNotNull();
                BufferedImage img = ImageIO.read(in);
                assertThat(img.getWidth()).isEqualTo(sizes[i]);
                assertThat(img.getHeight()).isEqualTo(sizes[i]);
            }
        }
    }
}
