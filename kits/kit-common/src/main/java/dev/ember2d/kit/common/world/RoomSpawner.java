package dev.ember2d.kit.common.world;

import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;
import dev.ember2d.tilemap.TileMap;

/**
 * Spawns a room's objects (F-079); {@code new MapSpawner(prefabs)::spawn} is the usual one. The entities returned
 * are destroyed when the room is left, except those tagged {@value RoomRunner#PERSISTENT}.
 */
@PublicApi
@FunctionalInterface
public interface RoomSpawner {
    IntArray spawn(World world, TileMap map);
}
