package dev.ember2d.box2d;

import dev.ember2d.core.PublicApi;

/** The first fixture of {@code entity}'s body entered the {@link Buoyancy} zone {@code water} (F-033). */
@PublicApi
public record EnteredWater(int entity, int water) {
}
