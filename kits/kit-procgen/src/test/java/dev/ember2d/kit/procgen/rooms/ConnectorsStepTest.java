package dev.ember2d.kit.procgen.rooms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.maps.tiled.TiledMap;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.MapBuilder;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.state.LevelExport;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** F-076: the connectors step turns a generated level into a room that {@link Room#fromMap} reads. */
class ConnectorsStepTest {

    private static String graph(String connectors, String extraNodes, String room) {
        return "{\"version\": 1, \"size\": [12, 8], \"kinds\": [\"empty\", \"floor\", \"wall\"], " + room
                + "\"nodes\": [{\"id\": \"walls\", \"type\": \"fill\", \"kind\": \"wall\"},"
                + "{\"id\": \"hall\", \"type\": \"rect\", \"in\": \"walls\", \"x\": 0, \"y\": 3, \"w\": 12, \"h\": 3, "
                + "\"kind\": \"floor\"}," + extraNodes
                + "{\"id\": \"doors\", \"type\": \"connectors\", \"in\": \"" + (extraNodes.isEmpty() ? "hall" : "mark")
                + "\"" + connectors + "},"
                + "{\"id\": \"out\", \"type\": \"output\", \"in\": \"doors\"}]}";
    }

    private static LevelGenerator generator(String id, String json) {
        ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
        assets.put(id, json);
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        return new LevelGenerator(assets, steps);
    }

    private static List<PlacedObjects.PlacedObject> connectors(GeneratedLevel level) {
        List<PlacedObjects.PlacedObject> out = new ArrayList<>();
        for (PlacedObjects.PlacedObject o : level.objects().all()) {
            if (ConnectorsStep.LAYER.equals(o.layer)) {
                out.add(o);
            }
        }
        return out;
    }

    @Test
    void openingsOnTheEdgesBecomeConnectors() {
        GeneratedLevel level = generator("g", graph(", \"width\": [2, 2], \"sides\": [\"left\", \"right\", \"up\"]",
                "", "\"room\": {\"tags\": [\"hall\", \"wide\"], \"weight\": 2, \"max\": 3}, ")).generate("g", 1, null);
        List<PlacedObjects.PlacedObject> doors = connectors(level);
        assertThat(doors).hasSize(2);   // no opening up: the top row is wall
        PlacedObjects.PlacedObject left = doors.get(0);
        assertThat(left.properties.get("side")).isEqualTo("left");
        assertThat(left.x).isEqualTo(0f);
        assertThat(left.y).as("the 3-cell opening cut to 2, centred").isEqualTo(3f);
        assertThat(left.width).isEqualTo(1f);
        assertThat(left.height).isEqualTo(2f);
        assertThat(doors.get(1).properties.get("side")).isEqualTo("right");
        assertThat(doors.get(1).x).isEqualTo(11f);

        TiledMap map = MapBuilder.build(12, 8, 16, level.layers(), level.objects(), null);
        List<String> problems = new ArrayList<>();
        Room room = Room.fromMap(map, "baked", problems);
        assertThat(problems).isEmpty();
        assertThat(room.connectors()).hasSize(2);
        assertThat(room.opens(Room.Side.LEFT)).isTrue();
        assertThat(room.opens(Room.Side.RIGHT)).isTrue();
        assertThat(room.connectors().get(0).width).isEqualTo(2);
        assertThat(room.connectors().get(0).y).isEqualTo(3);

        String tmx = LevelExport.tmx(level, List.of(), null, generator("g", graph("", "", "\"room\": "
                + "{\"tags\": [\"hall\", \"wide\"], \"weight\": 2, \"max\": 3}, ")).graph("g").room());
        assertThat(tmx).contains("<property name=\"tags\" value=\"hall,wide\"/>",
                "<property name=\"weight\" value=\"2\"/>", "<property name=\"max\" value=\"3\"/>",
                "type=\"connector\" x=\"0\" y=\"48\" width=\"16\" height=\"32\"");
    }

    @Test
    void doorMarksPlaceTheirSidesConnectors() {
        String mark = "{\"id\": \"mark\", \"type\": \"mark\", \"in\": \"hall\", \"name\": \"door_up_a\", \"x\": 5, "
                + "\"y\": 7},";
        GeneratedLevel level = generator("g", graph(", \"width\": [3, 4], \"sides\": [\"up\"]", mark, ""))
                .generate("g", 1, null);
        List<PlacedObjects.PlacedObject> doors = connectors(level);
        assertThat(doors).hasSize(1);
        assertThat(doors.get(0).x).isEqualTo(5f);
        assertThat(doors.get(0).y).isEqualTo(7f);
        assertThat(doors.get(0).width).isEqualTo(3f);
        assertThat(doors.get(0).height).isEqualTo(1f);
    }

    @Test
    void noOpeningFailsAndBadParametersAreProblems() {
        assertThatThrownBy(() -> generator("g", graph(", \"sides\": [\"up\", \"down\"]", "", ""))
                .generate("g", 1, null)).isInstanceOf(LevelGenerationException.class)
                .hasMessageContaining("no opening");
        assertThatThrownBy(() -> generator("g", graph(", \"sides\": [\"north\"], \"floor\": \"lava\"", "", ""))
                .graph("g")).isInstanceOf(ProcgenDataException.class)
                .hasMessageContaining("north").hasMessageContaining("lava");
        assertThatThrownBy(() -> generator("g", graph("", "", "\"room\": {\"colour\": 1}, ")).graph("g"))
                .isInstanceOf(ProcgenDataException.class).hasMessageContaining("colour");
        assertThat(generator("g", graph("", "", "")).graph("g").room()).isEqualTo(Map.of());
    }
}
