package dev.ember2d.tilemap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Map worlds (F-079): Tiled .world files, room positions, neighbours, edge exits, doors. */
class MapWorldTest {

    static final float PPU = 16f;

    /**
     * <pre>
     *   +----------+-----+          hall 320 x 180 at (0, 0); tower 160 x 360 at (320, 0), twice as high
     *   |   hall   |tower|          cellar 160 x 180 at (80, 180): under the hall's middle (80..240)
     *   +--+-----+-+     |          corner 160 x 180 at (480, 360): touches the tower's bottom-right corner at a
     *      |cellar|      |          point only
     *      +------+      +-----+
     *                    |corner
     * </pre>
     */
    static final String WORLD = """
            { "type": "world", "onlyShowAdjacentMaps": false, "maps": [
              {"fileName": "hall.tmx", "x": 0, "y": 0, "width": 320, "height": 180},
              {"fileName": "rooms/tower.tmx", "x": 320, "y": 0, "width": 160, "height": 360},
              {"fileName": "../maps/cellar.tmx", "x": 80, "y": 180, "width": 160, "height": 180},
              {"fileName": "corner.tmx", "x": 480, "y": 360, "width": 160, "height": 180} ] }
            """;

    static Assets assets(Map<String, String> paths) {
        return new Assets() {
            @Override
            public <T> T get(String id, Class<T> type) {
                return null;
            }

            @Override
            public TextureRegion region(String id) {
                return null;
            }

            @Override
            public AsyncLoad loadGroup(String group) {
                return null;
            }

            @Override
            public void unloadGroup(String group) {
            }

            @Override
            public boolean isLoaded(String id) {
                return paths.containsKey(id);
            }

            @Override
            public boolean contains(String id) {
                return paths.containsKey(id);
            }

            @Override
            public List<String> ids() {
                return new ArrayList<>(paths.keySet());
            }

            @Override
            public String path(String id) {
                return paths.getOrDefault(id, id);
            }
        };
    }

    static Map<String, String> manifest() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("world.castle", "maps/castle.world");
        m.put("room.hall", "maps/hall.tmx");
        m.put("room.tower", "maps/rooms/tower.tmx");
        m.put("room.cellar", "maps/cellar.tmx");
        m.put("room.corner", "maps/corner.tmx");
        return m;
    }

    static MapWorld castle() {
        return MapWorld.parse(new JsonReader().parse(WORLD), "maps/castle.world", assets(manifest()), PPU);
    }

    @Test
    void roomsComeWithTheirMapsAndWorldPositionsYUp() {
        MapWorld w = castle();
        assertThat(w.rooms()).extracting(WorldRoom::name).containsExactly("hall", "tower", "cellar", "corner");
        WorldRoom hall = w.room("hall");
        assertThat(hall.mapId()).isEqualTo("room.hall");
        assertThat(w.room("tower").mapId()).isEqualTo("room.tower");
        assertThat(w.room("cellar").mapId()).as("../maps/ from maps/ is maps/").isEqualTo("room.cellar");
        assertThat(hall.x()).isZero();
        assertThat(hall.y()).isEqualTo(-180f / PPU);
        assertThat(hall.width()).isEqualTo(20f);
        assertThat(w.room("cellar").y()).as("below the hall: smaller y").isEqualTo(-360f / PPU);
        assertThat(w.roomAt(25f, -5f)).isSameAs(w.room("tower"));
        assertThat(w.roomAt(-1f, -1f)).isNull();
        assertThat(w.room("nope")).isNull();
    }

    @Test
    void touchingEdgesAreExitsOnBothRooms() {
        MapWorld w = castle();
        WorldRoom hall = w.room("hall");
        WorldRoom tower = w.room("tower");
        WorldRoom cellar = w.room("cellar");
        assertThat(w.neighbours(hall)).containsExactly(tower, cellar);
        assertThat(w.neighbours(w.room("corner"))).as("a corner point is not an edge").isEmpty();

        WorldExit right = w.exitAt(hall, WorldExit.Side.RIGHT, 5f);
        assertThat(right.to()).isSameAs(tower);
        assertThat(right.start()).isZero();
        assertThat(right.end()).isEqualTo(180f / PPU);
        // the tower is twice as high: the hall touches its upper half
        WorldExit left = w.exitAt(tower, WorldExit.Side.LEFT, 15f);
        assertThat(left.to()).isSameAs(hall);
        assertThat(left.start()).isEqualTo(180f / PPU);
        assertThat(w.exitAt(tower, WorldExit.Side.LEFT, 5f)).as("below the hall the tower's left edge is a wall")
                .isNull();

        WorldExit down = w.exitAt(hall, WorldExit.Side.DOWN, 10f);
        assertThat(down.to()).isSameAs(cellar);
        assertThat(down.start()).isEqualTo(80f / PPU);
        assertThat(down.end()).isEqualTo(240f / PPU);
        assertThat(w.exitAt(hall, WorldExit.Side.DOWN, 2f)).as("left of the cellar: wall").isNull();
        assertThat(w.exitAt(cellar, WorldExit.Side.UP, 0f).to()).isSameAs(hall);
        assertThat(w.exitAt(hall, WorldExit.Side.LEFT, 5f)).isNull();
    }

    @Test
    void localAndWorldPositions() {
        MapWorld w = castle();
        WorldRoom tower = w.room("tower");
        Vector2 p = w.toWorld(tower, 2f, 3f, new Vector2());
        assertThat(p).isEqualTo(new Vector2(22f, -22.5f + 3f));
        assertThat(w.toLocal(tower, p.x, p.y, new Vector2())).isEqualTo(new Vector2(2f, 3f));
        // the same world point from the hall's right edge into the tower
        WorldRoom hall = w.room("hall");
        Vector2 inHall = w.toWorld(hall, 20f, 4f, new Vector2());
        assertThat(w.toLocal(tower, inHall.x, inHall.y, new Vector2())).isEqualTo(new Vector2(0f, 4f + 180f / PPU));
    }

    @Test
    void badWorldsNameTheFileAndEntry() {
        Assets a = assets(manifest());
        assertThatThrownBy(() -> MapWorld.parse(new JsonReader().parse("{\"type\": \"map\"}"), "w.world", a, PPU))
                .hasMessageContaining("w.world").hasMessageContaining("\"world\"");
        assertThatThrownBy(() -> MapWorld.parse(new JsonReader().parse("{\"maps\": []}"), "w.world", a, PPU))
                .hasMessageContaining("at least one map");
        assertThatThrownBy(() -> MapWorld.parse(new JsonReader().parse(
                "{\"maps\": [{\"fileName\": \"x.tmx\", \"x\": 0, \"y\": 0, \"width\": 1, \"height\": 1}],"
                        + " \"patterns\": [{\"regexp\": \"a\"}]}"), "w.world", a, PPU))
                .hasMessageContaining("patterns");
        assertThatThrownBy(() -> MapWorld.parse(new JsonReader().parse(
                "{\"maps\": [{\"fileName\": \"missing.tmx\", \"x\": 0, \"y\": 0, \"width\": 1, \"height\": 1}]}"),
                "maps/w.world", a, PPU)).hasMessageContaining("maps/missing.tmx").hasMessageContaining("manifest");
        assertThatThrownBy(() -> MapWorld.parse(new JsonReader().parse(
                "{\"maps\": [{\"fileName\": \"hall.tmx\", \"x\": 0, \"width\": 1, \"height\": 1}]}"),
                "maps/w.world", a, PPU)).hasMessageContaining("maps[0] hall.tmx").hasMessageContaining("\"y\"");
        assertThatThrownBy(() -> MapWorld.builder(PPU).room("a", "m", 0, 0, 1, 1).room("a", "n", 1, 0, 1, 1).build())
                .hasMessageContaining("two rooms are named \"a\"");
        assertThatThrownBy(() -> MapWorld.builder(PPU).room("a", "m", 0, 0, 0, 1)).hasMessageContaining("size");
    }

    @Test
    void worldsBuiltInCodeHaveTheSameExits() {
        MapWorld w = MapWorld.builder(PPU).room("a", "m.a", 0, 0, 160, 160).room("b", "m.b", 160, 80, 160, 160)
                .build();
        WorldExit e = w.exitAt(w.room("a"), WorldExit.Side.RIGHT, 1f);
        assertThat(e.to().name()).isEqualTo("b");
        assertThat(e.start()).isZero();
        assertThat(e.end()).isEqualTo(5f);
        assertThat(w.exits(w.room("b"))).singleElement().satisfies(x -> {
            assertThat(x.side()).isEqualTo(WorldExit.Side.LEFT);
            assertThat(x.start()).isEqualTo(5f);
            assertThat(x.end()).isEqualTo(10f);
        });
    }

    @Test
    void doorsAreObjectsWithAnExitProperty() {
        TiledMap tiled = new TiledMap();
        tiled.getProperties().put("width", 20);
        tiled.getProperties().put("height", 10);
        tiled.getProperties().put("tilewidth", 16);
        tiled.getProperties().put("tileheight", 16);
        tiled.getProperties().put("orientation", "orthogonal");
        tiled.getLayers().add(new TiledMapTileLayer(20, 10, 16, 16));
        MapLayer markers = new MapLayer();
        markers.setName("markers");
        RectangleMapObject door = new RectangleMapObject(32f, 16f, 16f, 32f);
        door.setName("cellar_door");
        door.getProperties().put("exit", "cellar");
        door.getProperties().put("to", "stairs");
        markers.getObjects().add(door);
        MapObject point = new MapObject();
        point.getProperties().put("x", 160f);
        point.getProperties().put("y", 80f);
        point.getProperties().put("exit", "tower");
        point.getProperties().put("transition", "scroll");
        markers.getObjects().add(point);
        MapObject plain = new MapObject();
        plain.getProperties().put("x", 0f);
        markers.getObjects().add(plain);
        tiled.getLayers().add(markers);
        TileMap map = TileMap.of(tiled, "hall", PPU);

        List<WorldDoor> doors = MapWorld.doors(castle().room("hall"), map);
        assertThat(doors).hasSize(2);
        WorldDoor d = doors.get(0);
        assertThat(d.name()).isEqualTo("cellar_door");
        assertThat(d.target()).isEqualTo("cellar");
        assertThat(d.arrive()).isEqualTo("stairs");
        assertThat(d.transition()).isEqualTo("fade");
        assertThat(d.area().x).isEqualTo(2f);
        assertThat(d.area().height).isEqualTo(2f);
        WorldDoor p = doors.get(1);
        assertThat(p.area().x).isEqualTo(9.5f);
        assertThat(p.area().width).isEqualTo(1f);
        assertThat(p.transition()).isEqualTo("scroll");
        assertThat(p.arrive()).isNull();
    }

    @Test
    void loadReadsTheWorldAsset() {
        Map<String, String> paths = manifest();
        JsonValue json = new JsonReader().parse(WORLD);
        Assets base = assets(paths);
        Assets a = new Assets() {
            @Override
            public <T> T get(String id, Class<T> type) {
                return type.cast(id.equals("world.castle") ? json : null);
            }

            @Override
            public TextureRegion region(String id) {
                return null;
            }

            @Override
            public AsyncLoad loadGroup(String group) {
                return null;
            }

            @Override
            public void unloadGroup(String group) {
            }

            @Override
            public boolean isLoaded(String id) {
                return true;
            }

            @Override
            public boolean contains(String id) {
                return base.contains(id);
            }

            @Override
            public List<String> ids() {
                return base.ids();
            }

            @Override
            public String path(String id) {
                return base.path(id);
            }
        };
        MapWorld w = MapWorld.load(a, "world.castle", PPU);
        assertThat(w.source()).isEqualTo("maps/castle.world");
        assertThat(w.rooms()).hasSize(4);
    }
}
