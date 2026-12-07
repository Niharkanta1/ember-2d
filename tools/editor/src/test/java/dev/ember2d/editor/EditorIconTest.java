package dev.ember2d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class EditorIconTest {

    @Test
    void everyWindowIconIsASquarePngOnTheClasspath() throws IOException {
        assertThat(EditorMain.ICONS).isNotEmpty();
        for (String path : EditorMain.ICONS) {
            try (InputStream in = EditorMain.class.getClassLoader().getResourceAsStream(path)) {
                assertThat(in).as(path).isNotNull();
                BufferedImage image = ImageIO.read(in);
                assertThat(image).as(path).isNotNull();
                assertThat(image.getWidth()).as(path).isEqualTo(image.getHeight());
                assertThat(path).endsWith("-" + image.getWidth() + ".png");
            }
        }
    }
}
