package dev.ember2d.light;

import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.climate.Climate;
import dev.ember2d.climate.ClimateListener;
import dev.ember2d.climate.DirectionalLightValues;
import dev.ember2d.climate.Sky;
import dev.ember2d.climate.Weather;
import dev.ember2d.core.PublicApi;
import java.util.Objects;

/**
 * The bridge from the sky to the 2D lighting (F-039, rule 4b): every frame it writes the climate's ambient light and
 * sun or moon into the lighting's {@link LightingEnvironment}, so the lightmap follows day and night and shadows swing
 * with the sun. With weather it also adds the lightning flash to the ambient light and drifts cloud shadows over the
 * sunlight. It overwrites the environment each frame, so do not also fade it with
 * {@link LightingEnvironment#transitionTo}.
 *
 * <p><b>Indoors</b> ({@link Climate#setIndoors}): the environment as it was when this was created is the interior
 * light; the window's share of the sky's ambient is added to it, and the interior's directional light stays.
 *
 * <p>Owned by the scene: dispose it in {@code exit()}; that restores the environment as it was.
 */
@PublicApi
public final class SkyLighting implements ClimateListener, Disposable {

    private final Climate climate;
    private final LightingEnvironment environment;
    private final LightingEnvironment interior = new LightingEnvironment();
    private boolean disposed;
    /** How much a full lightning flash adds to the ambient light. */
    static final float FLASH_AMBIENT = 1.2f;

    /**
     * Set the lighting's environment to the interior light first if the scene can be indoors.
     *
     * @throws dev.ember2d.climate.ClimateDataException if the sky data is missing or invalid
     */
    public SkyLighting(Climate climate, Lighting lighting) {
        this(climate, Objects.requireNonNull(lighting, "lighting").environment());
    }

    SkyLighting(Climate climate, LightingEnvironment environment) {
        this.climate = Objects.requireNonNull(climate, "climate");
        this.environment = Objects.requireNonNull(environment, "environment");
        interior.set(environment);
        climate.sky();   // fail now on bad data, not in the first frame
        climate.addListener(this);
        climateUpdated(climate);
    }

    @Override
    public void climateUpdated(Climate climate) {
        Sky sky = climate.sky();
        Weather weather = climate.hasWeather() ? climate.weather() : null;
        float flash = weather == null ? 0f : weather.lightningFlash() * FLASH_AMBIENT;
        if (sky.indoors()) {
            float w = sky.windowLight() * sky.ambientIntensity();
            float f = flash * sky.windowLight();
            ambient(interior.ambient.r * interior.ambientIntensity + sky.ambient().r * w + f,
                    interior.ambient.g * interior.ambientIntensity + sky.ambient().g * w + f,
                    interior.ambient.b * interior.ambientIntensity + sky.ambient().b * w + f);
            environment.sun.set(interior.sun);
            return;
        }
        if (flash > 0f) {
            float i = sky.ambientIntensity();
            ambient(sky.ambient().r * i + flash, sky.ambient().g * i + flash, sky.ambient().b * i + flash);
        } else {
            environment.ambient.set(sky.ambient());
            environment.ambientIntensity = sky.ambientIntensity();
        }
        DirectionalLightValues s = sky.sun();
        environment.sun.enabled = true;
        environment.sun.color.set(s.color);
        environment.sun.intensity = s.intensity;
        environment.sun.angle = s.angle;
        environment.sun.elevation = s.elevation;
        environment.sun.shadowLength = s.shadowLength;
        if (weather != null) {
            environment.sun.cloudShadows = weather.cloudShadows();
            environment.sun.cloudScale = weather.cloudScale();
            environment.sun.cloudOffsetX = weather.cloudOffsetX();
            environment.sun.cloudOffsetY = weather.cloudOffsetY();
        } else {
            environment.sun.cloudShadows = 0f;
        }
    }

    /** Sets the ambient colour and intensity from premultiplied channels (intensity = the brightest channel). */
    private void ambient(float r, float g, float b) {
        float max = Math.max(1e-6f, Math.max(r, Math.max(g, b)));
        environment.ambient.set(r / max, g / max, b / max, 1f);
        environment.ambientIntensity = max;
    }

    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        climate.removeListener(this);
        environment.set(interior);
    }
}
