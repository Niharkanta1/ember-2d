package dev.ember2d.box2d;

import dev.ember2d.core.PublicApi;

/**
 * A {@link Breakable} body was hit hard enough and destroyed (F-033), at ({@code x}, {@code y}) moving at
 * ({@code vx}, {@code vy}). The entity no longer exists when this is delivered.
 */
@PublicApi
public record BodyBroken(int entity, float x, float y, float vx, float vy) {
}
