package dev.ember2d.kit.common.world;

import dev.ember2d.core.PublicApi;
import java.util.Locale;

/** How a {@link RoomRunner} changes rooms (F-079): edge exits scroll, doors fade by default. */
@PublicApi
public enum RoomTransition {
    /** The camera slides from the old room into the new one; game time is paused meanwhile. */
    SCROLL,
    /** A cover fades in, the room changes, the cover fades out ({@link RoomRunner#cover()}). */
    FADE,
    /** The room changes at once. */
    CUT;

    /** The transition named in a door's {@code transition} property, or null for an unknown name. */
    public static RoomTransition parse(String name) {
        if (name == null || name.isBlank()) {
            return FADE;
        }
        return switch (name.trim().toLowerCase(Locale.ROOT)) {
            case "scroll" -> SCROLL;
            case "fade" -> FADE;
            case "cut" -> CUT;
            default -> null;
        };
    }
}
