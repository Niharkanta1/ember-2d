package dev.ember2d.climate;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import dev.ember2d.core.PublicApi;

/**
 * The sky's values for this frame (F-039): ambient light, the directional light (sun by day, moon by night), the
 * colour grade and how much daylight there is. Computed by {@link Climate} each frame from {@code sky.json}'s
 * keyframes and the clock; read only. {@code SkyLighting} applies it to the 2D lighting and {@link SkyGrade} to a
 * colour grade; games read it too (street lamps at dusk).
 *
 * <p><b>Sun:</b> its angle (the direction its light travels) turns from {@code angleAtSunrise} (default 180, light
 * travelling west from the east) to {@code angleAtSunset} (default 360) through the day, straight down (270) at noon
 * by default, so shadows swing. <b>Moon:</b> with a {@code moon} block, the directional light fades out with the sun
 * early in dawn and late in dusk and comes back as the moon, so its angle never jumps while visible.
 */
@PublicApi
public final class Sky {

    /** Daylight below which the moon has fully taken over. */
    static final float MOON_HANDOVER = 0.2f;

    private SkyData data;
    private final Color ambient = new Color();
    private float ambientIntensity;
    private final DirectionalLightValues sun = new DirectionalLightValues();
    private float exposure = 1f;
    private float temperature;
    private float saturation = 1f;
    private float contrast = 1f;
    private float daylight;
    private boolean indoors;
    private float windowLight;

    Sky(SkyData data) {
        this.data = data;
    }

    // ------------------------------------------------------------------------------------------------
    // Values
    // ------------------------------------------------------------------------------------------------

    /** Ambient colour (multiply by {@link #ambientIntensity()}). */
    public Color ambient() {
        return ambient;
    }

    public float ambientIntensity() {
        return ambientIntensity;
    }

    /** The directional light: sun or moon. */
    public DirectionalLightValues sun() {
        return sun;
    }

    public float exposure() {
        return exposure;
    }

    /** -1 cold to 1 warm, as in {@code ColorGrade}. */
    public float temperature() {
        return temperature;
    }

    public float saturation() {
        return saturation;
    }

    /** 1 normally; weather such as fog lowers it. */
    public float contrast() {
        return contrast;
    }

    /** 0 at night, rising through dawn to 1 at noon and falling through dusk; for lamps and AI. */
    public float daylight() {
        return daylight;
    }

    /** True while the scene is indoors ({@link Climate#setIndoors}). */
    public boolean indoors() {
        return indoors;
    }

    /** Share of the sky that comes in through windows while indoors, 0 to 1. */
    public float windowLight() {
        return windowLight;
    }

    // ------------------------------------------------------------------------------------------------
    // Updating (Climate)
    // ------------------------------------------------------------------------------------------------

    void setData(SkyData data) {
        this.data = data;
    }

    void setIndoors(boolean indoors, float windowLight) {
        this.indoors = indoors;
        this.windowLight = windowLight;
    }

    /** Computes this frame's values without weather; allocation-free. */
    void update(GameClock clock) {
        update(clock, null);
    }

    /** Computes this frame's values, with the weather's modifiers when it is not null; allocation-free. */
    void update(GameClock clock, Weather weather) {
        Calendar calendar = clock.calendar();
        int season = clock.seasonIndex();
        float m = clock.minuteOfDay();
        SkyData.Track track = data.tracks[season];
        float[] at = track.minutes;
        int n = at.length;
        SkyData.Keyframe a;
        SkyData.Keyframe b;
        float t;
        if (n == 1) {
            a = track.frames[0];
            b = a;
            t = 0f;
        } else if (m >= at[0] && m < at[n - 1]) {
            int k = 0;
            while (m >= at[k + 1]) {
                k++;
            }
            a = track.frames[k];
            b = track.frames[k + 1];
            t = (m - at[k]) / (at[k + 1] - at[k]);
        } else {   // between the last keyframe and the first, across midnight
            a = track.frames[n - 1];
            b = track.frames[0];
            float span = at[0] + Calendar.MINUTES_PER_DAY - at[n - 1];
            float into = m >= at[n - 1] ? m - at[n - 1] : m + Calendar.MINUTES_PER_DAY - at[n - 1];
            t = into / span;
        }
        ambient.set(a.ambient).lerp(b.ambient, t);
        ambientIntensity = MathUtils.lerp(a.ambientIntensity, b.ambientIntensity, t);
        exposure = MathUtils.lerp(a.exposure, b.exposure, t);
        temperature = MathUtils.lerp(a.temperature, b.temperature, t);
        saturation = MathUtils.lerp(a.saturation, b.saturation, t);

        int rise = calendar.sunrise(season);
        int set = calendar.sunset(season);
        int twilight = calendar.twilightMinutes();
        float lightStart = rise - twilight;
        float lightEnd = set + twilight;
        daylight = m <= lightStart || m >= lightEnd ? 0f
                : MathUtils.sin(MathUtils.PI * (m - lightStart) / (lightEnd - lightStart));

        float sunIntensity = MathUtils.lerp(a.sunIntensity, b.sunIntensity, t);
        float moonWeight = data.moonIntensity > 0f ? MathUtils.clamp(1f - daylight / MOON_HANDOVER, 0f, 1f) : 0f;
        if (moonWeight > 0.5f) {
            sun.moon = true;
            sun.color.set(data.moonColor);
            sun.intensity = data.moonIntensity * (2f * moonWeight - 1f);
            sun.angle = data.moonAngle;
            sun.elevation = data.moonElevation;
            sun.shadowLength = data.moonShadowLength;
        } else {
            sun.moon = false;
            sun.color.set(a.sunColor).lerp(b.sunColor, t);
            sun.intensity = sunIntensity * (1f - 2f * moonWeight);
            float progress = MathUtils.clamp((m - rise) / (float) (set - rise), 0f, 1f);
            sun.angle = MathUtils.lerp(data.angleAtSunrise, data.angleAtSunset, progress);
            sun.elevation = MathUtils.lerp(a.elevation, b.elevation, t);
            sun.shadowLength = MathUtils.lerp(a.shadowLength, b.shadowLength, t);
        }
        contrast = 1f;
        if (weather != null) {
            ambientIntensity *= weather.skyAmbient();
            sun.intensity *= weather.skySun();
            exposure *= weather.skyExposure();
            saturation *= weather.skySaturation();
            contrast = weather.skyContrast();
        }
    }
}
