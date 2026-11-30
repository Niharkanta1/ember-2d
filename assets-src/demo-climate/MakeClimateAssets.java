import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Generates the climate demo's assets (F-039, I-1150). Run from the repository root:
 * {@code java assets-src/demo-climate/MakeClimateAssets.java}
 *
 * <ul>
 *   <li>maps/terrain.png: Pixel Adventure's terrain (CC0), copied from the physics platformer demo; terrain_winter.png
 *       and terrain_autumn.png are palette-shifted from it (greens to snow, greens to autumn orange).</li>
 *   <li>gfx/tree.png, tree_bare.png and palette-autumn.png (the leaves' four greens and their autumn colours): original.</li>
 *   <li>gfx/fx.png and fx.atlas: rain drop, snowflake, hail, splash and a lightning bolt: original.</li>
 *   <li>gfx/lantern.png and grass.png: copied from the physics platformer demo (original art of that demo).</li>
 *   <li>sfx/rain.wav, wind.wav, thunder.wav: original, generated noise.</li>
 * </ul>
 */
public final class MakeClimateAssets {

    static final Path OUT = Path.of("demos/demo-climate/core/assets");
    static final Path PHYSICS = Path.of("demos/demo-physics-platformer/core/assets");

    // the tree's leaves: outline, dark, base, light
    static final int[] LEAVES = {0xff2f5a2a, 0xff3f7a33, 0xff58a040, 0xff8cc85a};
    static final int[] AUTUMN = {0xff6b2e14, 0xffb0501e, 0xffe0822a, 0xfff5bd4a};
    static final int TRUNK = 0xff6b4a2b;
    static final int TRUNK_DARK = 0xff4a3020;

    public static void main(String[] args) throws IOException {
        Files.createDirectories(OUT.resolve("maps"));
        Files.createDirectories(OUT.resolve("gfx"));
        Files.createDirectories(OUT.resolve("sfx"));
        BufferedImage terrain = ImageIO.read(PHYSICS.resolve("maps/terrain.png").toFile());
        ImageIO.write(terrain, "png", OUT.resolve("maps/terrain.png").toFile());
        ImageIO.write(shift(terrain, true), "png", OUT.resolve("maps/terrain_winter.png").toFile());
        ImageIO.write(shift(terrain, false), "png", OUT.resolve("maps/terrain_autumn.png").toFile());
        Files.copy(PHYSICS.resolve("gfx/props/lantern.png"), OUT.resolve("gfx/lantern.png"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.copy(PHYSICS.resolve("gfx/props/grass.png"), OUT.resolve("gfx/grass.png"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        ImageIO.write(tree(true), "png", OUT.resolve("gfx/tree.png").toFile());
        ImageIO.write(tree(false), "png", OUT.resolve("gfx/tree_bare.png").toFile());
        BufferedImage palette = new BufferedImage(LEAVES.length, 2, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < LEAVES.length; i++) {
            palette.setRGB(i, 0, LEAVES[i]);
            palette.setRGB(i, 1, AUTUMN[i]);
        }
        ImageIO.write(palette, "png", OUT.resolve("gfx/palette-autumn.png").toFile());
        fx();
        sounds();
        System.out.println("Wrote the climate demo's assets to " + OUT);
    }

    // ---- palette shift -------------------------------------------------------------------------

    /** Greens become snow (winter) or autumn orange; everything else is cooled a little in winter. */
    static BufferedImage shift(BufferedImage in, boolean winter) {
        BufferedImage out = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_INT_ARGB);
        float[] hsb = new float[3];
        for (int y = 0; y < in.getHeight(); y++) {
            for (int x = 0; x < in.getWidth(); x++) {
                int argb = in.getRGB(x, y);
                int a = argb >>> 24;
                int r = (argb >> 16) & 255;
                int g = (argb >> 8) & 255;
                int b = argb & 255;
                java.awt.Color.RGBtoHSB(r, g, b, hsb);
                float hue = hsb[0] * 360f;
                boolean green = hue >= 65f && hue <= 160f && hsb[1] > 0.3f;
                int rgb;
                if (green && winter) {
                    float v = 0.78f + 0.22f * hsb[2];
                    rgb = rgb(v * 0.93f, v * 0.96f, v);
                } else if (green) {
                    rgb = java.awt.Color.HSBtoRGB((22f + (hue - 65f) * 0.12f) / 360f, Math.min(1f, hsb[1] * 1.1f),
                            hsb[2]) & 0xffffff;
                } else if (winter) {
                    rgb = java.awt.Color.HSBtoRGB(hsb[0], hsb[1] * 0.75f, Math.min(1f, hsb[2] * 0.95f + 0.04f))
                            & 0xffffff;
                    rgb = cool(rgb);
                } else {
                    rgb = argb & 0xffffff;
                }
                out.setRGB(x, y, (a << 24) | rgb);
            }
        }
        return out;
    }

    static int cool(int rgb) {
        int r = (rgb >> 16) & 255;
        int g = (rgb >> 8) & 255;
        int b = rgb & 255;
        return (Math.max(0, r - 8) << 16) | (g << 8) | Math.min(255, b + 10);
    }

    static int rgb(float r, float g, float b) {
        return (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    static int clamp(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255f)));
    }

    // ---- tree ----------------------------------------------------------------------------------

    /** A 32 x 48 tree; with leaves, the canopy uses exactly the four LEAVES colours (for the autumn palette). */
    static BufferedImage tree(boolean leaves) {
        BufferedImage img = new BufferedImage(32, 48, BufferedImage.TYPE_INT_ARGB);
        // trunk (image y grows down; the base is at the bottom)
        for (int y = 26; y < 48; y++) {
            int half = y > 44 ? 3 : 2;
            for (int x = 16 - half; x < 16 + half; x++) {
                img.setRGB(x, y, x == 16 - half ? TRUNK_DARK : TRUNK);
            }
        }
        // branches
        line(img, 16, 30, 7, 14, TRUNK_DARK);
        line(img, 16, 28, 25, 12, TRUNK_DARK);
        line(img, 16, 26, 15, 4, TRUNK_DARK);
        line(img, 11, 22, 6, 20, TRUNK_DARK);
        line(img, 21, 20, 27, 19, TRUNK_DARK);
        if (!leaves) {
            return img;
        }
        Random random = new Random(3);
        int[][] blobs = {{16, 14, 12, 11}, {9, 20, 7, 6}, {23, 19, 7, 6}, {16, 7, 8, 6}};
        boolean[][] inside = new boolean[48][32];
        for (int[] c : blobs) {
            for (int y = 0; y < 48; y++) {
                for (int x = 0; x < 32; x++) {
                    float dx = (x + 0.5f - c[0]) / c[2];
                    float dy = (y + 0.5f - c[1]) / c[3];
                    if (dx * dx + dy * dy <= 1f) {
                        inside[y][x] = true;
                    }
                }
            }
        }
        for (int y = 0; y < 48; y++) {
            for (int x = 0; x < 32; x++) {
                if (!inside[y][x]) {
                    continue;
                }
                boolean edge = y == 0 || x == 0 || x == 31 || !inside[y - 1][x] || !inside[y + 1][x]
                        || !inside[y][x - 1] || !inside[y][x + 1];
                int shade;
                if (edge) {
                    shade = LEAVES[0];
                } else {
                    float light = (16f - x) * 0.04f + (12f - y) * 0.05f + random.nextFloat() * 0.5f;
                    shade = light > 0.75f ? LEAVES[3] : light > 0.05f ? LEAVES[2] : LEAVES[1];
                }
                img.setRGB(x, y, shade);
            }
        }
        return img;
    }

    static void line(BufferedImage img, int x0, int y0, int x1, int y1, int argb) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= steps; i++) {
            int x = x0 + Math.round((x1 - x0) * (float) i / steps);
            int y = y0 + Math.round((y1 - y0) * (float) i / steps);
            img.setRGB(x, y, argb);
        }
    }

    // ---- weather sprites -----------------------------------------------------------------------

    static void fx() throws IOException {
        BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        // drop: 1 x 6 at (0, 0), fading at the top
        for (int y = 0; y < 6; y++) {
            int a = 90 + y * 30;
            img.setRGB(0, y, (a << 24) | 0xc8dcff);
        }
        // flake: 3 x 3 at (2, 0)
        int[][] flake = {{0, 1}, {1, 0}, {1, 1}, {1, 2}, {2, 1}};
        for (int[] p : flake) {
            img.setRGB(2 + p[0], p[1], 0xffffffff);
        }
        // hail: 2 x 2 at (6, 0)
        img.setRGB(6, 0, 0xffe8f0ff);
        img.setRGB(7, 0, 0xffffffff);
        img.setRGB(6, 1, 0xffc0d0e8);
        img.setRGB(7, 1, 0xffe8f0ff);
        // splash: 5 x 2 at (9, 0)
        int[][] splash = {{0, 1}, {1, 0}, {3, 0}, {4, 1}, {2, 1}};
        for (int[] p : splash) {
            img.setRGB(9 + p[0], p[1], 0xb0c8dcff);
        }
        // bolt: 12 x 48 at (0, 8), a jagged line with a glow
        Random random = new Random(5);
        int x = 6;
        for (int y = 8; y < 56; y++) {
            if (random.nextInt(3) == 0) {
                x = Math.max(2, Math.min(9, x + random.nextInt(3) - 1));
            }
            img.setRGB(x, y, 0xffffffff);
            img.setRGB(x - 1, y, 0x90a8c8ff);
            img.setRGB(x + 1, y, 0x90a8c8ff);
        }
        ImageIO.write(img, "png", OUT.resolve("gfx/fx.png").toFile());
        String atlas = """
                fx.png
                size: 64,64
                format: RGBA8888
                filter: Nearest,Nearest
                repeat: none
                drop
                  bounds: 0,0,1,6
                flake
                  bounds: 2,0,3,3
                hail
                  bounds: 6,0,2,2
                splash
                  bounds: 9,0,5,2
                bolt
                  bounds: 0,8,12,48
                """;
        Files.writeString(OUT.resolve("gfx/fx.atlas"), atlas);
    }

    // ---- sounds --------------------------------------------------------------------------------

    static final int RATE = 22050;

    static void sounds() throws IOException {
        Random random = new Random(11);
        // rain: 3 s of soft noise with a little crackle; the ends cross-faded so the loop has no click
        float[] rain = new float[RATE * 3];
        float low = 0f;
        for (int i = 0; i < rain.length; i++) {
            float n = random.nextFloat() * 2f - 1f;
            low += (n - low) * 0.35f;
            float crackle = random.nextFloat() < 0.002f ? (random.nextFloat() - 0.5f) * 0.8f : 0f;
            rain[i] = low * 0.35f + crackle;
        }
        wav("rain.wav", loop(rain));
        // wind: slow swells of low noise
        float[] wind = new float[RATE * 4];
        low = 0f;
        for (int i = 0; i < wind.length; i++) {
            float n = random.nextFloat() * 2f - 1f;
            low += (n - low) * 0.04f;
            float swell = 0.55f + 0.45f * (float) Math.sin(i * 2 * Math.PI / wind.length * 2);
            wind[i] = low * 1.4f * swell;
        }
        wav("wind.wav", loop(wind));
        // thunder: a crack, then a long low rumble
        float[] thunder = new float[(int) (RATE * 2.5f)];
        low = 0f;
        float lower = 0f;
        for (int i = 0; i < thunder.length; i++) {
            float t = i / (float) RATE;
            float n = random.nextFloat() * 2f - 1f;
            low += (n - low) * 0.08f;
            lower += (low - lower) * 0.05f;
            float crack = t < 0.12f ? n * (1f - t / 0.12f) * 0.6f : 0f;
            float rumble = lower * 3.2f * (float) Math.exp(-t * 1.4f) * (0.7f + 0.3f * (float) Math.sin(t * 9f));
            thunder[i] = crack + rumble;
        }
        wav("thunder.wav", thunder);
    }

    /** Cross-fades the last quarter second into the start, so the loop is seamless. */
    static float[] loop(float[] s) {
        int fade = RATE / 4;
        float[] out = new float[s.length - fade];
        System.arraycopy(s, 0, out, 0, out.length);
        for (int i = 0; i < fade; i++) {
            float k = i / (float) fade;
            out[i] = s[i] * k + s[out.length + i] * (1f - k);
        }
        return out;
    }

    static void wav(String name, float[] samples) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        ByteBuffer b = ByteBuffer.allocate(samples.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (float s : samples) {
            b.putShort((short) Math.round(Math.max(-1f, Math.min(1f, s)) * 32000f));
        }
        byte[] pcm = b.array();
        ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        h.put("RIFF".getBytes()).putInt(36 + pcm.length).put("WAVE".getBytes());
        h.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2)
                .putShort((short) 2).putShort((short) 16);
        h.put("data".getBytes()).putInt(pcm.length);
        data.write(h.array());
        data.write(pcm);
        Files.write(OUT.resolve("sfx").resolve(name), data.toByteArray());
    }
}
