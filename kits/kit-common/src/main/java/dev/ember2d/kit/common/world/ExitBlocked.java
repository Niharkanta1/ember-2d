package dev.ember2d.kit.common.world;

import dev.ember2d.core.PublicApi;
import java.util.List;

/**
 * A gated exit refused the player (F-080): show it ("Locked: red key").
 *
 * @param requires the exit's {@code requires} value
 * @param missing the names the player lacks
 * @param room the room the exit leads to
 */
@PublicApi
public record ExitBlocked(String requires, List<String> missing, String room) {
}
