package dev.ember2d.box2d;

import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;

/**
 * The touching contacts of one body after the last step (F-033), filled by {@link Box2dSystem#contacts}. Reusable:
 * nothing is allocated once its arrays have grown. Normals are unit vectors pointing away from the other body, towards
 * the queried one (standing on the ground gives (0, 1)).
 */
@PublicApi
public final class ContactList {

    private static final int FLOATS = 7;

    private final IntArray others = new IntArray();
    private final FloatArray values = new FloatArray();
    private final IntArray flags = new IntArray();

    /** How many contacts. */
    public int size() {
        return others.size;
    }

    /** The other entity, or {@link World#NONE} for a tile or a body without an entity. */
    public int other(int i) {
        return others.get(i);
    }

    public float normalX(int i) {
        return values.get(i * FLOATS);
    }

    public float normalY(int i) {
        return values.get(i * FLOATS + 1);
    }

    public float pointX(int i) {
        return values.get(i * FLOATS + 2);
    }

    public float pointY(int i) {
        return values.get(i * FLOATS + 3);
    }

    /** The other body's velocity at the contact point (a turning plank moves faster at its ends). */
    public float otherVelocityX(int i) {
        return values.get(i * FLOATS + 4);
    }

    public float otherVelocityY(int i) {
        return values.get(i * FLOATS + 5);
    }

    /** The other body's mass; 0 for static and kinematic bodies and tiles. */
    public float otherMass(int i) {
        return values.get(i * FLOATS + 6);
    }

    /** The other body is dynamic (it can be pushed). */
    public boolean otherDynamic(int i) {
        return (flags.get(i) & 1) != 0;
    }

    /** The other fixture is one-way (F-033). */
    public boolean otherOneWay(int i) {
        return (flags.get(i) & 2) != 0;
    }

    public void clear() {
        others.clear();
        values.clear();
        flags.clear();
    }

    void add(int other, float nx, float ny, float px, float py, float vx, float vy, float mass, boolean dynamic,
            boolean oneWay) {
        others.add(other);
        values.add(nx, ny, px, py);
        values.add(vx, vy, mass);
        flags.add((dynamic ? 1 : 0) | (oneWay ? 2 : 0));
    }
}
