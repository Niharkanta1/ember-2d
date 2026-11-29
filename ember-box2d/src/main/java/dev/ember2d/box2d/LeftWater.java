package dev.ember2d.box2d;

import dev.ember2d.core.PublicApi;

/** The last fixture of {@code entity}'s body left the {@link Buoyancy} zone {@code water} (F-033). */
@PublicApi
public record LeftWater(int entity, int water) {
}
