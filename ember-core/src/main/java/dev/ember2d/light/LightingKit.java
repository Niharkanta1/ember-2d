package dev.ember2d.light;

import dev.ember2d.core.PublicApi;
import dev.ember2d.data.ComponentRegistry;

/** Registers the lighting components (F-031) so prefabs and Tiled objects can carry them. */
@PublicApi
public final class LightingKit {

    private LightingKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(Light.class, Light::new)
                .register(LightOccluder.class, LightOccluder::new);
    }
}
