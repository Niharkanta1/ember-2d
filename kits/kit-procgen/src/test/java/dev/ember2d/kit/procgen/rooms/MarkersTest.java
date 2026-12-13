package dev.ember2d.kit.procgen.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.MapBuilder;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * F-077 (I-1450): objects on a room's {@code markers} layer (a name is enough) go to the level's markers with their
 * properties, world positions and the room's map ID; {@code place} with {@code marker:} uses only those cells.
 */
class MarkersTest {

    /** A cross room with two {@code enemy_spot} markers (named only) and a typed {@code poi}. */
    static TiledMap markedRoom(String tags) {
        TiledMap map = RoomsTest.room(tags, RoomsTest.CROSS, RoomsTest.DOORS);
        MapLayer markers = new MapLayer();
        markers.setName("markers");
        markers.getProperties().put("spawn", false);
        markers.getObjects().add(marker("enemy_spot", null, 1, 1));
        markers.getObjects().add(marker("enemy_spot", null, 5, 5));
        MapObject poi = marker("boss_cam", "poi", 3, 3);
        poi.getProperties().put("zoom", 1.5f);
        markers.getObjects().add(poi);
        map.getLayers().add(markers);
        return map;
    }

    static MapObject marker(String name, String type, int x, int y) {
        MapObject o = new MapObject();
        o.setName(name);
        if (type != null) {
            o.getProperties().put("type", type);
        }
        o.getProperties().put("x", x * 16f + 8f);
        o.getProperties().put("y", y * 16f + 8f);
        return o;
    }

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final LevelGenerator generator;

    MarkersTest() {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        generator = new LevelGenerator(assets, steps);
        assets.objects.put("room.start", markedRoom("start"));
        assets.objects.put("room.exit", markedRoom("exit"));
        assets.objects.put("room.cross", markedRoom(""));
        assets.put("rooms/marked", """
                {"version": 1, "rooms": [{"map": "room.start", "max": 1}, {"map": "room.exit", "max": 1},
                  {"map": "room.cross"}]}
                """);
        assets.put("levelgen/marked", """
                {"version": 1, "size": [70, 50], "kinds": ["empty", "floor", "wall"], "attempts": 30,
                 "steps": [{"step": "fill", "kind": "empty"},
                           {"step": "rooms_graph", "rooms": "rooms/marked", "count": 4, "branches": 1,
                            "corridor": [1, 3]},
                           {"step": "place", "rules": [{"prefab": "slime", "count": [2, 4], "at": "marker:enemy_spot",
                                                        "required": true}]}]}
                """);
    }

    @Test
    void markersKeepTheirNamesPropertiesAndRooms() {
        GeneratedLevel level = generator.generate("levelgen/marked", 5, null);
        RoomGraph graph = level.shared("rooms");
        List<PlacedObjects.PlacedObject> markers = level.markers();
        assertThat(markers).hasSize(graph.nodes().size() * 3);
        assertThat(markers).allMatch(m -> MapBuilder.MARKERS.equals(m.layer));
        for (RoomGraph.Node n : graph.nodes()) {
            List<PlacedObjects.PlacedObject> mine = markers.stream()
                    .filter(m -> n.room.id().equals(m.properties.get("room")) && n.contains((int) m.x, (int) m.y))
                    .toList();
            assertThat(mine).extracting(m -> m.type + "@" + (m.x - n.x) + "," + (m.y - n.y))
                    .contains("enemy_spot@1.5,1.5", "enemy_spot@5.5,5.5", "poi@3.5,3.5");
        }
        PlacedObjects.PlacedObject poi = markers.stream().filter(m -> "poi".equals(m.type)).findFirst().orElseThrow();
        assertThat(poi.name).isEqualTo("boss_cam");
        assertThat(poi.properties.get("zoom")).isEqualTo(1.5f);
    }

    @Test
    void placeWithMarkerUsesOnlyThoseCells() {
        for (long seed = 0; seed < 20; seed++) {
            GeneratedLevel level = generator.generate("levelgen/marked", seed, null);
            Set<String> spots = new HashSet<>();
            for (PlacedObjects.PlacedObject m : level.markers()) {
                if ("enemy_spot".equals(m.type)) {
                    spots.add((int) m.x + "," + (int) m.y);
                }
            }
            List<PlacedObjects.PlacedObject> slimes = new java.util.ArrayList<>();
            for (PlacedObjects.PlacedObject o : level.objects().all()) {
                if ("slime".equals(o.type)) {
                    slimes.add(o);
                }
            }
            assertThat(slimes.size()).as("seed " + seed).isBetween(2, 4);
            Set<String> cells = new HashSet<>();
            for (PlacedObjects.PlacedObject s : slimes) {
                String cell = (int) s.x + "," + (int) s.y;
                assertThat(spots).contains(cell);
                assertThat(cells.add(cell)).as("one per cell").isTrue();
            }
        }
    }

    @Test
    void aBadMarkerRuleIsAProblem() {
        assets.put("levelgen/bad", """
                {"version": 1, "size": [70, 50], "kinds": ["empty", "floor", "wall"],
                 "steps": [{"step": "place", "rules": [{"prefab": "slime", "count": 1, "at": "marker:"}]}]}
                """);
        ProcgenDataException e = org.assertj.core.api.Assertions.catchThrowableOfType(ProcgenDataException.class,
                () -> generator.generate("levelgen/bad", 1, null));
        assertThat(e.problems()).anyMatch(p -> p.contains("any, ground, ceiling, dead_end or marker:<name>"));
    }
}
