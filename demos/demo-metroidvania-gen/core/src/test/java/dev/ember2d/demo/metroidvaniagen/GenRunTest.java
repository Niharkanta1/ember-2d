package dev.ember2d.demo.metroidvaniagen;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.collision.Collision;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.kit.common.world.ExitBlocked;
import dev.ember2d.kit.common.world.Gates;
import dev.ember2d.kit.common.world.Granted;
import dev.ember2d.kit.common.world.RoomListener;
import dev.ember2d.kit.common.world.RoomRunner;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.kit.procgen.world.GeneratedWorld;
import dev.ember2d.kit.procgen.world.RoomsWorld;
import dev.ember2d.save.WorldFlags;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldExit;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A generated world in the room runner, headless: the maps built from the grids collide as the check saw them, the
 * scripted run takes every pickup where the check took it, and a locked edge holds the hero back (F-080 criteria 3, 4).
 */
class GenRunTest {

    static final float DT = 1f / 60f;
    static final float PPU = 16f;

    final GeneratedWorld generated = GenWorlds.generate(GenWorlds.FIRST_SEED);
    final MapWorld map = generated.world(PPU);
    final TiledMap tiles = HeadlessAssets.map("maps/gen_tiles.tmx");
    final Map<String, TileMap> built = new HashMap<>();
    final World world = new World(false);
    final DefaultEventBus bus = new DefaultEventBus(false);
    final Collision collision = new Collision(world, bus);
    final TimeState time = new TimeState(DT);
    final Gates gates = new Gates(new WorldFlags(null));
    final List<String> log = new ArrayList<>();
    final int hero = world.create();
    final RoomRunner runner;

    GenRunTest() {
        world.add(hero, Transform.class);
        runner = new RoomRunner(HeadlessAssets.create(), time, world, collision, map, hero, new RoomListener() {
            @Override
            public void roomEntered(WorldRoom room, TileMap m) {
                log.add("enter " + room.name());
            }

            @Override
            public void exitBlocked(ExitBlocked blocked) {
                log.add("blocked " + blocked.room() + " " + blocked.missing());
            }

            @Override
            public void granted(Granted granted) {
                log.add("granted " + granted.grants() + " " + granted.room());
            }
        }).maps(this::roomMap).spawner((w, m) -> new IntArray()).manageGroups(false).gates(gates);
    }

    TileMap roomMap(WorldRoom room) {
        return built.computeIfAbsent(room.name(), n -> TileMap.of(generated.tiledMap(n, tiles, GenWorlds.WALL_TILE,
                GenWorlds.PLATFORM_TILE), "gen." + n, PPU));
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            runner.update(DT);
        }
    }

    @Test
    void roomMapsCollideAsTheCheckSawThem() {
        for (RoomsWorld.PlannedRoom r : generated.rooms()) {
            TileGrid grid = roomMap(map.room(r.name)).collision();
            IntGrid kinds = r.grid;
            for (int y = 0; y < kinds.height(); y++) {
                for (int x = 0; x < kinds.width(); x++) {
                    int k = kinds.get(x, y);
                    assertThat(grid.solid(x, y)).as(r.name + " " + x + "," + y).isEqualTo(k == 1);
                    assertThat(grid.oneWay(x, y)).as(r.name + " " + x + "," + y).isEqualTo(k == 2);
                }
            }
        }
    }

    @Test
    void theScriptedRunTakesEveryPickupInOrderAndEndsOnTheGoal() {
        GenWalk walk = new GenWalk(generated);
        runner.enter(generated.startRoom(), 10.5f, 3f);
        frames(1);
        int guard = 0;
        while (!walk.done() && guard++ < 2000) {
            walk.update(runner, gates, world, hero);
            frames(1);
        }
        assertThat(walk.done()).isTrue();
        List<String> grants = log.stream().filter(l -> l.startsWith("granted ")).toList();
        List<String> expected = walk.steps().stream().filter(s -> s.grants() != null)
                .map(s -> "granted " + s.grants() + " " + s.room()).toList();
        assertThat(grants).containsExactlyElementsOf(expected);
        assertThat(gates.open(GenWorlds.DOUBLE_JUMP)).isTrue();
        assertThat(gates.open(GenWorlds.DASH)).isTrue();
        assertThat(gates.keys(GenWorlds.RED_KEY)).as(log.toString()).isEqualTo(1);
        assertThat(runner.room().name()).isEqualTo(generated.goalRoom());
    }

    @Test
    void eachLockedEdgeHoldsTheHeroUntilItsItemIsHeld() {
        for (RoomsWorld.Connection c : generated.connections()) {
            if (c.lock() == null) {
                continue;
            }
            RoomsWorld.PlannedRoom a = generated.rooms().get(c.a());
            WorldRoom room = map.room(a.name);
            float x;
            float y;
            int along = c.along(a);
            float sw = generated.params().screenWidth;
            float sh = generated.params().screenHeight;
            switch (c.side()) {
                case RIGHT -> {
                    x = room.width() + 0.2f;
                    y = along * sh + 6f;
                }
                case LEFT -> {
                    x = -0.2f;
                    y = along * sh + 6f;
                }
                case UP -> {
                    x = along * sw + sw / 2f + 0.5f;
                    y = room.height() + 0.2f;
                }
                default -> {
                    x = along * sw + sw / 2f + 0.5f;
                    y = -0.2f;
                }
            }
            log.clear();
            runner.enter(a.name, 2f, 3f);
            frames(2);
            world.get(hero, Transform.class).teleport(x, y);
            frames(2);
            String behind = generated.rooms().get(c.b()).name;
            assertThat(log).as(c.toString()).contains("blocked " + behind + " [" + c.lock() + "]");
            assertThat(runner.room().name()).isEqualTo(a.name);
            assertThat(c.side()).isIn((Object[]) WorldExit.Side.values());
        }
    }
}
