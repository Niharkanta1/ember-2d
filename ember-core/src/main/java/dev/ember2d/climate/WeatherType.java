package dev.ember2d.climate;

import com.badlogic.gdx.graphics.Color;
import dev.ember2d.core.PublicApi;

/**
 * One kind of weather from {@code weather.json} (F-039), after built-in defaults and {@code inherits} are applied.
 * Read only.
 *
 * <ul>
 *   <li>{@code sky}: multipliers on the sky's ambient intensity, sun or moon intensity, exposure, saturation and
 *       contrast (1 = unchanged).</li>
 *   <li>{@code precipitation}: kind ({@code none}, {@code rain}, {@code snow}, {@code hail}), density 0..1, angle in
 *       degrees from vertical, speed and size (the precipitation layer's units, I-1130).</li>
 *   <li>{@code fog}: colour, density 0..1 and height.</li>
 *   <li>{@code wind}: strength 0..1, gusts 0..1 (how much it varies) and an optional direction in degrees (0 east,
 *       90 north); without one, each forecast slot blows east or west, from the seed.</li>
 *   <li>{@code lightning}: strikes per minute of game time (scaled seconds, not game minutes), flash strength 0..1,
 *       thunder delay {@code [min, max]} seconds and the thunder sound.</li>
 *   <li>{@code clouds}: cloud shadows on the sunlight, 0..1, and their size in world units (I-1130).</li>
 *   <li>{@code wetness}: the wetness the ground tends to, 0..1; {@code sound}: an ambience loop.</li>
 * </ul>
 */
@PublicApi
public final class WeatherType {

    public final String name;

    public final float skyAmbient;
    public final float skySun;
    public final float skyExposure;
    public final float skySaturation;
    public final float skyContrast;

    public final Precipitation precipitation;
    public final float precipitationDensity;
    public final float precipitationAngle;
    public final float precipitationSpeed;
    public final float precipitationSize;

    /** Read only. */
    public final Color fogColor;
    public final float fogDensity;
    public final float fogHeight;

    public final float windStrength;
    public final float windGusts;
    /** Degrees, or NaN for east or west by forecast slot. */
    public final float windDirection;

    public final float lightningPerMinute;
    public final float lightningFlash;
    public final float thunderDelayMin;
    public final float thunderDelayMax;
    /** Sound asset ID, or null. */
    public final String thunderSound;

    /** Cloud shadows on the sunlight, 0..1. */
    public final float cloudShadows;
    /** Size of the cloud patches, world units. */
    public final float cloudScale;

    public final float wetness;
    /** Ambience loop sound asset ID, or null. */
    public final String sound;

    WeatherType(String name, float[] sky, Precipitation precipitation, float[] fall, Color fogColor, float[] fog,
            float[] wind, float[] lightning, String thunderSound, float[] clouds, float wetness, String sound) {
        this.name = name;
        skyAmbient = sky[0];
        skySun = sky[1];
        skyExposure = sky[2];
        skySaturation = sky[3];
        skyContrast = sky[4];
        this.precipitation = precipitation;
        precipitationDensity = fall[0];
        precipitationAngle = fall[1];
        precipitationSpeed = fall[2];
        precipitationSize = fall[3];
        this.fogColor = new Color(fogColor);
        fogDensity = fog[0];
        fogHeight = fog[1];
        windStrength = wind[0];
        windGusts = wind[1];
        windDirection = wind[2];
        lightningPerMinute = lightning[0];
        lightningFlash = lightning[1];
        thunderDelayMin = lightning[2];
        thunderDelayMax = lightning[3];
        this.thunderSound = thunderSound;
        cloudShadows = clouds[0];
        cloudScale = clouds[1];
        this.wetness = wetness;
        this.sound = sound;
    }

    @Override
    public String toString() {
        return "WeatherType[" + name + "]";
    }
}
