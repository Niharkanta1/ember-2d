package dev.ember2d.climate;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.PublicApi;
import dev.ember2d.render.post.ColorGrade;
import java.util.Objects;

/**
 * Applies the sky to a {@link ColorGrade} every frame (F-039): exposure, temperature and saturation from the sky's
 * keyframes, contrast from the weather, and lightning flashes. Without 2D lighting this is what makes nights dark: the exposure is also scaled by the sky's light
 * level (ambient plus sun or moon, at most 1), as much as {@link #darkening} says. A lit game that adds it for the
 * colour alone sets {@link #darkening} to 0.
 *
 * <p>Indoors, the light level is full except for the window's share of the sky. Owned by the scene: dispose it in
 * {@code exit()}; that restores the grade's values from before.
 */
@PublicApi
public final class SkyGrade implements ClimateListener, Disposable {

    /** How much a full lightning flash brightens the exposure. */
    static final float FLASH_EXPOSURE = 0.8f;

    /** How much a lack of light darkens the picture: 0 not at all (lit games), 1 fully (default). */
    public float darkening = 1f;

    private final Climate climate;
    private final ColorGrade grade;
    private final float exposureBefore;
    private final float temperatureBefore;
    private final float saturationBefore;
    private final float contrastBefore;
    private boolean disposed;

    /**
     * @throws ClimateDataException if the sky data is missing or invalid
     */
    public SkyGrade(Climate climate, ColorGrade grade) {
        this.climate = Objects.requireNonNull(climate, "climate");
        this.grade = Objects.requireNonNull(grade, "grade");
        exposureBefore = grade.exposure;
        temperatureBefore = grade.temperature;
        saturationBefore = grade.saturation;
        contrastBefore = grade.contrast;
        climate.sky();   // fail now on bad data, not in the first frame
        climate.addListener(this);
        climateUpdated(climate);
    }

    @Override
    public void climateUpdated(Climate climate) {
        Sky sky = climate.sky();
        float level = lightLevel(sky);
        float flash = climate.hasWeather() ? climate.weather().lightningFlash() * FLASH_EXPOSURE : 0f;
        if (sky.indoors()) {
            flash *= sky.windowLight();
        }
        grade.exposure = sky.exposure() * MathUtils.lerp(1f, level, darkening) * (1f + flash);
        grade.temperature = sky.temperature();
        grade.saturation = sky.saturation();
        grade.contrast = sky.contrast();
    }

    /** Ambient plus the directional light, by luminance, at most 1; indoors 1 except for the window's share. */
    static float lightLevel(Sky sky) {
        float outside = Math.min(1f, sky.ambientIntensity() * luminance(sky.ambient())
                + sky.sun().intensity * luminance(sky.sun().color));
        return sky.indoors() ? MathUtils.lerp(1f, outside, sky.windowLight()) : outside;
    }

    private static float luminance(Color c) {
        return 0.2126f * c.r + 0.7152f * c.g + 0.0722f * c.b;
    }

    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        climate.removeListener(this);
        grade.exposure = exposureBefore;
        grade.temperature = temperatureBefore;
        grade.saturation = saturationBefore;
        grade.contrast = contrastBefore;
    }
}
