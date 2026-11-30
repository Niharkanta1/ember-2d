package dev.ember2d.climate;

import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.render.post.Fog;

/** Drives a {@link Fog} effect from the weather (F-039): {@link Climate#attachFog}. */
final class FogBridge implements ClimateListener, Disposable {

    private final Climate climate;
    private final Fog fog;
    private final float densityBefore;
    private boolean disposed;

    FogBridge(Climate climate, Fog fog) {
        this.climate = climate;
        this.fog = fog;
        densityBefore = fog.density;
        climate.weather();   // fail now on bad data
        climate.addListener(this);
        climateUpdated(climate);
    }

    @Override
    public void climateUpdated(Climate climate) {
        Weather w = climate.weather();
        fog.density = climate.isIndoors() ? 0f : w.fogDensity();
        fog.color.set(w.fogColor());
        fog.height = w.fogHeight();
        fog.angle = w.windAngle();
    }

    @Override
    public void dispose() {
        if (!disposed) {
            disposed = true;
            climate.removeListener(this);
            fog.density = densityBefore;
        }
    }
}
