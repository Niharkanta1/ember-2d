package dev.ember2d.kit.common.world;

import dev.ember2d.core.PublicApi;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldRoom;

/**
 * The game's side of a {@link RoomRunner} (F-079): start drawing a room's map when it is entered, stop when it is left.
 * During a scroll both maps are drawn: the old one is left only when the scroll ends (its layers are shifted so it
 * sits beside the new room).
 */
@PublicApi
public interface RoomListener {

    /** The room's map is built, its collision added and its objects spawned; the player is in it. */
    void roomEntered(WorldRoom room, TileMap map);

    /** The room's map is no longer needed (detach its renderer). */
    default void roomLeft(WorldRoom room, TileMap map) {
    }
}
