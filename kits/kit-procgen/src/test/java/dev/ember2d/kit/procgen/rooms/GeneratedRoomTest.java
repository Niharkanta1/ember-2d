package dev.ember2d.kit.procgen.rooms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * F-077 (I-1450): room set entries {@code {"graph": ..., "count": n}} (and the same objects in a stitcher's
 * {@code rooms} list) add rooms generated per level by a room graph that ends with {@code connectors}: the same seed
 * gives the same rooms, each has connectors, their IDs are {@code gen:<graph>/<k>}; a graph without connectors is a
 * data error naming the graph.
 */
class GeneratedRoomTest {

    /** A 7 x 7 room: walls round a floor whose cross reaches the four edges; a pillar inside. */
    static final String CAVE_ROOM = """
            {"version": 1, "size": [7, 7], "kinds": ["empty", "floor", "wall"], "room": {"tags": ["cave"]},
             "nodes": [{"id": "walls", "type": "fill", "kind": "wall"},
                       {"id": "inside", "type": "rect", "in": "walls", "x": 1, "y": 1, "w": 5, "h": 5, "kind": "floor"},
                       {"id": "across", "type": "rect", "in": "inside", "x": 0, "y": 3, "w": 7, "h": 1,
                        "kind": "floor"},
                       {"id": "down", "type": "rect", "in": "across", "x": 3, "y": 0, "w": 1, "h": 7, "kind": "floor"},
                       {"id": "pillar", "type": "rect", "in": "down", "x": 1, "y": 1, "w": 1, "h": 1, "kind": "wall"},
                       {"id": "doors", "type": "connectors", "in": "pillar", "width": 1},
                       {"id": "out", "type": "output", "in": "doors"}]}
            """;

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final StepRegistry steps = new StepRegistry();

    GeneratedRoomTest() {
        ProcgenKit.register(steps);
        assets.objects.put("room.start", RoomsTest.room("start", RoomsTest.CROSS, RoomsTest.DOORS));
        assets.objects.put("room.exit", RoomsTest.room("exit", RoomsTest.CROSS, RoomsTest.DOORS));
        assets.put("levelgen/cave_room", CAVE_ROOM);
        assets.put("rooms/caves", """
                {"version": 1, "rooms": [{"map": "room.start", "max": 1}, {"map": "room.exit", "max": 1},
                  {"graph": "levelgen/cave_room", "count": 2, "tags": []}]}
                """);
        assets.put("rooms/ends", """
                {"version": 1, "rooms": [{"map": "room.start", "max": 1}, {"map": "room.exit", "max": 1}]}
                """);
        assets.put("levelgen/caves", pipeline("\"rooms/caves\""));
        assets.put("levelgen/listed", pipeline("[\"rooms/ends\", {\"graph\": \"levelgen/cave_room\", \"count\": 2, "
                + "\"tags\": []}]"));
    }

    static String pipeline(String rooms) {
        return "{\"version\": 1, \"size\": [60, 40], \"kinds\": [\"empty\", \"floor\", \"wall\"], \"attempts\": 30, "
                + "\"steps\": [{\"step\": \"fill\", \"kind\": \"empty\"}, {\"step\": \"rooms_graph\", \"rooms\": "
                + rooms + ", \"count\": 4, \"branches\": 0, \"corridor\": [1, 2]}]}";
    }

    @Test
    void generatedRoomsJoinThePathWithStableIdsAndConnectors() {
        for (String id : List.of("levelgen/caves", "levelgen/listed")) {
            for (long seed = 0; seed < 10; seed++) {
                GeneratedLevel level = new LevelGenerator(assets, steps).generate(id, seed, null);
                RoomGraph graph = level.shared("rooms");
                List<String> middle = new ArrayList<>();
                for (RoomGraph.Node n : graph.nodes()) {
                    if (n != graph.start() && n != graph.exit()) {
                        middle.add(n.room.id());
                        assertThat(n.room.connectors().size).as("one per edge").isEqualTo(4);
                        assertThat(n.room.hasTag("cave")).as("the entry's empty tags replace the header's")
                                .isFalse();
                    }
                }
                assertThat(middle).hasSize(2).allMatch(r -> r.matches("gen:levelgen/cave_room/[01]"));
                GeneratedLevel again = new LevelGenerator(assets, steps).generate(id, seed, null);
                assertThat(again.checksum()).as(id + " seed " + seed).isEqualTo(level.checksum());
            }
        }
    }

    @Test
    void theRoomSetListsTheGeneratedEntry() {
        RoomSet set = RoomSet.load(assets, "rooms/caves");
        assertThat(set.rooms()).hasSize(2);
        assertThat(set.generated()).singleElement().satisfies(g -> {
            assertThat(g.graph()).isEqualTo("levelgen/cave_room");
            assertThat(g.count()).isEqualTo(2);
            assertThat(g.tags()).isEmpty();
            assertThat(g.weight()).isNull();
        });
        assets.put("rooms/bad", "{\"version\": 1, \"rooms\": [{\"graph\": \"levelgen/none\"}, "
                + "{\"graph\": \"levelgen/cave_room\", \"count\": 0}]}");
        ProcgenDataException e = org.assertj.core.api.Assertions.catchThrowableOfType(ProcgenDataException.class,
                () -> RoomSet.load(assets, "rooms/bad"));
        assertThat(e.problems()).contains("rooms[0].graph: no graph asset \"levelgen/none\"",
                "rooms[1].count: 1 to 64 rooms per level");
    }

    @Test
    void aRoomGraphWithoutConnectorsIsADataErrorNamingIt() {
        assets.put("levelgen/cave_room", CAVE_ROOM.replace("{\"id\": \"doors\", \"type\": \"connectors\", "
                + "\"in\": \"pillar\", \"width\": 1},", "").replace("\"in\": \"doors\"}", "\"in\": \"pillar\"}"));
        Throwable e = catchThrowable(() -> new LevelGenerator(assets, steps).generate("levelgen/caves", 1, null));
        assertThat(TerrainStitchTest.messages(e)).contains("levelgen/cave_room.json")
                .contains("gen:levelgen/cave_room/0: no connectors");
    }
}
