package dev.ember2d.light;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import dev.ember2d.core.PublicApi;

/**
 * The light that is everywhere (F-031): the ambient (universal) light and the directional {@link #sun}. Lighting
 * clears the lightmap to ambient x intensity plus the sun, then adds the lights. Change fields directly, or fade to
 * another environment with {@link #transitionTo}; fades run on game time, so they stop while the game is paused.
 */
@PublicApi
public final class LightingEnvironment {

    /** Off: nothing is composited and the lighting pass does no work. */
    public boolean enabled = true;
    /** What places without lights look like. White (with intensity 1) is "no darkening". */
    public final Color ambient = new Color(1f, 1f, 1f, 1f);
    public float ambientIntensity = 1f;
    public final DirectionalLight sun = new DirectionalLight();

    private final LightingEnvironment from;
    private final LightingEnvironment to;
    private float elapsed;
    private float duration;

    public LightingEnvironment() {
        this(true);
    }

    private LightingEnvironment(boolean withTransition) {
        from = withTransition ? new LightingEnvironment(false) : null;
        to = withTransition ? new LightingEnvironment(false) : null;
    }

    /** Copies every value of {@code other} (and stops a fade in progress). */
    public void set(LightingEnvironment other) {
        enabled = other.enabled;
        ambient.set(other.ambient);
        ambientIntensity = other.ambientIntensity;
        sun.set(other.sun);
        duration = 0f;
    }

    /**
     * Fades every value to {@code target}'s over {@code seconds} of game time; 0 switches at once. A fade in progress
     * continues from where it is. {@code enabled} and the sun's on/off switch take the target's value at the end
     * (a sun switched on fades up from intensity 0, one switched off fades down to 0).
     */
    public void transitionTo(LightingEnvironment target, float seconds) {
        if (seconds <= 0f) {
            set(target);
            return;
        }
        copyValues(this, from);
        copyValues(target, to);
        to.enabled = target.enabled;
        to.sun.enabled = target.sun.enabled;
        if (!sun.enabled && target.sun.enabled) {
            from.sun.intensity = 0f;
            from.sun.color.set(target.sun.color);
            from.sun.angle = target.sun.angle;
            sun.enabled = true;
        }
        if (sun.enabled && !target.sun.enabled) {
            to.sun.intensity = 0f;
        }
        enabled = enabled || target.enabled;
        elapsed = 0f;
        duration = seconds;
    }

    public boolean inTransition() {
        return duration > 0f;
    }

    /** Advances a fade; called by {@link Lighting} once per frame with the game's delta. */
    public void update(float delta) {
        if (duration <= 0f) {
            return;
        }
        elapsed += delta;
        float t = Math.min(1f, elapsed / duration);
        ambient.set(from.ambient).lerp(to.ambient, t);
        ambientIntensity = MathUtils.lerp(from.ambientIntensity, to.ambientIntensity, t);
        sun.color.set(from.sun.color).lerp(to.sun.color, t);
        sun.intensity = MathUtils.lerp(from.sun.intensity, to.sun.intensity, t);
        sun.angle = from.sun.angle + angleDelta(from.sun.angle, to.sun.angle) * t;   // the short way round
        sun.shadowLength = MathUtils.lerp(from.sun.shadowLength, to.sun.shadowLength, t);
        sun.sourceSpread = MathUtils.lerp(from.sun.sourceSpread, to.sun.sourceSpread, t);
        sun.elevation = MathUtils.lerp(from.sun.elevation, to.sun.elevation, t);
        sun.cloudShadows = MathUtils.lerp(from.sun.cloudShadows, to.sun.cloudShadows, t);
        if (t >= 1f) {
            duration = 0f;
            enabled = to.enabled;
            sun.enabled = to.sun.enabled;
            sun.intensity = to.sun.intensity;
            sun.castShadows = to.sun.castShadows;
            sun.shadowLayers = to.sun.shadowLayers;
        }
    }

    private static float angleDelta(float a, float b) {
        float d = (b - a) % 360f;
        if (d > 180f) {
            d -= 360f;
        } else if (d < -180f) {
            d += 360f;
        }
        return d;
    }

    private static void copyValues(LightingEnvironment src, LightingEnvironment dst) {
        dst.enabled = src.enabled;
        dst.ambient.set(src.ambient);
        dst.ambientIntensity = src.ambientIntensity;
        dst.sun.set(src.sun);
    }
}
