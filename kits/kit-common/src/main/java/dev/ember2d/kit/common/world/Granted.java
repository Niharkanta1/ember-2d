package dev.ember2d.kit.common.world;

import dev.ember2d.core.PublicApi;

/**
 * The player took a pickup (F-080): its {@code grants} are now held.
 *
 * @param grants the pickup's {@code grants} value
 * @param room the room it was in
 * @param object the pickup object's name, else its position as {@code x,y} in map pixels
 */
@PublicApi
public record Granted(String grants, String room, String object) {
}
