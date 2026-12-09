package dev.ember2d.demo.mapworld;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.common.world.RoomRunner;
import java.util.List;

/**
 * The scripted walk (emulator and headless runs): the hero is moved straight to each point of a route through all six
 * rooms, ignoring physics; room changes happen through the {@link RoomRunner} as in play (edges scroll, doors fade).
 */
final class Walk {

    /** Walk to (x, y) in a room's local coordinates; a target past an edge leads into the neighbour. */
    record Step(String room, float x, float y, boolean door) {
    }

    static final List<Step> ROUTE = List.of(
            new Step("hall", 4f, 1f, true),        // the door to the crypt
            new Step("crypt", 21f, 1f, false),     // out of the right edge into the vault
            new Step("vault", 15f, 1f, false),
            new Step("vault", -1f, 1f, false),     // back into the crypt
            new Step("crypt", 4f, 1f, true),       // the door back to the hall
            new Step("hall", 21f, 1f, false),      // into the gallery
            new Step("gallery", 41f, 1f, false),   // into the tower's upper half
            new Step("tower", 10f, 13f, false),
            new Step("tower", 10f, 1f, false),
            new Step("tower", 21f, 1f, false),     // into the garden
            new Step("garden", 15f, 1f, false));

    static final float SPEED = 12f;

    private final Vector2 at = new Vector2();
    private int index;
    private String room;
    private boolean done;

    /** Moves the hero one frame along the route; true once the route is finished. */
    boolean update(RoomRunner rooms, World world, int hero, float delta) {
        if (done || rooms.busy() || rooms.room() == null) {
            return done;
        }
        Transform t = world.get(hero, Transform.class);
        String current = rooms.room().name();
        if (!current.equals(room)) {
            room = current;
            at.set(t.position);
            if (index < ROUTE.size() && !ROUTE.get(index).room().equals(current)) {
                index++;   // the last step led out of its room
            }
        }
        if (index >= ROUTE.size()) {
            done = true;
            return true;
        }
        Step step = ROUTE.get(index);
        float dx = step.x() - at.x;
        float dy = step.y() - at.y;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        float move = SPEED * delta;
        if (dist <= move) {
            at.set(step.x(), step.y());
            t.teleport(at.x, at.y);
            if (step.door()) {
                if (!rooms.useDoor()) {
                    throw new IllegalStateException("walk: no door at " + at + " in " + current);
                }
            }
            index++;
            if (index >= ROUTE.size()) {
                done = true;
            }
        } else {
            at.add(dx / dist * move, dy / dist * move);
            t.teleport(at.x, at.y);
        }
        return done;
    }

    boolean done() {
        return done;
    }
}
