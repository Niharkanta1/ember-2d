import com.badlogic.gdx.graphics.g2d.ParticleEffect;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter;
import com.badlogic.gdx.utils.Array;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Writer;
import javax.imageio.ImageIO;

/**
 * Writes the editor's particle presets (F-061, I-1364) into
 * tools/editor/src/main/resources/dev/ember2d/editor/particles/presets: Sparks, Smoke, Dust and Rain, and the
 * tiny images they use (spark, puff, speck, streak). The images are drawn here, so they are CC0. The effects are
 * built with libGDX's emitter API and saved with libGDX's own {@code save}, so the runtime and the libGDX particle
 * editor read them. Run from the repository root:
 *
 *     java -cp path/to/gdx-1.14.2.jar assets-src/editor-particles/MakePresets.java
 */
public final class MakePresets {

    public static void main(String[] args) throws IOException {
        File out = new File("tools/editor/src/main/resources/dev/ember2d/editor/particles/presets");
        out.mkdirs();
        image(new File(out, "spark.png"), 8, 8, 1.6, 0.0);
        image(new File(out, "puff.png"), 16, 16, 1.0, 0.0);
        image(new File(out, "speck.png"), 4, 4, 1.4, 0.0);
        image(new File(out, "streak.png"), 8, 2, 1.2, 0.6);
        save(sparks(), new File(out, "sparks.p"));
        save(smoke(), new File(out, "smoke.p"));
        save(dust(), new File(out, "dust.p"));
        save(rain(), new File(out, "rain.p"));
    }

    /**
     * A white image with a soft round edge. {@code hardness} above 1 keeps more of the middle opaque; {@code stretch}
     * makes the falloff along the longer side weaker (a streak).
     */
    static void image(File file, int w, int h, double hardness, double stretch) throws IOException {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        double cx = (w - 1) / 2.0;
        double cy = (h - 1) / 2.0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double dx = (x - cx) / (w / 2.0) * (w > h ? 1.0 - stretch : 1.0);
                double dy = (y - cy) / (h / 2.0) * (h > w ? 1.0 - stretch : 1.0);
                double d = Math.hypot(dx, dy);
                int alpha = (int) Math.round(255 * Math.max(0, Math.min(1, hardness * (1.0 - d))));
                image.setRGB(x, y, (alpha << 24) | 0xFFFFFF);
            }
        }
        ImageIO.write(image, "png", file);
        System.out.println("wrote " + file);
    }

    static ParticleEmitter base(String name, String image) {
        ParticleEmitter e = new ParticleEmitter();
        e.setName(name);
        e.setImagePaths(Array.with(image));
        e.getAngle().setActive(true);
        e.getVelocity().setActive(true);
        e.getTransparency().setHigh(1f);   // a bare emitter starts at 0, which draws nothing (F-014)
        e.getTransparency().setScaling(new float[] {1f, 0f});
        e.getTransparency().setTimeline(new float[] {0f, 1f});
        return e;
    }

    /** A burst of hot sparks flying out, fading from yellow to red. */
    static ParticleEffect sparks() {
        ParticleEmitter e = base("sparks", "spark.png");
        e.setContinuous(false);
        e.setMinParticleCount(0);
        e.setMaxParticleCount(40);
        e.getDuration().setLow(100f);
        e.getEmission().setHigh(300f);
        e.getLife().setHigh(250f, 400f);
        e.getXScale().setHigh(4f, 7f);
        e.getXScale().setScaling(new float[] {1f, 0.3f});
        e.getXScale().setTimeline(new float[] {0f, 1f});
        e.getVelocity().setHigh(60f, 140f);
        e.getVelocity().setScaling(new float[] {1f, 0.2f});
        e.getVelocity().setTimeline(new float[] {0f, 1f});
        e.getAngle().setHigh(0f, 360f);
        e.getGravity().setActive(true);
        e.getGravity().setHigh(-60f);
        e.getTint().setColors(new float[] {1f, 0.9f, 0.4f, 1f, 0.25f, 0.1f});
        e.getTint().setTimeline(new float[] {0f, 1f});
        e.setAdditive(true);
        return effect(e);
    }

    /** Slow grey smoke rising, growing and fading. */
    static ParticleEffect smoke() {
        ParticleEmitter e = base("smoke", "puff.png");
        e.setContinuous(true);
        e.setMinParticleCount(0);
        e.setMaxParticleCount(50);
        e.getDuration().setLow(1000f);
        e.getEmission().setHigh(12f);
        e.getLife().setHigh(2000f, 3000f);
        e.getXScale().setHigh(10f, 14f);
        e.getXScale().setScaling(new float[] {0.5f, 1f});
        e.getXScale().setTimeline(new float[] {0f, 1f});
        e.getVelocity().setHigh(12f, 24f);
        e.getAngle().setHigh(80f, 100f);
        e.getRotation().setActive(true);
        e.getRotation().setHigh(-40f, 40f);
        e.getWind().setActive(true);
        e.getWind().setHigh(4f);
        e.getSpawnWidth().setHigh(6f);
        e.getSpawnShape().setShape(ParticleEmitter.SpawnShape.line);
        e.getTint().setColors(new float[] {0.55f, 0.55f, 0.58f});
        e.getTint().setTimeline(new float[] {0f});
        e.getTransparency().setHigh(0.6f);
        e.getTransparency().setScaling(new float[] {0f, 1f, 0f});
        e.getTransparency().setTimeline(new float[] {0f, 0.2f, 1f});
        e.setAdditive(false);
        return effect(e);
    }

    /** A small puff of dust kicked up from the ground. */
    static ParticleEffect dust() {
        ParticleEmitter e = base("puff", "speck.png");
        e.setContinuous(false);
        e.setMinParticleCount(0);
        e.setMaxParticleCount(12);
        e.getDuration().setLow(80f);
        e.getEmission().setHigh(100f);
        e.getLife().setHigh(350f, 550f);
        e.getXScale().setHigh(3f, 5f);
        e.getXScale().setScaling(new float[] {0.6f, 1f});
        e.getXScale().setTimeline(new float[] {0f, 1f});
        e.getVelocity().setHigh(8f, 20f);
        e.getAngle().setHigh(30f, 150f);
        e.getGravity().setActive(true);
        e.getGravity().setHigh(-10f);
        e.getTint().setColors(new float[] {0.78f, 0.72f, 0.62f});
        e.getTint().setTimeline(new float[] {0f});
        e.setAdditive(false);
        return effect(e);
    }

    /**
     * Rain streaks falling from a wide line, aligned with their motion: an aligned particle turns its image by the
     * emission angle, so the streak image lies along x and X Scale is its length.
     */
    static ParticleEffect rain() {
        ParticleEmitter e = base("rain", "streak.png");
        e.setContinuous(true);
        e.setMinParticleCount(0);
        e.setMaxParticleCount(150);
        e.getDuration().setLow(1000f);
        e.getEmission().setHigh(120f);
        e.getLife().setHigh(700f, 800f);
        e.getXScale().setHigh(8f, 10f);
        e.getYScale().setActive(true);
        e.getYScale().setHigh(2f);
        e.getVelocity().setHigh(260f, 300f);
        e.getAngle().setHigh(255f, 265f);
        e.getSpawnShape().setShape(ParticleEmitter.SpawnShape.line);
        e.getSpawnWidth().setHigh(320f);
        e.getTint().setColors(new float[] {0.65f, 0.75f, 0.95f});
        e.getTint().setTimeline(new float[] {0f});
        e.getTransparency().setHigh(0.7f);
        e.getTransparency().setScaling(new float[] {1f});
        e.getTransparency().setTimeline(new float[] {0f});
        e.setAligned(true);
        e.setAdditive(false);
        return effect(e);
    }

    static ParticleEffect effect(ParticleEmitter emitter) {
        ParticleEffect effect = new ParticleEffect();
        effect.getEmitters().add(emitter);
        return effect;
    }

    static void save(ParticleEffect effect, File file) throws IOException {
        try (Writer w = new FileWriter(file)) {
            effect.save(w);
        }
        System.out.println("wrote " + file);
    }
}
