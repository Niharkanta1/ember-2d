package dev.ember2d.kit.platformer.box2d;

import dev.ember2d.core.PublicApi;
import dev.ember2d.data.ComponentRegistry;

/**
 * The platformer kit on Box2D (F-032, ADR-024). Registers the components of this module for prefabs and Tiled; the
 * character's components themselves come from {@code PlatformerKit} and {@code Box2dKit}.
 */
@PublicApi
public final class PlatformerBox2dKit {

    private PlatformerBox2dKit() {
    }

    /** {@link RopeGrab}. */
    public static void register(ComponentRegistry registry) {
        registry.register(RopeGrab.class, RopeGrab::new);
    }
}
