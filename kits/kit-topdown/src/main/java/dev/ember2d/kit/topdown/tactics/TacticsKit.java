package dev.ember2d.kit.topdown.tactics;

import dev.ember2d.core.PublicApi;
import dev.ember2d.data.ComponentRegistry;

/** Registers the tactics components (F-038) so prefabs and Tiled objects can use them. */
@PublicApi
public final class TacticsKit {

    private TacticsKit() {
    }

    /** Patrol. */
    public static void register(ComponentRegistry registry) {
        registry.register(Patrol.class, Patrol::new);
    }
}
