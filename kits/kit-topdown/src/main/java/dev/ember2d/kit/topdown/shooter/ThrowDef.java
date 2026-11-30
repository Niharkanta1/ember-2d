package dev.ember2d.kit.topdown.shooter;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import java.util.List;
import java.util.Set;

/**
 * A thrown projectile (F-038; a grenade), the {@code "throw"} object of a weapon file:
 * <pre>{@code "throw": { "range": 8, "speed": 9, "arc": 1.5, "fuse": 1.6, "radius": 2.5, "damage": 2,
 *            "knockback": 6, "friendlyFire": false }}</pre>
 * It flies along the ground to the aimed point (up to {@code range}) at {@code speed} units per second, rising to
 * {@code arc} units high halfway (for drawing), and explodes {@code fuse} seconds after the throw (on landing when the
 * fuse is shorter than the flight): every living entity with {@code Health} within {@code radius} takes
 * {@code damage}, pushed away by {@code knockback}; the thrower's team is spared unless {@code friendlyFire}.
 * Defaults: range 8, speed 9, arc 1.5, fuse 1.6, radius 2.5, damage 2, knockback 6, friendlyFire false.
 */
@PublicApi
public final class ThrowDef {

    private static final Set<String> FIELDS = Set.of("range", "speed", "arc", "fuse", "radius", "damage", "knockback",
            "friendlyFire");

    public final float range;
    public final float speed;
    public final float arc;
    public final float fuse;
    public final float radius;
    public final int damage;
    public final float knockback;
    public final boolean friendlyFire;

    ThrowDef(float range, float speed, float arc, float fuse, float radius, int damage, float knockback,
            boolean friendlyFire) {
        this.range = range;
        this.speed = speed;
        this.arc = arc;
        this.fuse = fuse;
        this.radius = radius;
        this.damage = damage;
        this.knockback = knockback;
        this.friendlyFire = friendlyFire;
    }

    static ThrowDef parse(JsonValue json, String path, List<String> problems) {
        if (json == null || !json.isObject()) {
            problems.add(path + ": must be an object");
            return null;
        }
        for (JsonValue f = json.child; f != null; f = f.next) {
            if (!FIELDS.contains(f.name)) {
                problems.add(path + ": unknown field \"" + f.name + "\" (fields: " + FIELDS + ")");
            } else if (!f.name.equals("friendlyFire") && !f.isNumber()) {
                problems.add(path + "." + f.name + ": must be a number");
            }
        }
        float range = number(json, "range", 8f);
        float speed = number(json, "speed", 9f);
        float fuse = number(json, "fuse", 1.6f);
        float radius = number(json, "radius", 2.5f);
        if (range <= 0f || speed <= 0f || fuse <= 0f || radius <= 0f) {
            problems.add(path + ": \"range\", \"speed\", \"fuse\" and \"radius\" must be > 0");
        }
        return new ThrowDef(range, speed, number(json, "arc", 1.5f), fuse, radius, (int) number(json, "damage", 2f),
                number(json, "knockback", 6f), json.getBoolean("friendlyFire", false));
    }

    private static float number(JsonValue json, String name, float defaultValue) {
        JsonValue v = json.get(name);
        return v != null && v.isNumber() ? v.asFloat() : defaultValue;
    }
}
