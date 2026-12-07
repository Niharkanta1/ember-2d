package dev.ember2d.demo.tileshapes;

import dev.ember2d.box2d.Box2dSystem;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.kit.topdown.ai.PathPlanner;
import dev.ember2d.light.OccluderIndex;
import dev.ember2d.light.Occluders;
import dev.ember2d.tilemap.TileMap;

/**
 * The room's use of per-tile shapes (F-067), kept apart from drawing so tests can run it headless: Box2D gets the
 * solid cells plus the collision shapes, lighting gets the solid cells plus the occluder shapes, and the lamp plans
 * its flight on a grid four times finer than the tiles, blocked by nav and collision shapes.
 */
final class Room {

    /** Manifest ID of the room map. */
    static final String MAP = "map.room";
    /** The nav grid is this many times finer than the tiles: 4, so the 6-pixel pillars block a sub-cell. */
    static final int NAV_SUBDIVISIONS = 4;
    /** Where the lamp flies when nobody sends it somewhere: x, y pairs in world units. */
    static final float[] WAYPOINTS = {2.5f, 7.5f, 16.5f, 8.5f, 9.5f, 2.5f, 15.5f, 3.5f, 4.5f, 5.5f};

    final TileMap map;
    final TileGrid nav;
    final PathPlanner planner;

    Room(TileMap map) {
        this.map = map;
        this.nav = map.navGrid(NAV_SUBDIVISIONS, true);
        this.planner = new PathPlanner(nav);
    }

    /** Adds the tiles to Box2D: whole solid cells, then the per-tile shapes. Returns the shape fixture count. */
    int physics(Box2dSystem physics) {
        physics.addTileGrid(map.collision());
        return physics.addTileShapes(map.shapes());
    }

    /** Adds the tiles to the lighting's occluders: solid cells merged, then the occluder shapes. */
    int occluders(OccluderIndex index) {
        return Occluders.fromTileGrid(index, map.collision(), 1) + Occluders.fromTileShapes(index, map.shapes(), 1);
    }

    /** Whether a nav cell is blocked by a shape rather than by a whole solid tile (the overlay shows these). */
    boolean shapeBlocked(int x, int y) {
        return nav.solid(x, y) && !map.collision().solid(x / NAV_SUBDIVISIONS, y / NAV_SUBDIVISIONS);
    }
}
