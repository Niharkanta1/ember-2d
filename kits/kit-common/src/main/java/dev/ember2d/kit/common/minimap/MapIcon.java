package dev.ember2d.kit.common.minimap;

import dev.ember2d.core.PublicApi;

/**
 * An icon on the map (F-081): from a room map's {@code mapIcon} property, an object's {@code mapIcon} property, or a
 * door ({@code "door"}). {@code x}, {@code y} are world units; {@code cell} is the map cell that holds it.
 */
@PublicApi
public record MapIcon(String icon, int cell, float x, float y, String label) {
}
