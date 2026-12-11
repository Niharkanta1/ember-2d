import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * Writes the default Ember2D icon (used when a game has no core/assets/icon.png) from documents/images/ember.jpg:
 * a square crop around the fox with rounded corners: gradle/ember-icon.png (the root build makes the Android launcher
 * icons and the desktop package icons from it) and ember-desktop's window icons.
 *
 * Run from the repository root: java assets-src/ember-icon/MakeEmberIcon.java
 */
public final class MakeEmberIcon {

    // the crop in ember.jpg (3331 x 2512): a square around the fox
    static final int CX = 1661;
    static final int CY = 1257;
    static final int SIDE = 2120;

    public static void main(String[] args) throws IOException {
        BufferedImage src = ImageIO.read(new File("documents/images/ember.jpg"));
        BufferedImage master = new BufferedImage(1024, 1024, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = master.createGraphics();
        hints(g);
        g.setClip(new RoundRectangle2D.Float(0, 0, 1024, 1024, 360, 360));
        g.drawImage(src, 0, 0, 1024, 1024, CX - SIDE / 2, CY - SIDE / 2, CX + SIDE / 2, CY + SIDE / 2, null);
        g.dispose();
        write(master, 512, "gradle/ember-icon.png");   // build-time default (packaging, Android)
        for (int size : new int[] {16, 32, 48, 128}) {
            write(master, size, "ember-desktop/src/main/resources/dev/ember2d/desktop/ember-icon-" + size + ".png");
        }
    }

    static void write(BufferedImage master, int size, String path) throws IOException {
        BufferedImage out = master;
        int w = master.getWidth();
        while (w / 2 >= size) {   // halve step by step for a smooth result
            w /= 2;
            out = scale(out, w);
        }
        if (w != size) {
            out = scale(out, size);
        }
        File f = new File(path);
        f.getParentFile().mkdirs();
        ImageIO.write(out, "png", f);
        System.out.println(path + " " + size + "x" + size);
    }

    static BufferedImage scale(BufferedImage in, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        hints(g);
        g.setComposite(AlphaComposite.Src);
        g.drawImage(in, 0, 0, size, size, null);
        g.dispose();
        return out;
    }

    static void hints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    }
}
