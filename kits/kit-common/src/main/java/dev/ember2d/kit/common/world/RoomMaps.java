package dev.ember2d.kit.common.world;

import dev.ember2d.core.PublicApi;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldRoom;

/**
 * Where a {@link RoomRunner} gets a room's map (F-079). The default loads the room's map asset; generated worlds
 * (F-080) return maps built in code.
 */
@PublicApi
@FunctionalInterface
public interface RoomMaps {
    TileMap map(WorldRoom room);
}
