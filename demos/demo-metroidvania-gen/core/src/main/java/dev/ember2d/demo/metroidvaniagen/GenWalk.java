package dev.ember2d.demo.metroidvaniagen;

import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.common.world.Gates;
import dev.ember2d.kit.common.world.RoomRunner;
import dev.ember2d.kit.procgen.world.GeneratedWorld;
import dev.ember2d.kit.procgen.world.RoomObject;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.List;

/**
 * The scripted run (emulator and headless runs): in the order of discovery the progression check found, the hero is
 * put on each pickup (entering its room through the {@link RoomRunner} as a cut), the runner's gating takes it, and
 * the run ends on the goal. It checks the run-time side of the check: every pickup is where the check took it and
 * grants what it said.
 */
final class GenWalk {

    /** Stand at (x, y) in a room; {@code grants} must be held afterwards (null for the goal). */
    record Step(String room, float x, float y, String grants) {
    }

    private static final int TIMEOUT_FRAMES = 120;

    private final List<Step> steps;
    private int index;
    private int waited;
    private boolean placed;

    GenWalk(GeneratedWorld world) {
        steps = route(world);
    }

    /** The pickups in the check's order, then the goal. */
    static List<Step> route(GeneratedWorld world) {
        List<Step> out = new ArrayList<>();
        for (String o : world.progression().order()) {
            if (!o.startsWith("take ")) {
                continue;
            }
            int in = o.lastIndexOf(" in ");
            String grants = o.substring(5, in);
            String room = o.substring(in + 4);
            WorldRoom r = world.world().room(room);
            for (RoomObject obj : world.objects(r)) {
                if (grants.equals(obj.property("grants"))) {
                    out.add(new Step(room, obj.x(), (float) Math.floor(obj.y()), grants));
                }
            }
        }
        String goal = world.goalRoom();
        for (RoomObject obj : world.objects(world.world().room(goal))) {
            if ("goal".equals(obj.name())) {
                out.add(new Step(goal, obj.x(), (float) Math.floor(obj.y()), null));
            }
        }
        return out;
    }

    List<Step> steps() {
        return steps;
    }

    /** The step being walked (or the last one when done). */
    Step step() {
        return steps.get(Math.min(index, steps.size() - 1));
    }

    /** Moves one frame; true once the hero stands on the goal. */
    boolean update(RoomRunner rooms, Gates gates, World world, int hero) {
        if (done() || rooms.busy()) {
            return done();
        }
        Step step = steps.get(index);
        if (!placed) {
            if (rooms.room() != null && rooms.room().name().equals(step.room())) {
                world.get(hero, Transform.class).teleport(step.x(), step.y());
            } else {
                rooms.enter(step.room(), step.x(), step.y());
            }
            placed = true;
            waited = 0;
            return false;
        }
        if (step.grants() == null || gates.open(step.grants())) {
            index++;
            placed = false;
            return done();
        }
        if (++waited > TIMEOUT_FRAMES) {
            throw new IllegalStateException("walk: " + step.grants() + " not granted in " + step.room() + " at "
                    + step.x() + ", " + step.y());
        }
        return false;
    }

    boolean done() {
        return index >= steps.size();
    }
}
