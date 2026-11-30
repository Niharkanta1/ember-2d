package dev.ember2d.light;

import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.climate.Climate;

/** Test access to {@link SkyLighting} on a bare environment (no lighting pass), for the climate tests. */
public final class SkyLightingAccess {

    private SkyLightingAccess() {
    }

    public static Disposable create(Climate climate, LightingEnvironment environment) {
        return new SkyLighting(climate, environment);
    }
}
