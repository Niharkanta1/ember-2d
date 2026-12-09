package dev.ember2d.tilemap;

import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.core.PublicApi;

/**
 * A door object of a room map (F-079): an object with an {@code exit} property naming the target room.
 *
 * @param name the object's name (may be null)
 * @param area the object's rectangle in the room's local world units (a point object gives a one-tile square)
 * @param target the room the door leads to
 * @param arrive the name of the object in the target room where the player arrives, or null (the target's object
 *     named {@code arrive}, else its centre)
 * @param transition {@code fade}, {@code scroll} or {@code cut}
 */
@PublicApi
public record WorldDoor(String name, Rectangle area, String target, String arrive, String transition) {
}
