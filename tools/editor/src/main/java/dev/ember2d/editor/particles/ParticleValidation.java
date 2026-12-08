package dev.ember2d.editor.particles;

import com.badlogic.gdx.graphics.g2d.ParticleEmitter;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.RangedNumericValue;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.ScaledNumericValue;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Particle tab's checks (F-061), shown in the tab and in Problems:
 * <ol>
 *   <li>an image an emitter names is missing from the {@code .p} file's folder (or the emitter names none);</li>
 *   <li>Transparency is 0 everywhere, so the emitter draws nothing (the F-014 trap with emitters built in code);</li>
 *   <li>an emitter would reach its Count max, so particles are dropped;</li>
 *   <li>the largest particle is over half the game's view height, or under one pixel;</li>
 *   <li>an emitter emits nothing;</li>
 *   <li>the effect has no emitters.</li>
 * </ol>
 */
public final class ParticleValidation {

    /** One finding; {@code emitter} is null for the whole effect. */
    public record Finding(String emitter, String message) {
        public String text(String effect) {
            return "Effect " + effect + (emitter == null ? "" : ", emitter \"" + emitter + "\"") + ": " + message;
        }
    }

    private ParticleValidation() {
    }

    /**
     * @param folder the {@code .p} file's folder, where the runtime loads images, or null to skip image checks
     * @param viewHeightPixels the game's view height in pixels (its virtual height), or 0 to skip the size check
     */
    public static List<Finding> check(ParticleDocument doc, Path folder, float viewHeightPixels) {
        List<Finding> out = new ArrayList<>();
        if (doc.size() == 0) {
            out.add(new Finding(null, "the effect has no emitters; it draws nothing"));
            return out;
        }
        for (ParticleEmitter e : doc.emitters()) {
            String name = e.getName();
            if (folder != null) {
                if (e.getImagePaths().isEmpty()) {
                    out.add(new Finding(name, "no image; the runtime cannot draw the emitter"));
                }
                for (String path : e.getImagePaths()) {
                    String image = ParticleDocument.imageName(path);
                    if (!Files.isRegularFile(folder.resolve(image), LinkOption.NOFOLLOW_LINKS)) {
                        out.add(new Finding(name, "image " + image + " is missing from " + folder.getFileName()
                                + "/ (the runtime loads images next to the .p file)"));
                    }
                }
            }
            if (invisible(e.getTransparency())) {
                out.add(new Finding(name, "transparency is 0 everywhere; the emitter draws nothing"));
            }
            if (emitsNothing(e)) {
                out.add(new Finding(name, "it emits nothing (Count max is 0, or Emission is 0)"));
            } else {
                int estimate = Math.round(estimatedCount(e));
                if (estimate > e.getMaxParticleCount()) {
                    out.add(new Finding(name, "about " + estimate + " particles would be alive but Count max is "
                            + e.getMaxParticleCount() + "; the rest are dropped"));
                }
            }
            if (viewHeightPixels > 0f) {
                float size = peak(e.getXScale());
                if (size > viewHeightPixels / 2f) {
                    out.add(new Finding(name, String.format(Locale.ROOT,
                            "particles up to %.0f px are over half the game's view height (%.0f px)", size,
                            viewHeightPixels)));
                } else if (size > 0f && size < 1f) {
                    out.add(new Finding(name, String.format(Locale.ROOT,
                            "particles of %.2f px are under one pixel", size)));
                }
            }
        }
        return out;
    }

    /** Transparency's value is low + (high - low) × curve; 0 when all of that is 0. */
    static boolean invisible(ScaledNumericValue t) {
        boolean lowZero = t.getLowMin() == 0f && t.getLowMax() == 0f;
        boolean highZero = t.getHighMin() == 0f && t.getHighMax() == 0f;
        return lowZero && (highZero || maxScaling(t) == 0f);
    }

    static boolean emitsNothing(ParticleEmitter e) {
        if (e.getMaxParticleCount() <= 0) {
            return true;
        }
        ScaledNumericValue em = e.getEmission();
        boolean noEmission = em.getLowMin() == 0f && em.getLowMax() == 0f
                && (em.getHighMin() == 0f && em.getHighMax() == 0f || maxScaling(em) == 0f);
        return noEmission && e.getMinParticleCount() == 0;
    }

    /**
     * Particles alive at the busiest moment: the emission rate times how long particles live, or how long the
     * emitter emits when that is shorter (a burst), plus the minimum count.
     */
    static float estimatedCount(ParticleEmitter e) {
        float perSecond = peak(e.getEmission());
        float lifeMs = peak(e.getLife());
        float duration = maxOf(e.getDuration());
        float emitting = e.isContinuous() ? lifeMs : Math.min(lifeMs, duration);
        return e.getMinParticleCount() + perSecond * emitting / 1000f;
    }

    /** The largest value a scaled value takes. */
    static float peak(ScaledNumericValue v) {
        float high = Math.max(Math.abs(v.getHighMin()), Math.abs(v.getHighMax()));
        float low = maxOf(v);
        float scale = maxScaling(v);
        // As the emitter computes it: relative is low + high × curve, otherwise low + (high - low) × curve.
        return v.isRelative() ? low + high * scale : Math.max(low, low + (high - low) * scale);
    }

    static float maxOf(RangedNumericValue v) {
        return Math.max(Math.abs(v.getLowMin()), Math.abs(v.getLowMax()));
    }

    static float maxScaling(ScaledNumericValue v) {
        float max = 0f;
        for (float s : v.getScaling()) {
            max = Math.max(max, s);
        }
        return max;
    }
}
