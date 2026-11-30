package dev.ember2d.demo.ai;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.kit.topdown.TopDownBody;
import dev.ember2d.kit.topdown.ai.Steering;
import dev.ember2d.kit.topdown.shooter.Aim;
import dev.ember2d.kit.topdown.shooter.Weapon;
import dev.ember2d.kit.topdown.tactics.TopDownMover;

/**
 * "Watch" mode of the squad room: the player plays itself, so the soldiers can be watched without playing. It walks a
 * loop through the room and fires short bursts at the nearest soldier it can see; the soldiers do not know the
 * difference. Off, the controls go back to the keyboard, mouse or touch sticks.
 */
final class Autopilot {

    private static final float[] ROUTE = {20.5f, 8.5f, 15.5f, 11.5f, 9.5f, 12.5f, 15.5f, 5.5f, 21.5f, 4.5f};
    private static final float RANGE = 11f;

    private final World world;
    private final SquadRoom room;
    private final int player;
    private final TopDownMover mover;
    private final Family soldiers;
    private final Vector2 at = new Vector2();
    private boolean on;
    private int next;
    private float clock;
    private boolean mouse;

    Autopilot(World world, SquadRoom room, int player) {
        this.world = world;
        this.room = room;
        this.player = player;
        mover = new TopDownMover(world);
        soldiers = world.family(Brain.class);
    }

    boolean isOn() {
        return on;
    }

    void set(boolean on) {
        if (this.on == on) {
            return;
        }
        this.on = on;
        Weapon w = world.get(player, Weapon.class);
        Aim aim = world.get(player, Aim.class);
        if (on) {
            if (!world.has(player, Steering.class)) {
                world.add(player, new Steering()).mode = Steering.Mode.NONE;
            }
            mouse = aim.mouse;
            aim.mouse = false;
            w.fireAction = "";
        } else {
            mover.stop(player);
            w.trigger = false;
            w.fireAction = "fire";
            aim.mouse = mouse;
            world.get(player, TopDownBody.class).useInput = true;
        }
    }

    void update(float delta) {
        if (!on || !world.isAlive(player)) {
            return;
        }
        clock += delta;
        at.set(SquadRoom.position(world, player));
        int target = nearestVisible();
        Weapon w = world.get(player, Weapon.class);
        if (target != World.NONE) {
            mover.stop(player);
            world.get(player, TopDownBody.class).useInput = false;
            Vector2 t = SquadRoom.position(world, target);
            Aim aim = world.get(player, Aim.class);
            float dx = t.x - at.x;
            float dy = t.y + 0.45f - at.y;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            aim.aimX = dx / len;
            aim.aimY = dy / len;
            aim.angle = (float) Math.toDegrees(Math.atan2(aim.aimY, aim.aimX));
            aim.aimed = true;
            w.trigger = clock % 1.4f < 0.6f;   // bursts
            return;
        }
        w.trigger = false;
        if (mover.arrived(player) || world.get(player, Steering.class).mode == Steering.Mode.NONE) {
            if (mover.arrived(player)) {
                next = (next + 1) % (ROUTE.length / 2);
            }
            mover.moveTo(player, ROUTE[next * 2], ROUTE[next * 2 + 1], 0.45f);
        }
    }

    private int nearestVisible() {
        IntArray list = soldiers.entities();
        int best = World.NONE;
        float bestD = RANGE;
        for (int i = 0; i < list.size; i++) {
            Vector2 p = SquadRoom.position(world, list.get(i));
            float d = p.dst(at);
            if (d < bestD && room.cover.clear(at.x, at.y, p.x, p.y)) {
                best = list.get(i);
                bestD = d;
            }
        }
        return best;
    }
}
