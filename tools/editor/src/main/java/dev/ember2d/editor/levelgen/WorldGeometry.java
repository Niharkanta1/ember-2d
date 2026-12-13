package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.kit.procgen.world.Requirements;
import dev.ember2d.kit.procgen.world.RoomGrids;
import dev.ember2d.kit.procgen.world.RoomObject;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldDoor;
import dev.ember2d.tilemap.WorldExit;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * What the World tab draws over the rooms (F-082), in world-file pixels (y down, as the {@code .world} file and the
 * canvas have them): the edge exits of {@link MapWorld#exits} as stretches, the openings in them (cells where neither
 * room has a solid tile on the edge), doors ({@link MapWorld#doors}) with an arrow to where they arrive, edge gates
 * (objects with {@code requires} on an edge) and pickups ({@code grants}), as the progression check reads them.
 */
final class WorldGeometry {

    /** A stretch of room edge between two rooms (each pair once, {@code from} the earlier room in the world). */
    record Segment(String from, String to, WorldExit.Side side, float x0, float y0, float x1, float y1) {
    }

    /** A door: its area, the room it leads to and the point it arrives at (null when the target is unknown). */
    record Door(String room, String label, Rectangle area, String target, float[] arrival, List<String> requires) {
    }

    /** An object that gates (requires) or gives (grants) names. */
    record Marker(String room, String label, Rectangle area, List<String> names) {
    }

    final List<Segment> exits = new ArrayList<>();
    final List<Segment> openings = new ArrayList<>();
    final List<Door> doors = new ArrayList<>();
    final List<Marker> gates = new ArrayList<>();
    final List<Marker> pickups = new ArrayList<>();

    private WorldGeometry() {
    }

    /**
     * Computes the geometry.
     *
     * @param maps a room's loaded map, or null when it could not be loaded (its exits stay fully open)
     */
    static WorldGeometry of(MapWorld world, Function<WorldRoom, TileMap> maps) {
        WorldGeometry g = new WorldGeometry();
        List<WorldRoom> rooms = world.rooms();
        for (int i = 0; i < rooms.size(); i++) {
            WorldRoom a = rooms.get(i);
            for (WorldExit e : world.exits(a)) {
                if (rooms.indexOf(e.to()) < i) {
                    continue;
                }
                Segment s = segment(world, e);
                g.exits.add(s);
                g.openings.addAll(openings(world, e, s, maps.apply(a), maps.apply(e.to())));
            }
        }
        for (WorldRoom r : rooms) {
            TileMap map = maps.apply(r);
            if (map == null) {
                continue;
            }
            g.objects(world, r, map, maps);
        }
        return g;
    }

    /** An exit as a segment in world-file pixels. */
    static Segment segment(MapWorld world, WorldExit e) {
        float ppu = world.pixelsPerUnit();
        WorldRoom r = e.from();
        int left = r.pixelX();
        int top = r.pixelY();
        int right = left + r.pixelWidth();
        int bottom = top + r.pixelHeight();
        return switch (e.side()) {
            case LEFT -> new Segment(r.name(), e.to().name(), e.side(), left, bottom - e.end() * ppu, left,
                    bottom - e.start() * ppu);
            case RIGHT -> new Segment(r.name(), e.to().name(), e.side(), right, bottom - e.end() * ppu, right,
                    bottom - e.start() * ppu);
            case UP -> new Segment(r.name(), e.to().name(), e.side(), left + e.start() * ppu, top,
                    left + e.end() * ppu, top);
            case DOWN -> new Segment(r.name(), e.to().name(), e.side(), left + e.start() * ppu, bottom,
                    left + e.end() * ppu, bottom);
        };
    }

    /** The open runs of an exit: tiles along it where neither room has a solid cell on its side of the edge. */
    private static List<Segment> openings(MapWorld world, WorldExit e, Segment s, TileMap a, TileMap b) {
        boolean vertical = e.side() == WorldExit.Side.LEFT || e.side() == WorldExit.Side.RIGHT;
        float length = vertical ? s.y1() - s.y0() : s.x1() - s.x0();
        float step = tilePixels(a, vertical);
        List<Segment> out = new ArrayList<>();
        float runStart = Float.NaN;
        int steps = Math.max(1, Math.round(length / step));
        float size = length / steps;
        for (int i = 0; i <= steps; i++) {
            boolean open = false;
            if (i < steps) {
                float mid = (vertical ? s.y0() : s.x0()) + (i + 0.5f) * size;
                float px = vertical ? s.x0() : mid;
                float py = vertical ? mid : s.y0();
                // a point just inside each room
                float ax = px + (e.side() == WorldExit.Side.LEFT ? 0.5f : e.side() == WorldExit.Side.RIGHT ? -0.5f
                        : 0f);
                float ay = py + (e.side() == WorldExit.Side.UP ? 0.5f : e.side() == WorldExit.Side.DOWN ? -0.5f : 0f);
                float bx = px - (ax - px);
                float by = py - (ay - py);
                open = !solidAt(e.from(), a, ax, ay) && !solidAt(e.to(), b, bx, by);
            }
            float at = (vertical ? s.y0() : s.x0()) + i * size;
            if (open && Float.isNaN(runStart)) {
                runStart = at;
            } else if (!open && !Float.isNaN(runStart)) {
                out.add(vertical ? new Segment(s.from(), s.to(), s.side(), s.x0(), runStart, s.x1(), at)
                        : new Segment(s.from(), s.to(), s.side(), runStart, s.y0(), at, s.y1()));
                runStart = Float.NaN;
            }
        }
        return out;
    }

    /** Pixels per tile of a map along an edge (16 without a map). */
    private static float tilePixels(TileMap map, boolean vertical) {
        if (map == null) {
            return 16f;
        }
        Integer px = map.tiled().getProperties().get(vertical ? "tileheight" : "tilewidth", Integer.class);
        return px == null || px <= 0 ? 16f : px;
    }

    /** Whether a world-file pixel inside a room is on a solid tile of its map (false without a map). */
    static boolean solidAt(WorldRoom room, TileMap map, float px, float py) {
        if (map == null) {
            return false;
        }
        TileGrid c = map.collision();
        float tw = room.pixelWidth() / (float) c.width();
        float th = room.pixelHeight() / (float) c.height();
        int cx = (int) Math.floor((px - room.pixelX()) / tw);
        int down = (int) Math.floor((py - room.pixelY()) / th);
        int cy = c.height() - 1 - down;
        return cx >= 0 && cy >= 0 && cx < c.width() && cy < c.height() && c.solid(cx, cy);
    }

    /** Doors, gates and pickups, classified as the progression check does. */
    private void objects(MapWorld world, WorldRoom r, TileMap map, Function<WorldRoom, TileMap> maps) {
        TileGrid c = map.collision();
        float tw = r.pixelWidth() / (float) c.width();
        float th = r.pixelHeight() / (float) c.height();
        List<WorldDoor> worldDoors = MapWorld.doors(r, map);
        int doorIndex = 0;
        for (RoomObject o : RoomGrids.objectsOf(map)) {
            String exit = o.property(MapWorld.EXIT);
            List<String> requires = names(o.property(Requirements.REQUIRES));
            List<String> grants = names(o.property(Requirements.GRANTS));
            if (exit != null && !exit.isBlank()) {
                WorldDoor wd = doorIndex < worldDoors.size() ? worldDoors.get(doorIndex++) : null;
                Rectangle area = wd != null ? localToPixels(world, r, wd.area()) : cells(r, o, tw, th);
                WorldRoom target = world.room(exit);
                float[] arrival = target == null ? null : arrival(target, target == r ? map : maps.apply(target),
                        o.property(MapWorld.TO));
                doors.add(new Door(r.name(), o.label(), area, exit, arrival, requires));
            } else if (!grants.isEmpty()) {
                pickups.add(new Marker(r.name(), o.label(), cells(r, o, tw, th), grants));
            } else if (!requires.isEmpty()) {
                gates.add(new Marker(r.name(), o.label(), cells(r, o, tw, th), requires));
            }
        }
    }

    /**
     * Where a door arrives (world-file pixels): the named object (else {@code arrive}) in the target room, else the
     * room's centre.
     */
    static float[] arrival(WorldRoom target, TileMap map, String name) {
        float cx = target.pixelX() + target.pixelWidth() / 2f;
        float cy = target.pixelY() + target.pixelHeight() / 2f;
        if (map == null) {
            return new float[] {cx, cy};
        }
        String want = name == null || name.isBlank() ? MapWorld.ARRIVE : name;
        TileGrid c = map.collision();
        float tw = target.pixelWidth() / (float) c.width();
        float th = target.pixelHeight() / (float) c.height();
        for (RoomObject o : RoomGrids.objectsOf(map)) {
            if (want.equals(o.name())) {
                Rectangle a = cells(target, o, tw, th);
                return new float[] {a.x + a.width / 2f, a.y + a.height / 2f};
            }
        }
        return new float[] {cx, cy};
    }

    /** An object (cells, y up) as world-file pixels; point objects get one tile around the point. */
    static Rectangle cells(WorldRoom r, RoomObject o, float tw, float th) {
        float w = o.width() > 0f ? o.width() : 1f;
        float h = o.height() > 0f ? o.height() : 1f;
        float x = o.width() > 0f ? o.x() : o.x() - 0.5f;
        float y = o.height() > 0f ? o.y() : o.y() - 0.5f;
        return new Rectangle(r.pixelX() + x * tw, r.pixelY() + r.pixelHeight() - (y + h) * th, w * tw, h * th);
    }

    /** A room-local area (world units, y up) as world-file pixels. */
    static Rectangle localToPixels(MapWorld world, WorldRoom r, Rectangle local) {
        float ppu = world.pixelsPerUnit();
        return new Rectangle(r.pixelX() + local.x * ppu, r.pixelY() + r.pixelHeight() - (local.y + local.height) * ppu,
                local.width * ppu, local.height * ppu);
    }

    private static List<String> names(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        for (String s : text.split(",")) {
            if (!s.isBlank()) {
                out.add(s.trim());
            }
        }
        return out;
    }

    /** The colour of a gating name (RGB): {@code key:<colour>} its colour, abilities blue, flags grey. */
    static int colour(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (Requirements.isKey(n)) {
            return switch (Requirements.bare(n)) {
                case "red" -> 0xE04848;
                case "blue" -> 0x4878E0;
                case "green" -> 0x48C060;
                case "yellow", "gold" -> 0xE8C840;
                case "purple" -> 0xA060E0;
                case "orange" -> 0xE89038;
                case "white", "silver" -> 0xE8E8E8;
                case "cyan" -> 0x40D0E0;
                default -> 0xD0A040;
            };
        }
        return Requirements.isAbility(n) ? 0x60B8FF : 0xB0B0B0;
    }
}
