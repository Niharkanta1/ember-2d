package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.maps.tiled.TiledMap;
import dev.ember2d.kit.procgen.rooms.Room;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Map tab on room maps (F-074): connectors from a drag, room properties and layers, problems from the runtime's
 * room reader that appear and clear as the map changes, and New Room templates that the reader takes.
 */
class RoomViewTest {

    @TempDir
    Path temp;
    private Path assets;

    @BeforeEach
    void copyDemoAssets() throws IOException {
        Path source = MapTestSupport.repoRoot().resolve("demos/demo-level-graphs/core/assets");
        assets = temp.resolve("assets");
        try (Stream<Path> files = Files.walk(source)) {
            for (Path f : files.toList()) {
                Path to = assets.resolve(source.relativize(f).toString());
                if (Files.isDirectory(f)) {
                    Files.createDirectories(to);
                } else {
                    Files.copy(f, to);
                }
            }
        }
        MapTestSupport.installGdx();
    }

    @AfterEach
    void clear() {
        MapTestSupport.clearGdx();
    }

    private static List<String> problems(MapEditorSession s) throws IOException {
        s.save();
        TiledMap map = MapTestSupport.runtimeMap(s.document().file(), 16f).tiled();
        return RoomView.problems(s.document(), map, "room");
    }

    @Test
    void aDragMakesAConnectorOnTheNearestEdge() {
        // a 10 x 6 room of 16 px tiles: 160 x 96 px
        RoomView.Connector left = RoomView.connectorFor(2f, 20f, 10f, 50f, 10, 6, 16, 16);
        assertThat(left).isEqualTo(new RoomView.Connector(Room.Side.LEFT, 0f, 16f, 16f, 48f));
        RoomView.Connector right = RoomView.connectorFor(158f, 40f, 150f, 33f, 10, 6, 16, 16);
        assertThat(right).isEqualTo(new RoomView.Connector(Room.Side.RIGHT, 144f, 32f, 16f, 16f));
        RoomView.Connector up = RoomView.connectorFor(40f, 1f, 90f, 3f, 10, 6, 16, 16);
        assertThat(up).isEqualTo(new RoomView.Connector(Room.Side.UP, 32f, 0f, 64f, 16f));
        RoomView.Connector down = RoomView.connectorFor(70f, 95f, 70f, 95f, 10, 6, 16, 16);
        assertThat(down).isEqualTo(new RoomView.Connector(Room.Side.DOWN, 64f, 80f, 16f, 16f));
        assertThat(down.sideName()).isEqualTo("down");
        // a drag past the map's end stays inside it
        RoomView.Connector clipped = RoomView.connectorFor(-30f, 60f, 4f, 140f, 10, 6, 16, 16);
        assertThat(clipped.y() + clipped.height()).isEqualTo(96f);
    }

    @Test
    void problemsAppearAndClearAsConnectorsChange() throws IOException {
        MapEditorSession s = MapEditorSession.open(assets.resolve("rooms/hall.tmx"), null);
        assertThat(RoomView.isRoomMap(s.document())).isTrue();
        assertThat(problems(s)).isEmpty();

        s.layerPath(RoomView.CONNECTORS);
        assertThat(s.onConnectors()).isTrue();
        s.selectObjects(s.objects().stream().map(MapObjectData::id).toList(), false);
        s.deleteSelectedObjects();
        assertThat(problems(s)).anyMatch(p -> p.contains("no connectors"));

        assertThat(s.placeConnector(3f, 30f, 6f, 46f)).isTrue();   // the left edge, row 1..2
        MapObjectData c = s.selectedObjects().get(0);
        assertThat(c.properties().get("side")).isEqualTo(new MapObjectData.TypedValue("string", "left"));
        assertThat(List.of(c.x(), c.y(), c.width(), c.height())).containsExactly(0f, 16f, 16f, 32f);
        assertThat(problems(s)).isEmpty();
        TiledMap map = MapTestSupport.runtimeMap(s.document().file(), 16f).tiled();
        Room room = Room.fromMap(map, "hall", new ArrayList<>());
        assertThat(room.connectors().size).isEqualTo(1);
        assertThat(room.connectors().first().side).isEqualTo(Room.Side.LEFT);
        assertThat(room.connectors().first().width).isEqualTo(2);

        // moved off the edge: the reader would move it back; the room view says so
        s.moveSelectedObjects(48f, 0f);
        assertThat(problems(s)).anyMatch(p -> p.contains("not on the left edge"));
        s.undo();
        assertThat(problems(s)).isEmpty();

        // a side the reader does not know
        s.setObjectProperty(c.id(), "side", "string", "sideways");
        assertThat(problems(s)).anyMatch(p -> p.contains("left, right, up or down"));
    }

    @Test
    void roomPropertiesAndLayersAreWrittenForTheReader() throws IOException {
        MapEditorSession s = MapEditorSession.open(assets.resolve("rooms/hall.tmx"), null);
        s.setRoomProperty("tags", " start , boss,, ");
        s.setRoomProperty("weight", "2.5");
        s.setRoomProperty("max", "1");
        s.setEmptyIsFloor(true);
        assertThatThrownBy(() -> s.setRoomProperty("weight", "0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.setRoomProperty("min", "-1")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.setRoomProperty("max", "lots")).isInstanceOf(IllegalArgumentException.class);
        assertThat(RoomView.property(s.document(), "tags")).isEqualTo("start,boss");

        assertThat(s.addRoomLayer(RoomView.MARKERS)).isTrue();
        assertThat(s.addRoomLayer(RoomView.MARKERS)).isFalse();
        assertThat(s.addRoomLayer(RoomView.CHANCE)).isTrue();
        assertThat(s.objectOps().spawnOff(RoomView.MARKERS)).isTrue();
        s.undo();   // the chance layer
        assertThat(s.document().layer(RoomView.CHANCE)).isNull();
        assertThat(s.document().layer(RoomView.MARKERS)).isNotNull();
        s.undo();   // the markers layer and its spawn = false in one step
        assertThat(s.document().layer(RoomView.MARKERS)).isNull();
        s.redo();
        s.save();

        TiledMap map = MapTestSupport.runtimeMap(s.document().file(), 16f).tiled();
        List<String> problems = new ArrayList<>();
        Room room = Room.fromMap(map, "hall", problems);
        assertThat(problems).isEmpty();
        assertThat(room.tags()).containsExactly("start", "boss");
        assertThat(room.weight()).isEqualTo(2.5f);
        assertThat(RoomView.emptyIsFloor(s.document())).isTrue();
        for (int y = 0; y < room.height(); y++) {
            for (int x = 0; x < room.width(); x++) {
                assertThat(room.cell(x, y)).isNotEqualTo(Room.EMPTY);
            }
        }
    }

    @Test
    void newRoomTemplatesAreReadByTheRuntime() throws IOException {
        Path tsx = assets.resolve("maps/dungeon.tsx");
        int wall = NewRoom.wallTile(tsx);
        assertThat(wall).isGreaterThan(0);
        Path four = NewRoom.create(assets, new NewRoom.NewRoomSpec("four", 11, 7, tsx, NewRoom.Template.FOUR_DOORS,
                3));
        Path corridor = NewRoom.create(assets, new NewRoom.NewRoomSpec("corridor", 8, 5, tsx,
                NewRoom.Template.CORRIDOR, 1));
        Path box = NewRoom.create(assets, new NewRoom.NewRoomSpec("box", 6, 6, tsx, NewRoom.Template.CLOSED_BOX, 1));
        assertThat(four).isEqualTo(assets.resolve("rooms/four.tmx"));
        assertThatThrownBy(() -> NewRoom.create(assets, new NewRoom.NewRoomSpec("box", 6, 6, tsx,
                NewRoom.Template.CLOSED_BOX, 1))).isInstanceOf(IOException.class).hasMessageContaining("exists");
        assertThat(NewRoom.problems(new NewRoom.NewRoomSpec("Bad Name", 2, 6, null, NewRoom.Template.CORRIDOR, 9)))
                .hasSize(4);

        List<String> problems = new ArrayList<>();
        Room r4 = Room.fromMap(MapTestSupport.runtimeMap(four, 16f).tiled(), "four", problems);
        assertThat(problems).isEmpty();
        assertThat(r4.connectors().size).isEqualTo(4);
        for (Room.Side side : Room.Side.values()) {
            assertThat(r4.opens(side)).as(side.name()).isTrue();
        }
        assertThat(r4.connectors()).allMatch(c -> c.width == 3);
        assertThat(r4.cell(0, 0)).isEqualTo(Room.WALL);
        assertThat(r4.cell(0, 3)).as("the left door").isNotEqualTo(Room.WALL);

        Room rc = Room.fromMap(MapTestSupport.runtimeMap(corridor, 16f).tiled(), "corridor", problems);
        assertThat(problems).isEmpty();
        assertThat(rc.opens(Room.Side.LEFT) && rc.opens(Room.Side.RIGHT)).isTrue();
        assertThat(rc.opens(Room.Side.UP) || rc.opens(Room.Side.DOWN)).isFalse();
        assertThat(rc.connectors()).allMatch(c -> c.width == 3);

        Room.fromMap(MapTestSupport.runtimeMap(box, 16f).tiled(), "box", problems);
        assertThat(problems).anyMatch(p -> p.contains("no connectors"));

        // the new room opens in the Map tab as a room, with the connectors layer not spawned
        MapEditorSession s = MapEditorSession.open(four, null);
        assertThat(s.readOnly()).isFalse();
        assertThat(RoomView.isRoomMap(s.document())).isTrue();
        assertThat(s.objectOps().spawnOff(RoomView.CONNECTORS)).isTrue();
        assertThat(s.objectOps().objects(RoomView.CONNECTORS)).hasSize(4);
    }
}
