package dev.ember2d.climate;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.render.SpriteRenderSystem;

/** Drives the wind on swaying sprites from the weather (F-039): {@link Climate#attachWind}. */
final class WindBridge implements ClimateListener, Disposable {

    /** Sway at wind strength 1 is this many times the sprite's own. */
    static final float SWAY_PER_STRENGTH = 3f;
    /** Steady lean at wind strength 1, -1..1. */
    static final float LEAN_PER_STRENGTH = 0.6f;

    private final Climate climate;
    private final SpriteRenderSystem sprites;
    private boolean disposed;

    WindBridge(Climate climate, SpriteRenderSystem sprites) {
        this.climate = climate;
        this.sprites = sprites;
        climate.weather();   // fail now on bad data
        climate.addListener(this);
        climateUpdated(climate);
    }

    @Override
    public void climateUpdated(Climate climate) {
        if (climate.isIndoors()) {
            sprites.setWind(1f, 0f);
            return;
        }
        Weather w = climate.weather();
        float strength = w.windStrength();
        sprites.setWind(1f + strength * SWAY_PER_STRENGTH,
                MathUtils.clamp(MathUtils.cosDeg(w.windAngle()) * strength * LEAN_PER_STRENGTH, -1f, 1f));
    }

    @Override
    public void dispose() {
        if (!disposed) {
            disposed = true;
            climate.removeListener(this);
            sprites.setWind(1f, 0f);
        }
    }
}
