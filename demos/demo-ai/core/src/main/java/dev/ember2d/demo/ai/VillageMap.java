package dev.ember2d.demo.ai;

import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.assets.Assets;
import dev.ember2d.collision.Collision;
import dev.ember2d.collision.CollisionSystem;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Time;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.input.Input;
import dev.ember2d.kit.ai.AiLibrary;
import dev.ember2d.kit.ai.ThinkSystem;
import dev.ember2d.kit.ai.schedule.ScheduleSystem;
import dev.ember2d.kit.ai.tree.BehaviourSystem;
import dev.ember2d.kit.ai.tree.TreeLibrary;
import dev.ember2d.kit.topdown.TopDownSystem;
import dev.ember2d.kit.topdown.ai.AiSystem;
import dev.ember2d.kit.topdown.ai.PathPlanner;
import dev.ember2d.kit.topdown.tactics.TopDownMover;
import java.util.Objects;

/**
 * One village map with its residents walking their day, without drawing (F-038, I-1070), shared by
 * {@link VillageScene} and the headless tests: thinking at the villagers' rate, the schedule, behaviour trees, path
 * steering, movement and collision. {@link #arrivals} spawns the residents due on the map.
 */
final class VillageMap {

    final World world;
    final String mapId;
    final Village village;
    final PrefabLibrary prefabs;
    final ScheduleSystem schedule;
    final ThinkSystem think;

    VillageMap(World world, String mapId, Village village, Assets assets, PrefabLibrary prefabs, EventBus events,
            Time time, TileGrid grid, Input input) {
        this.world = Objects.requireNonNull(world, "world");
        this.mapId = Objects.requireNonNull(mapId, "mapId");
        this.village = Objects.requireNonNull(village, "village");
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        Collision collision = new Collision(world, events);
        collision.addTileGrid(grid, 0);
        TopDownMover mover = new TopDownMover(world);
        AiLibrary layouts = new AiLibrary(assets);
        think = new ThinkSystem(world, layouts, time, events);
        schedule = new ScheduleSystem(world, village.routines, village.places, village.day, events);
        schedule.setMover(mover);
        schedule.setMap(mapId);
        schedule.setResidents(village.residents);
        think.addThinker(schedule);
        BehaviourSystem behaviours = new BehaviourSystem(world, new TreeLibrary(assets, village.actions), layouts,
                time, events);
        behaviours.setMover(mover);
        world.addSystem(think);
        world.addSystem(schedule);
        world.addSystem(behaviours);
        world.addSystem(new AiSystem(world, new PathPlanner(grid)));
        world.addSystem(new TopDownSystem(world, collision, input, events));
        world.addSystem(new CollisionSystem(world, collision));
    }

    /** Spawns the residents who are on this map now and not here yet (on entering, and now and then after). */
    IntArray arrivals() {
        return village.residents.spawnFor(mapId, world, prefabs);
    }

    /** The map goes away: its residents go back to being simulated. */
    void leave() {
        village.residents.leaveMap();
    }
}
