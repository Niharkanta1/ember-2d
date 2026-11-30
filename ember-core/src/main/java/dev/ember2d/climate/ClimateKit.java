package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;
import dev.ember2d.data.ComponentRegistry;

/**
 * Registers the climate's components (F-039): {@link Seasonal}. The engine does this itself when
 * {@code EngineConfig.climate} is set and the game has not; a game that uses {@code Seasonal} in prefabs registers it
 * in its {@code ComponentSetup} too, so the Android release build's generated keep rules include it.
 */
@PublicApi
public final class ClimateKit {

    private ClimateKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(Seasonal.class, Seasonal::new);
    }
}
