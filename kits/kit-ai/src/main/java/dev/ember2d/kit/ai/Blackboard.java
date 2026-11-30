package dev.ember2d.kit.ai;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;
import java.util.Arrays;

/**
 * An agent's memory (F-038, component): typed slots from a {@link BlackboardLayout}, kept in flat arrays. Senses and
 * actions write it; considerations and conditions read it. {@link #layout} names the layout's asset ID; the
 * {@link ThinkSystem} binds it on the agent's first think (or call {@link #use}). Look keys up once with
 * {@link #key(String)}; the getters and setters check the slot's type.
 *
 * <p>New slots start at 0, false, {@link World#NONE} and (0, 0).
 */
@PublicApi
public final class Blackboard {

    /** The layout's asset ID, for example {@code "ai/soldier.board"}. */
    public String layout;

    private BlackboardLayout bound;
    private float[] floats = new float[0];
    private int[] ints = new int[0];

    /** Binds a layout: the slots are reset (arrays reused when the sizes fit). */
    public void use(BlackboardLayout layout) {
        bound = layout;
        if (floats.length != layout.floatCount()) {
            floats = new float[layout.floatCount()];
        } else {
            Arrays.fill(floats, 0f);
        }
        if (ints.length != layout.intCount()) {
            ints = new int[layout.intCount()];
        }
        for (int i = 0; i < layout.size(); i++) {
            int key = layout.slotKey(i);
            int index = BlackboardLayout.index(key);
            if (BlackboardLayout.type(key) == SlotType.ENTITY) {
                ints[index] = World.NONE;
            } else if (BlackboardLayout.type(key) != SlotType.FLOAT && BlackboardLayout.type(key) != SlotType.POINT) {
                ints[index] = 0;
            }
        }
    }

    public boolean isBound() {
        return bound != null;
    }

    /** The bound layout, or null. */
    public BlackboardLayout boundLayout() {
        return bound;
    }

    /** A slot's key, or {@link BlackboardLayout#NO_KEY}. */
    public int key(String name) {
        return bound == null ? BlackboardLayout.NO_KEY : bound.key(name);
    }

    public float getFloat(int key) {
        return floats[index(key, SlotType.FLOAT)];
    }

    public void set(int key, float value) {
        floats[index(key, SlotType.FLOAT)] = value;
    }

    public int getInt(int key) {
        return ints[index(key, SlotType.INT)];
    }

    public void set(int key, int value) {
        ints[index(key, SlotType.INT)] = value;
    }

    public boolean getBool(int key) {
        return ints[index(key, SlotType.BOOL)] != 0;
    }

    public void set(int key, boolean value) {
        ints[index(key, SlotType.BOOL)] = value ? 1 : 0;
    }

    /** An entity handle, or {@link World#NONE}. */
    public int getEntity(int key) {
        return ints[index(key, SlotType.ENTITY)];
    }

    public void setEntity(int key, int entity) {
        ints[index(key, SlotType.ENTITY)] = entity;
    }

    public Vector2 getPoint(int key, Vector2 out) {
        int i = index(key, SlotType.POINT);
        return out.set(floats[i], floats[i + 1]);
    }

    public void setPoint(int key, float x, float y) {
        int i = index(key, SlotType.POINT);
        floats[i] = x;
        floats[i + 1] = y;
    }

    /** Any slot as a number (bool 0 or 1, entity its handle, point its x): for considerations and debuggers. */
    public float number(int key) {
        SlotType t = BlackboardLayout.type(key);
        int i = BlackboardLayout.index(key);
        return t == SlotType.FLOAT || t == SlotType.POINT ? floats[i] : ints[i];
    }

    private int index(int key, SlotType type) {
        if (!BlackboardLayout.is(key, type)) {
            throw new IllegalArgumentException(key == BlackboardLayout.NO_KEY ? "No such blackboard slot"
                    : "Blackboard slot is a " + BlackboardLayout.type(key).label() + ", not a " + type.label()
                    + (bound == null ? "" : " (layout " + bound.id() + ")"));
        }
        return BlackboardLayout.index(key);
    }
}
