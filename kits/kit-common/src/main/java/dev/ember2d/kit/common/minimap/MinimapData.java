package dev.ember2d.kit.common.minimap;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.maps.MapGroupLayer;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapLayers;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.common.world.RoomMaps;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldDoor;
import dev.ember2d.tilemap.WorldExit;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * What a minimap shows (F-081), built once per world or map; no drawing here. A grid over the world in world units:
 * <ul>
 *   <li>{@link Kind#ROOM_CELLS}: rooms of a {@link MapWorld} cut into cells (usually one screen each); each cell knows
 *       its room, the sides that are walls and the sides that are open exits.</li>
 *   <li>{@link Kind#TILES}: one dot per block of tiles (or per cell of a colour grid), with a colour.</li>
 * </ul>
 * Cells are numbered {@code row * columns + column}, row 0 at the bottom.
 */
@PublicApi
public final class MinimapData {

    /** The kind of map. */
    public enum Kind { ROOM_CELLS, TILES }

    /** Side bits of {@link #walls(int)} and {@link #doors(int)}. */
    public static final int LEFT = 1;
    public static final int RIGHT = 2;
    public static final int UP = 4;
    public static final int DOWN = 8;

    /** A room map property and an object property naming the icon to show (save, boss, shop, exit, ...). */
    public static final String MAP_ICON = "mapIcon";
    /** A tile property: the tile's colour on tile maps, {@code #RRGGBB} or {@code #RRGGBBAA}. */
    public static final String MAP_COLOR = "mapColor";
    /** The colour of solid tiles without {@code mapColor}. */
    public static final int WALL_COLOUR = 0x3A3550FF;
    /** The colour of other tiles without {@code mapColor}. */
    public static final int FLOOR_COLOUR = 0xB8B0C8FF;

    private static final Log LOG = Log.get("minimap");

    private final Kind kind;
    private final int columns;
    private final int rows;
    private final float originX;
    private final float originY;
    private final float cellWidth;
    private final float cellHeight;
    private final int[] roomOf;        // room index per cell, -1 for none (room cells)
    private final byte[] walls;
    private final byte[] doors;
    private final int[] colours;       // RGBA8888 per cell, 0 = nothing (tiles)
    private final List<String> rooms;
    private final List<MapIcon> icons = new ArrayList<>();

    private MinimapData(Kind kind, int columns, int rows, float originX, float originY, float cellWidth,
            float cellHeight, List<String> rooms) {
        if (columns <= 0 || rows <= 0) {
            throw new IllegalArgumentException("A minimap needs at least one cell (was " + columns + " x " + rows + ")");
        }
        if (!(cellWidth > 0f) || !(cellHeight > 0f)) {
            throw new IllegalArgumentException("Cell size must be > 0 (was " + cellWidth + " x " + cellHeight + ")");
        }
        this.kind = kind;
        this.columns = columns;
        this.rows = rows;
        this.originX = originX;
        this.originY = originY;
        this.cellWidth = cellWidth;
        this.cellHeight = cellHeight;
        int n = columns * rows;
        this.roomOf = new int[n];
        java.util.Arrays.fill(roomOf, -1);
        this.walls = new byte[n];
        this.doors = new byte[n];
        this.colours = new int[n];
        this.rooms = rooms;
    }

    /**
     * Room cells of a world. Each room is cut into cells of {@code cellWidth x cellHeight} world units, counted from the
     * world's top-left corner as Tiled lays rooms out; place rooms on multiples of the cell size (a room off the grid
     * is drawn in the cells its bottom-left corner falls in, and sizes round up). {@code maps} supplies room maps for
     * icons (the {@code mapIcon} map property, objects with {@code mapIcon}, doors); null reads no maps, and
     * {@link #addIcons(WorldRoom, TileMap)} adds a room's icons later (when it is entered).
     */
    public static MinimapData ofWorld(MapWorld world, float cellWidth, float cellHeight, RoomMaps maps) {
        Objects.requireNonNull(world, "world");
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        List<String> names = new ArrayList<>();
        for (WorldRoom r : world.rooms()) {
            minX = Math.min(minX, r.x());
            minY = Math.min(minY, r.y());
            maxX = Math.max(maxX, r.x() + r.width());
            maxY = Math.max(maxY, r.y() + r.height());
            names.add(r.name());
        }
        int cols = cells(maxX - minX, cellWidth);
        int rows = cells(maxY - minY, cellHeight);
        // Tiled lays worlds out from the top-left: keep the top edge on a cell line
        MinimapData d = new MinimapData(Kind.ROOM_CELLS, cols, rows, minX, maxY - rows * cellHeight, cellWidth,
                cellHeight, Collections.unmodifiableList(names));
        for (int i = 0; i < world.rooms().size(); i++) {
            WorldRoom r = world.rooms().get(i);
            int c0 = d.column(r.x() + 1e-4f);
            int r0 = d.row(r.y() + 1e-4f);
            int c1 = c0 + cells(r.width(), cellWidth) - 1;
            int r1 = r0 + cells(r.height(), cellHeight) - 1;
            for (int y = r0; y <= r1 && y < rows; y++) {
                for (int x = c0; x <= c1 && x < cols; x++) {
                    if (d.roomOf[y * cols + x] < 0) {
                        d.roomOf[y * cols + x] = i;
                    }
                }
            }
        }
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < cols; x++) {
                int cell = y * cols + x;
                int room = d.roomOf[cell];
                if (room < 0) {
                    continue;
                }
                WorldRoom r = world.rooms().get(room);
                d.side(world, r, cell, x - 1, y, LEFT, WorldExit.Side.LEFT);
                d.side(world, r, cell, x + 1, y, RIGHT, WorldExit.Side.RIGHT);
                d.side(world, r, cell, x, y + 1, UP, WorldExit.Side.UP);
                d.side(world, r, cell, x, y - 1, DOWN, WorldExit.Side.DOWN);
            }
        }
        if (maps != null) {
            for (WorldRoom r : world.rooms()) {
                d.addIcons(r, maps.map(r));
            }
        }
        return d;
    }

    /** Marks one side of a cell as inside the room, an open exit, or a wall. */
    private void side(MapWorld world, WorldRoom r, int cell, int nx, int ny, int bit, WorldExit.Side side) {
        if (nx >= 0 && ny >= 0 && nx < columns && ny < rows && roomOf[ny * columns + nx] == roomOf[cell]) {
            return;   // the same room continues
        }
        int x = cell % columns;
        int y = cell / columns;
        // the middle of this side, along the room's edge (room-local units)
        float along = side == WorldExit.Side.LEFT || side == WorldExit.Side.RIGHT
                ? originY + (y + 0.5f) * cellHeight - r.y()
                : originX + (x + 0.5f) * cellWidth - r.x();
        WorldExit exit = world.exitAt(r, side, along);
        if (exit == null) {
            // a cell side may be shorter than the exit's range: look along the whole side
            float span = side == WorldExit.Side.LEFT || side == WorldExit.Side.RIGHT ? cellHeight : cellWidth;
            for (float t = 0.05f; t < 1f && exit == null; t += 0.1f) {
                exit = world.exitAt(r, side, along - span / 2f + t * span);
            }
        }
        if (exit != null) {
            doors[cell] |= (byte) bit;
        } else {
            walls[cell] |= (byte) bit;
        }
    }

    /**
     * One dot per block of {@code block x block} tiles. A block's colour is its first tile from the top layer down
     * with a {@code mapColor} property, else wall colour if any tile in it is solid, else floor colour if it has any
     * tile; empty blocks are not drawn. Hidden layers are skipped. Icons come from objects with {@code mapIcon}.
     */
    public static MinimapData ofTileMap(TileMap map, int block) {
        Objects.requireNonNull(map, "map");
        if (block < 1) {
            throw new IllegalArgumentException("block must be >= 1 (was " + block + ")");
        }
        int cols = (map.width() + block - 1) / block;
        int rows = (map.height() + block - 1) / block;
        MinimapData d = new MinimapData(Kind.TILES, cols, rows, 0f, 0f, block * map.tileWidth(),
                block * map.tileHeight(), List.of());
        List<TiledMapTileLayer> layers = new ArrayList<>();
        tileLayers(map.tiled().getLayers(), layers);
        ObjectSet<String> warned = new ObjectSet<>();
        for (int by = 0; by < rows; by++) {
            for (int bx = 0; bx < cols; bx++) {
                d.colours[by * cols + bx] = blockColour(map, layers, bx * block, by * block, block, warned);
            }
        }
        d.objectIcons(map, null, 0f, 0f);
        return d;
    }

    private static void tileLayers(MapLayers in, List<TiledMapTileLayer> out) {
        for (MapLayer l : in) {
            if (!l.isVisible() && !TileMap.COLLISION_LAYER.equals(l.getName())) {
                continue;
            }
            if (l instanceof MapGroupLayer g) {
                tileLayers(g.getLayers(), out);
            } else if (l instanceof TiledMapTileLayer t) {
                out.add(t);
            }
        }
    }

    private static int blockColour(TileMap map, List<TiledMapTileLayer> layers, int x0, int y0, int block,
            ObjectSet<String> warned) {
        boolean any = false;
        boolean solid = false;
        for (int y = y0; y < y0 + block && y < map.height(); y++) {
            for (int x = x0; x < x0 + block && x < map.width(); x++) {
                for (int i = layers.size() - 1; i >= 0; i--) {
                    TiledMapTileLayer layer = layers.get(i);
                    TiledMapTileLayer.Cell c = layer.getCell(x, y);
                    TiledMapTile tile = c == null ? null : c.getTile();
                    if (tile == null) {
                        continue;
                    }
                    any = true;
                    MapProperties p = tile.getProperties();
                    if (TileMap.COLLISION_LAYER.equals(layer.getName())
                            || Boolean.TRUE.equals(p.get(TileMap.SOLID, Boolean.class))) {
                        solid = true;
                    }
                    Object colour = p.get(MAP_COLOR);
                    if (colour instanceof String s) {
                        int parsed = parseColour(s);
                        if (parsed != 0) {
                            return parsed;
                        }
                        if (warned.add(s)) {
                            LOG.warn(map.source() + ": tile " + tile.getId() + " has mapColor \"" + s
                                    + "\", not #RRGGBB or #RRGGBBAA; drawn as floor");
                        }
                    } else if (colour instanceof Color c2) {
                        return Color.rgba8888(c2);   // a Tiled "color" property
                    }
                }
            }
        }
        if (!any) {
            return 0;
        }
        return solid ? WALL_COLOUR : FLOOR_COLOUR;
    }

    /** {@code #RRGGBB} or {@code #RRGGBBAA} as RGBA8888, or 0 if malformed. */
    static int parseColour(String s) {
        String h = s.startsWith("#") ? s.substring(1) : s;
        if (h.length() != 6 && h.length() != 8) {
            return 0;
        }
        try {
            long v = Long.parseLong(h, 16);
            return h.length() == 6 ? (int) ((v << 8) | 0xFF) : (int) v;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * One dot per cell of a colour grid (RGBA8888, 0 = nothing, row 0 at the bottom), for example a generated level
     * through kit-procgen's {@code MinimapGrids}. Cells are {@code cellWidth x cellHeight} world units from (0, 0).
     */
    public static MinimapData ofColours(int[] colours, int columns, int rows, float cellWidth, float cellHeight) {
        Objects.requireNonNull(colours, "colours");
        if (colours.length != columns * rows) {
            throw new IllegalArgumentException("colours has " + colours.length + " values for " + columns + " x "
                    + rows + " cells");
        }
        MinimapData d = new MinimapData(Kind.TILES, columns, rows, 0f, 0f, cellWidth, cellHeight, List.of());
        System.arraycopy(colours, 0, d.colours, 0, colours.length);
        return d;
    }

    /**
     * Adds a room's icons from its map: the map property {@code mapIcon} (in the room's middle cell), objects with
     * {@code mapIcon}, and doors ({@code "door"}). Call it once per room; for worlds built without maps, call it when
     * a room is entered.
     */
    public void addIcons(WorldRoom room, TileMap map) {
        if (kind != Kind.ROOM_CELLS) {
            throw new IllegalStateException("addIcons is for room cells");
        }
        for (MapIcon i : icons) {
            if (i.label() != null && i.label().startsWith(room.name() + "/")) {
                return;   // already added
            }
        }
        Object icon = map.properties().get(MAP_ICON);
        if (icon instanceof String s && !s.isBlank()) {
            float cx = room.x() + room.width() / 2f;
            float cy = room.y() + room.height() / 2f;
            icons.add(new MapIcon(s, cellAt(cx, cy), cx, cy, room.name() + "/" + room.name()));
        }
        objectIcons(map, room, room.x(), room.y());
        for (WorldDoor door : MapWorld.doors(room, map)) {
            float cx = room.x() + door.area().x + door.area().width / 2f;
            float cy = room.y() + door.area().y + door.area().height / 2f;
            icons.add(new MapIcon("door", cellAt(cx, cy), cx, cy, room.name() + "/" + door.name()));
        }
    }

    private void objectIcons(TileMap map, WorldRoom room, float dx, float dy) {
        float unit = map.tileWidth() / map.tiled().getProperties().get("tilewidth", 1, Integer.class);
        List<MapObject> objects = new ArrayList<>();
        objects(map.tiled().getLayers(), objects);
        Rectangle r = new Rectangle();
        for (MapObject o : objects) {
            Object icon = o.getProperties().get(MAP_ICON);
            if (!(icon instanceof String s) || s.isBlank()) {
                continue;
            }
            float x;
            float y;
            if (o instanceof RectangleMapObject ro && ro.getRectangle().width > 0f) {
                r.set(ro.getRectangle());
                x = (r.x + r.width / 2f) * unit;
                y = (r.y + r.height / 2f) * unit;
            } else {
                x = o.getProperties().get("x", 0f, Float.class) * unit;
                y = o.getProperties().get("y", 0f, Float.class) * unit;
            }
            String name = o.getName() != null ? o.getName() : s;
            icons.add(new MapIcon(s, cellAt(x + dx, y + dy), x + dx, y + dy,
                    room != null ? room.name() + "/" + name : name));
        }
    }

    private static void objects(MapLayers layers, List<MapObject> out) {
        for (MapLayer l : layers) {
            if (l instanceof MapGroupLayer g) {
                objects(g.getLayers(), out);
            } else {
                for (MapObject o : l.getObjects()) {
                    out.add(o);
                }
            }
        }
    }

    /** Adds an icon in code (a boss the game knows about, a quest target). */
    public void addIcon(String icon, float worldX, float worldY, String label) {
        icons.add(new MapIcon(icon, cellAt(worldX, worldY), worldX, worldY, label));
    }

    private static int cells(float size, float cell) {
        return Math.max(1, (int) Math.ceil(size / cell - 1e-4f));
    }

    private int column(float worldX) {
        return (int) Math.floor((worldX - originX) / cellWidth);
    }

    private int row(float worldY) {
        return (int) Math.floor((worldY - originY) / cellHeight);
    }

    public Kind kind() {
        return kind;
    }

    public int columns() {
        return columns;
    }

    public int rows() {
        return rows;
    }

    public int cellCount() {
        return columns * rows;
    }

    /** World position of the grid's bottom-left corner. */
    public float originX() {
        return originX;
    }

    public float originY() {
        return originY;
    }

    public float cellWidth() {
        return cellWidth;
    }

    public float cellHeight() {
        return cellHeight;
    }

    /** The cell holding a world position, or -1 outside the grid. */
    public int cellAt(float worldX, float worldY) {
        int x = column(worldX);
        int y = row(worldY);
        return x < 0 || y < 0 || x >= columns || y >= rows ? -1 : y * columns + x;
    }

    /** A world position in grid units (fractional column and row). */
    public Vector2 toGrid(float worldX, float worldY, Vector2 out) {
        return out.set((worldX - originX) / cellWidth, (worldY - originY) / cellHeight);
    }

    /** Whether the cell shows anything: a room cell, or a tile block with a colour. */
    public boolean filled(int cell) {
        return kind == Kind.ROOM_CELLS ? roomOf[cell] >= 0 : colours[cell] != 0;
    }

    /** The sides of a room cell that are walls ({@link #LEFT} | {@link #RIGHT} | {@link #UP} | {@link #DOWN}). */
    public int walls(int cell) {
        return walls[cell];
    }

    /** The sides of a room cell that are open exits into another room. */
    public int doors(int cell) {
        return doors[cell];
    }

    /** The room of a cell, or null. */
    public String room(int cell) {
        int r = roomOf[cell];
        return r < 0 ? null : rooms.get(r);
    }

    /** The room index of a cell (index in {@link #rooms()}), or -1. */
    public int roomIndex(int cell) {
        return roomOf[cell];
    }

    /** Room names, in world order (room cells; empty for tiles). */
    public List<String> rooms() {
        return rooms;
    }

    /** A tile block's colour (RGBA8888), 0 for nothing. */
    public int colour(int cell) {
        return colours[cell];
    }

    public List<MapIcon> icons() {
        return Collections.unmodifiableList(icons);
    }
}
