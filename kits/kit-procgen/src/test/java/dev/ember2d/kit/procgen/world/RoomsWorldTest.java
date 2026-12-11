package dev.ember2d.kit.procgen.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.check.WalkReachability;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.WorldExit;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The {@code rooms_world} generator's layout invariants and locks (F-080, I-1481). */
class RoomsWorldTest {

    static final AbilityProfiles WALK = AbilityProfiles.of(new WalkReachability("wall"));

    static RoomsWorld.Params params() {
        return RoomsWorld.Params.fromJson(new JsonReader().parse("""
                {"cells": [8, 6], "length": 9, "branches": 4, "loops": 2,
                 "locks": ["ability:double_jump", "key:red", "ability:dash"],
                 "pickups": {"key:red": "key_red", "ability:dash": "orb"}}"""));
    }

    @Test
    void roomsAreOnTheGridWithoutOverlapAndJoinedWhereTheyTouch() {
        RoomsWorld.Params p = params();
        for (long seed = 1; seed <= 100; seed++) {
            GeneratedWorld w = RoomsWorld.generate(p, seed, WALK);
            List<RoomsWorld.PlannedRoom> rooms = w.rooms();
            assertThat(rooms.size()).isBetween(p.length, p.length + p.branches);
            boolean[] used = new boolean[p.width * p.height];
            for (RoomsWorld.PlannedRoom r : rooms) {
                assertThat(r.sw).isBetween(1, p.maxRoomWidth);
                assertThat(r.sh).isBetween(1, p.maxRoomHeight);
                for (int y = r.gy; y < r.gy + r.sh; y++) {
                    for (int x = r.gx; x < r.gx + r.sw; x++) {
                        assertThat(used[y * p.width + x]).as("seed " + seed + ": overlap at " + x + "," + y).isFalse();
                        used[y * p.width + x] = true;
                    }
                }
                assertThat(r.grid.width()).isEqualTo(r.sw * p.screenWidth);
                assertThat(r.grid.height()).isEqualTo(r.sh * p.screenHeight);
            }
            assertThat(rooms.stream().filter(RoomsWorld.PlannedRoom::onPath).count()).isEqualTo(p.length);
            MapWorld world = w.world();
            for (RoomsWorld.Connection c : w.connections()) {
                assertThat(world.neighbours(world.room(rooms.get(c.a()).name)))
                        .as("joined rooms touch").contains(world.room(rooms.get(c.b()).name));
            }
            // locks on the main path, in order, each item in a room of the zone before it
            List<RoomsWorld.Connection> locked = w.connections().stream().filter(c -> c.lock() != null).toList();
            assertThat(locked).extracting(RoomsWorld.Connection::lock).containsExactlyElementsOf(p.locks);
            for (int k = 0; k < p.locks.size(); k++) {
                String lock = p.locks.get(k);
                RoomsWorld.Connection c = locked.get(k);
                assertThat(rooms.get(c.a()).onPath() && rooms.get(c.b()).onPath()).isTrue();
                assertThat(rooms.get(c.b()).pathIndex).isEqualTo(rooms.get(c.a()).pathIndex + 1);
                RoomsWorld.PlannedRoom home = rooms.stream().filter(r -> r.items.contains(lock)).findFirst()
                        .orElseThrow();
                assertThat(home.zone).isEqualTo(k);
            }
            // loops join rooms of the same zone only
            for (RoomsWorld.Connection c : w.connections()) {
                assertThat(rooms.get(c.a()).zone == rooms.get(c.b()).zone || c.lock() != null).isTrue();
            }
            ProgressionCheck.Result r = w.progression();
            assertThat(r.clean()).isTrue();
            assertThat(r.order().get(0)).isEqualTo("room " + w.startRoom());
        }
    }

    @Test
    void theSameSeedGivesTheSameWorld() {
        GeneratedWorld a = RoomsWorld.generate(params(), 42L, WALK);
        GeneratedWorld b = RoomsWorld.generate(params(), 42L, WALK);
        assertThat(a.checksum()).isEqualTo(b.checksum());
        assertThat(a.progression().order()).isEqualTo(b.progression().order());
        assertThat(RoomsWorld.generate(params(), 43L, WALK).checksum()).isNotEqualTo(a.checksum());
    }

    @Test
    void objectsAreTheStartTheGatesThePickupsAndTheGoal() {
        GeneratedWorld w = RoomsWorld.generate(params(), 7L, WALK);
        List<RoomObject> start = w.objects(w.world().room(w.startRoom()));
        assertThat(start).anyMatch(o -> "start".equals(o.name()));
        long gates = w.rooms().stream().flatMap(r -> w.objects(w.world().room(r.name)).stream())
                .filter(o -> o.property("requires") != null).count();
        assertThat(gates).isEqualTo(3);
        assertThat(w.rooms().stream().flatMap(r -> w.objects(w.world().room(r.name)).stream())
                .filter(o -> "key:red".equals(o.property("grants")))).singleElement()
                .satisfies(o -> assertThat(o.property("type")).isEqualTo("key_red"));
        assertThat(w.objects(w.world().room(w.goalRoom()))).anyMatch(o -> "goal".equals(o.name()));
        // the order of discovery takes each item before its lock opens
        List<String> order = w.progression().order();
        for (String lock : params().locks) {
            assertThat(order.indexOf(order.stream().filter(s -> s.startsWith("take " + lock)).findFirst()
                    .orElseThrow())).isLessThan(order.indexOf(order.stream().filter(s -> s.startsWith("open " + lock))
                    .findFirst().orElseThrow()));
        }
    }

    @Test
    void worldsInPixelsAndTheWorldFileExport() {
        GeneratedWorld w = RoomsWorld.generate(params(), 3L, WALK);
        MapWorld game = w.world(16f);
        assertThat(game.rooms()).hasSize(w.rooms().size());
        assertThat(game.room(w.startRoom()).width()).isEqualTo(20f);   // one screen of 20 cells, 16 px each
        String text = WorldExport.world(game.rooms());
        var json = new JsonReader().parse(text);
        assertThat(json.getString("type")).isEqualTo("world");
        assertThat(json.get("maps").size).isEqualTo(w.rooms().size());
        var first = json.get("maps").child;
        assertThat(first.getString("fileName")).isEqualTo(w.rooms().get(0).name + ".tmx");
        assertThat(first.getInt("width")).isEqualTo(w.rooms().get(0).sw * 20 * 16);
        // read back as a world built from the same numbers: the same neighbours
        MapWorld.Builder b = MapWorld.builder(16f);
        for (var m = json.get("maps").child; m != null; m = m.next) {
            String name = m.getString("fileName").replace(".tmx", "");
            b.room(name, "gen." + name, m.getInt("x"), m.getInt("y"), m.getInt("width"), m.getInt("height"));
        }
        MapWorld back = b.build();
        for (var r : game.rooms()) {
            assertThat(back.neighbours(back.room(r.name()))).extracting(dev.ember2d.tilemap.WorldRoom::name)
                    .containsExactlyElementsOf(game.neighbours(r).stream().map(dev.ember2d.tilemap.WorldRoom::name)
                            .toList());
        }
    }

    @Test
    void badParametersAndImpossibleLayouts() {
        RoomsWorld.Params p = params();
        p.locks = List.of("key:");
        assertThatThrownBy(() -> RoomsWorld.generate(p, 1L, WALK)).isInstanceOf(ProcgenDataException.class)
                .hasMessageContaining("\"key:\" is not key:<name>");
        RoomsWorld.Params big = params();
        big.width = 2;
        big.height = 2;
        assertThatThrownBy(() -> RoomsWorld.generate(big, 1L, WALK)).isInstanceOf(ProcgenDataException.class)
                .hasMessageContaining("above the world's screens");
        RoomsWorld.Params tight = params();   // one row of screens: the path cannot turn, and starts anywhere
        tight.width = 9;
        tight.height = 1;
        tight.length = 9;
        tight.branches = 0;
        tight.loops = 0;
        tight.locks = List.of();
        tight.attempts = 3;
        assertThatThrownBy(() -> RoomsWorld.generate(tight, 1L, WALK)).isInstanceOf(LevelGenerationException.class);
        assertThat(WorldExit.Side.values()).hasSize(4);
    }
}
