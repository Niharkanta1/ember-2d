package dev.ember2d.kit.topdown.tactics;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.BlackboardLayout;
import dev.ember2d.kit.ai.Sight;
import dev.ember2d.kit.ai.SlotType;
import dev.ember2d.kit.ai.tree.Action;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import dev.ember2d.kit.ai.tree.AiContext;
import dev.ember2d.kit.ai.tree.Status;
import dev.ember2d.kit.common.Health;
import dev.ember2d.kit.topdown.TopDownBody;
import dev.ember2d.kit.topdown.rpg.Inventory;
import dev.ember2d.kit.topdown.rpg.ItemPickup;
import dev.ember2d.kit.topdown.shooter.Aim;
import dev.ember2d.kit.topdown.shooter.Weapon;
import dev.ember2d.kit.topdown.shooter.WeaponDef;

/**
 * The top-down combat actions for behaviour trees (F-038), built on the kit's movement (through the tree's
 * {@code Mover}, normally a {@link TopDownMover}), weapons, inventory and health:
 * <ul>
 *   <li>{@code find_cover} near the agent hidden from the {@code threat} (a point or entity slot, default
 *       {@code see_point}); writes {@code slot} (default {@code cover_point}) and reserves it; {@code maxDistance} 8,
 *       {@code minThreatDistance} 2, {@code flank} 0; {@code release_cover};</li>
 *   <li>{@code crouch} for {@code seconds} (0: until aborted), setting the bool {@code slot} (default
 *       {@code crouched});</li>
 *   <li>{@code shoot_burst} at the {@code target} (entity slot, default {@code see_target}): {@code rounds} (3) at the
 *       weapon's fire rate after a {@code reaction} (0.25 s); the aim is off by up to {@code aimError} degrees (12),
 *       shrinking to {@code minError} (2) over {@code settle} seconds (2) while the burst goes on;</li>
 *   <li>{@code peek} (out of cover towards the threat by {@code distance}, 0.7) and {@code unpeek} (back to
 *       {@code cover_point});</li>
 *   <li>{@code reload}; {@code heal} with one {@code item} (default {@code medkit}) for {@code amount} (1);</li>
 *   <li>{@code loot}: walk to the nearest {@code ItemPickup} within {@code radius} (6);</li>
 *   <li>{@code throw} the throwable {@code weapon} (default {@code grenade}, a weapon asset with {@code "throw"}) at
 *       the {@code target} (point or entity slot, default {@code see_point}) after a {@code windup} (0.4 s), using one
 *       {@code item} (default {@code grenade}) from the agent's inventory when it has one;</li>
 *   <li>{@code back_off} to at least {@code min} (3) from the threat; {@code flee} {@code distance} (10) away, through
 *       walkable points; {@code search} the {@code point} (default {@code see_point}) and look around for
 *       {@code look} seconds (2); {@code patrol} the agent's {@link Patrol} route.</li>
 * </ul>
 */
@PublicApi
public final class TopDownActions {

    private TopDownActions() {
    }

    public static void register(ActionRegistry r, Tactics tactics) {
        r.action("find_cover", () -> new FindCover(tactics));
        r.action("release_cover", () -> (Action) (c, d) -> {
            tactics.cover.release(c.agent());
            return Status.SUCCESS;
        });
        r.action("crouch", Crouch::new);
        r.action("shoot_burst", () -> new ShootBurst(tactics));
        r.action("peek", () -> new Peek(false));
        r.action("unpeek", () -> new Peek(true));
        r.action("reload", () -> new Reload(tactics));
        r.action("heal", Heal::new);
        r.action("loot", Loot::new);
        r.action("throw", () -> new Throw(tactics));
        r.action("back_off", BackOff::new);
        r.action("flee", () -> new Flee(tactics));
        r.action("search", Search::new);
        r.action("patrol", PatrolAction::new);
    }

    // ---- helpers -----------------------------------------------------------------------------------

    static Vector2 position(AiContext c, Vector2 out) {
        return out.set(c.world().get(c.agent(), Transform.class).position);
    }

    /** The point a slot names: a point slot, or an entity slot's position; false if empty. */
    static boolean slotPoint(AiContext c, String param, String defaultSlot, Vector2 out) {
        String slot = c.paramString(param);
        int key = c.board().key(slot != null ? slot : defaultSlot);
        if (key == BlackboardLayout.NO_KEY) {
            return false;
        }
        Blackboard b = c.board();
        SlotType t = BlackboardLayout.type(key);
        if (t == SlotType.POINT) {
            b.getPoint(key, out);
            return !out.isZero();
        }
        if (t == SlotType.ENTITY) {
            int e = b.getEntity(key);
            if (e == World.NONE || !c.world().isAlive(e) || !c.world().has(e, Transform.class)) {
                return false;
            }
            out.set(c.world().get(e, Transform.class).position);
            return true;
        }
        return false;
    }

    static void face(AiContext c, float dx, float dy) {
        World w = c.world();
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-5f) {
            return;
        }
        dx /= len;
        dy /= len;
        if (w.has(c.agent(), TopDownBody.class)) {
            TopDownBody b = w.get(c.agent(), TopDownBody.class);
            b.facingX = dx;
            b.facingY = dy;
        }
        if (w.has(c.agent(), Sight.class)) {
            w.get(c.agent(), Sight.class).facing.set(dx, dy);
        }
        if (w.has(c.agent(), Aim.class)) {
            Aim a = w.get(c.agent(), Aim.class);
            a.aimX = dx;
            a.aimY = dy;
            a.angle = MathUtils.atan2(dy, dx) * MathUtils.radiansToDegrees;
        }
    }

    /** Starts a move; false without a mover. */
    static boolean go(AiContext c, float x, float y) {
        if (c.mover() == null) {
            return false;
        }
        c.mover().moveTo(c.agent(), x, y, c.param("speed", 1f));
        return true;
    }

    static void setBool(AiContext c, String param, String defaultSlot, boolean value) {
        String slot = c.paramString(param);
        int key = c.board().key(slot != null ? slot : defaultSlot);
        if (BlackboardLayout.type(key == BlackboardLayout.NO_KEY ? 0 : key) == SlotType.BOOL
                && key != BlackboardLayout.NO_KEY) {
            c.board().set(key, value);
        }
    }

    // ---- actions -----------------------------------------------------------------------------------

    static final class FindCover implements Action {
        private final Tactics tactics;
        private final TacticalQuery query = new TacticalQuery();
        private final Vector2 at = new Vector2();
        private final Vector2 threat = new Vector2();
        private final Vector2 out = new Vector2();

        FindCover(Tactics tactics) {
            this.tactics = tactics;
        }

        @Override
        public Status update(AiContext c, float delta) {
            position(c, at);
            query.from(at.x, at.y).notTakenBy(c.agent()).maxDistance(c.param("maxDistance", 8f))
                    .minThreatDistance(c.param("minThreatDistance", 2f)).flank(c.param("flank", 0f))
                    .hidden(c.param("hidden", 1f) != 0f);
            if (slotPoint(c, "threat", "see_point", threat)) {
                query.threat(threat.x, threat.y);
            } else {
                query.noThreat();
            }
            int point = tactics.cover.nearest(query, out);
            if (point < 0) {
                return Status.FAILURE;
            }
            tactics.cover.reserve(point, c.agent());
            String slot = c.paramString("slot");
            int key = c.board().key(slot != null ? slot : "cover_point");
            if (key != BlackboardLayout.NO_KEY && BlackboardLayout.type(key) == SlotType.POINT) {
                c.board().setPoint(key, out.x, out.y);
            }
            return Status.SUCCESS;
        }
    }

    static final class Crouch implements Action {
        @Override
        public int floatSlots() {
            return 1;
        }

        @Override
        public void start(AiContext c) {
            c.setFloatState(0, 0f);
            setBool(c, "slot", "crouched", true);
        }

        @Override
        public Status update(AiContext c, float delta) {
            float t = c.floatState(0) + delta;
            c.setFloatState(0, t);
            float seconds = c.param("seconds", 0f);
            if (seconds > 0f && t >= seconds) {
                setBool(c, "slot", "crouched", false);
                return Status.SUCCESS;
            }
            return Status.RUNNING;
        }

        @Override
        public void abort(AiContext c) {
            setBool(c, "slot", "crouched", false);
        }
    }

    static final class ShootBurst implements Action {
        private final Tactics tactics;
        private final Vector2 at = new Vector2();
        private final Vector2 target = new Vector2();

        ShootBurst(Tactics tactics) {
            this.tactics = tactics;
        }

        @Override
        public int floatSlots() {
            return 2;   // elapsed, error offset (degrees, chosen at start)
        }

        @Override
        public void start(AiContext c) {
            c.setFloatState(0, 0f);
            c.setFloatState(1, (c.random().nextFloat() * 2f - 1f));
        }

        @Override
        public Status update(AiContext c, float delta) {
            World w = c.world();
            Weapon weapon = w.get(c.agent(), Weapon.class);
            if (weapon == null || !slotPoint(c, "target", "see_target", target)) {
                stop(weapon);
                return Status.FAILURE;
            }
            if (weapon.ammo == 0 && !weapon.reloading) {
                stop(weapon);
                return Status.FAILURE;
            }
            float t = c.floatState(0) + delta;
            c.setFloatState(0, t);
            position(c, at);
            float settle = Math.max(0.01f, c.param("settle", 2f));
            float error = MathUtils.lerp(c.param("aimError", 12f), c.param("minError", 2f), Math.min(1f, t / settle));
            float angle = MathUtils.atan2(target.y - at.y, target.x - at.x) * MathUtils.radiansToDegrees
                    + error * c.floatState(1) * MathUtils.sin(t * 7f);
            face(c, MathUtils.cosDeg(angle), MathUtils.sinDeg(angle));
            float reaction = c.param("reaction", 0.25f);
            float rate = fireRate(weapon);
            float burst = c.param("rounds", 3f) / Math.max(0.1f, rate);
            if (t < reaction) {
                weapon.trigger = false;
                return Status.RUNNING;
            }
            if (t < reaction + burst) {
                weapon.trigger = true;
                return Status.RUNNING;
            }
            weapon.trigger = false;
            return Status.SUCCESS;
        }

        private float fireRate(Weapon weapon) {
            if (tactics.weaponDefs == null || weapon.weapon.isEmpty()) {
                return 4f;
            }
            WeaponDef def = tactics.weaponDefs.get(weapon.weapon);
            return def.fireRate;
        }

        private static void stop(Weapon weapon) {
            if (weapon != null) {
                weapon.trigger = false;
            }
        }

        @Override
        public void abort(AiContext c) {
            stop(c.world().get(c.agent(), Weapon.class));
        }
    }

    static final class Peek implements Action {
        private final boolean back;
        private final Vector2 cover = new Vector2();
        private final Vector2 threat = new Vector2();

        Peek(boolean back) {
            this.back = back;
        }

        @Override
        public int intSlots() {
            return 1;
        }

        @Override
        public void start(AiContext c) {
            c.setIntState(0, 0);
            if (!slotPoint(c, "cover", "cover_point", cover)) {
                return;
            }
            float x = cover.x;
            float y = cover.y;
            if (!back && slotPoint(c, "threat", "see_point", threat)) {
                float dx = threat.x - cover.x;
                float dy = threat.y - cover.y;
                float len = Math.max(1e-4f, (float) Math.sqrt(dx * dx + dy * dy));
                float d = c.param("distance", 0.7f);
                x += dx / len * d;
                y += dy / len * d;
            }
            if (go(c, x, y)) {
                c.setIntState(0, 1);
                setBool(c, "slot", "crouched", back);
            }
        }

        @Override
        public Status update(AiContext c, float delta) {
            if (c.intState(0) == 0) {
                return Status.FAILURE;
            }
            return c.mover().arrived(c.agent()) ? Status.SUCCESS : Status.RUNNING;
        }

        @Override
        public void abort(AiContext c) {
            if (c.intState(0) != 0 && c.mover() != null) {
                c.mover().stop(c.agent());
            }
        }
    }

    static final class Reload implements Action {
        private final Tactics tactics;

        Reload(Tactics tactics) {
            this.tactics = tactics;
        }

        @Override
        public void start(AiContext c) {
            if (tactics.weapons != null) {
                tactics.weapons.reload(c.agent());
            }
        }

        @Override
        public Status update(AiContext c, float delta) {
            Weapon w = c.world().get(c.agent(), Weapon.class);
            if (w == null) {
                return Status.FAILURE;
            }
            w.trigger = false;
            return w.reloading ? Status.RUNNING : Status.SUCCESS;
        }
    }

    static final class Heal implements Action {
        @Override
        public Status update(AiContext c, float delta) {
            World w = c.world();
            Inventory inv = w.get(c.agent(), Inventory.class);
            Health h = w.get(c.agent(), Health.class);
            String item = c.paramString("item");
            if (inv == null || h == null || h.dead || !inv.remove(item != null ? item : "medkit", 1)) {
                return Status.FAILURE;
            }
            int now = h.current < 0 ? h.max : h.current;
            h.current = Math.min(h.max, now + Math.round(c.param("amount", 1f)));
            return Status.SUCCESS;
        }
    }

    static final class Loot implements Action {
        private final Vector2 at = new Vector2();

        @Override
        public int intSlots() {
            return 1;   // the pickup walked to
        }

        @Override
        public void start(AiContext c) {
            c.setIntState(0, World.NONE);
            World w = c.world();
            position(c, at);
            float r2 = c.param("radius", 6f) * c.param("radius", 6f);
            IntArray list = w.family(ItemPickup.class, Transform.class).entities();
            int best = World.NONE;
            float bestD2 = r2;
            for (int i = 0; i < list.size; i++) {
                Vector2 p = w.get(list.get(i), Transform.class).position;
                float d2 = p.dst2(at);
                if (d2 <= bestD2) {
                    bestD2 = d2;
                    best = list.get(i);
                }
            }
            if (best != World.NONE) {
                Vector2 p = w.get(best, Transform.class).position;
                if (go(c, p.x, p.y)) {
                    c.setIntState(0, best);
                }
            }
        }

        @Override
        public Status update(AiContext c, float delta) {
            int pickup = c.intState(0);
            if (pickup == World.NONE) {
                return Status.FAILURE;
            }
            if (!c.world().isAlive(pickup) || c.mover().arrived(c.agent())) {
                return Status.SUCCESS;   // collected, or there
            }
            return Status.RUNNING;
        }

        @Override
        public void abort(AiContext c) {
            if (c.intState(0) != World.NONE && c.mover() != null) {
                c.mover().stop(c.agent());
            }
        }
    }

    static final class Throw implements Action {
        private final Tactics tactics;
        private final Vector2 at = new Vector2();
        private final Vector2 target = new Vector2();

        Throw(Tactics tactics) {
            this.tactics = tactics;
        }

        @Override
        public int floatSlots() {
            return 1;
        }

        @Override
        public void start(AiContext c) {
            c.setFloatState(0, 0f);
        }

        @Override
        public Status update(AiContext c, float delta) {
            if (tactics.throwing == null || tactics.weaponDefs == null
                    || !slotPoint(c, "target", "see_point", target)) {
                return Status.FAILURE;
            }
            String item = c.paramString("item");
            item = item != null ? item : "grenade";
            Inventory inv = c.world().get(c.agent(), Inventory.class);
            if (inv != null && !inv.has(item, 1)) {
                return Status.FAILURE;
            }
            position(c, at);
            float dx = target.x - at.x;
            float dy = target.y - at.y;
            face(c, dx, dy);
            float t = c.floatState(0) + delta;
            c.setFloatState(0, t);
            if (t < c.param("windup", 0.4f)) {
                return Status.RUNNING;
            }
            String weapon = c.paramString("weapon");
            WeaponDef def = tactics.weaponDefs.get(weapon != null ? weapon : "grenade");
            if (def.thrown == null) {
                return Status.FAILURE;
            }
            if (inv != null) {
                inv.remove(item, 1);
            }
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            float m = d < 1e-4f ? 0f : def.muzzle / d;
            tactics.throwing.launch(c.agent(), def.thrown, at.x + dx * m, at.y + dy * m, dx, dy,
                    Math.max(0.01f, d - def.muzzle));
            return Status.SUCCESS;
        }
    }

    static final class BackOff implements Action {
        private final Vector2 at = new Vector2();
        private final Vector2 threat = new Vector2();

        @Override
        public int intSlots() {
            return 1;
        }

        @Override
        public void start(AiContext c) {
            c.setIntState(0, 0);
            if (!slotPoint(c, "threat", "see_point", threat)) {
                return;
            }
            position(c, at);
            float min = c.param("min", 3f);
            float d = at.dst(threat);
            if (d >= min) {
                c.setIntState(0, 2);   // already far enough
                return;
            }
            float dx = d < 1e-4f ? 1f : (at.x - threat.x) / d;
            float dy = d < 1e-4f ? 0f : (at.y - threat.y) / d;
            float step = min - d + 1f;
            if (go(c, at.x + dx * step, at.y + dy * step)) {
                c.setIntState(0, 1);
            }
        }

        @Override
        public Status update(AiContext c, float delta) {
            int s = c.intState(0);
            if (s == 2) {
                return Status.SUCCESS;
            }
            if (s == 0) {
                return Status.FAILURE;
            }
            if (slotPoint(c, "threat", "see_point", threat)) {
                position(c, at);
                if (at.dst(threat) >= c.param("min", 3f)) {
                    c.mover().stop(c.agent());
                    return Status.SUCCESS;
                }
            }
            return c.mover().arrived(c.agent()) ? Status.SUCCESS : Status.RUNNING;
        }

        @Override
        public void abort(AiContext c) {
            if (c.intState(0) == 1 && c.mover() != null) {
                c.mover().stop(c.agent());
            }
        }
    }

    static final class Flee implements Action {
        private final Tactics tactics;
        private final Vector2 at = new Vector2();
        private final Vector2 threat = new Vector2();

        Flee(Tactics tactics) {
            this.tactics = tactics;
        }

        @Override
        public int intSlots() {
            return 1;
        }

        @Override
        public void start(AiContext c) {
            c.setIntState(0, 0);
            if (!slotPoint(c, "threat", "see_point", threat)) {
                return;
            }
            position(c, at);
            float distance = c.param("distance", 10f);
            float bestX = 0f;
            float bestY = 0f;
            float best = -1f;
            int samples = 16;
            for (int i = 0; i < samples; i++) {
                float a = 360f * i / samples;
                for (float r = distance; r >= 1f; r -= Math.max(1f, distance / 4f)) {
                    float x = at.x + MathUtils.cosDeg(a) * r;
                    float y = at.y + MathUtils.sinDeg(a) * r;
                    if (tactics.paths != null && !tactics.paths.walkable(x, y)) {
                        continue;
                    }
                    float score = Vector2.dst(x, y, threat.x, threat.y);
                    if (score > best) {
                        best = score;
                        bestX = x;
                        bestY = y;
                    }
                    break;
                }
            }
            if (best > 0f && go(c, bestX, bestY)) {
                c.setIntState(0, 1);
            }
        }

        @Override
        public Status update(AiContext c, float delta) {
            if (c.intState(0) == 0) {
                return Status.FAILURE;
            }
            return c.mover().arrived(c.agent()) ? Status.SUCCESS : Status.RUNNING;
        }

        @Override
        public void abort(AiContext c) {
            if (c.intState(0) != 0 && c.mover() != null) {
                c.mover().stop(c.agent());
            }
        }
    }

    static final class Search implements Action {
        private final Vector2 point = new Vector2();

        @Override
        public int intSlots() {
            return 1;   // 0 none, 1 walking, 2 looking
        }

        @Override
        public int floatSlots() {
            return 1;
        }

        @Override
        public void start(AiContext c) {
            c.setIntState(0, 0);
            c.setFloatState(0, 0f);
            if (slotPoint(c, "point", "see_point", point) && go(c, point.x, point.y)) {
                c.setIntState(0, 1);
            }
        }

        @Override
        public Status update(AiContext c, float delta) {
            int s = c.intState(0);
            if (s == 0) {
                return Status.FAILURE;
            }
            if (s == 1) {
                if (c.mover().arrived(c.agent())) {
                    c.mover().stop(c.agent());
                    c.setIntState(0, 2);
                }
                return Status.RUNNING;
            }
            float t = c.floatState(0) + delta;
            c.setFloatState(0, t);
            float angle = t * 180f;   // half a turn per second
            face(c, MathUtils.cosDeg(angle), MathUtils.sinDeg(angle));
            return t >= c.param("look", 2f) ? Status.SUCCESS : Status.RUNNING;
        }

        @Override
        public void abort(AiContext c) {
            if (c.intState(0) == 1 && c.mover() != null) {
                c.mover().stop(c.agent());
            }
        }
    }

    static final class PatrolAction implements Action {
        @Override
        public void start(AiContext c) {
            next(c);
        }

        private static boolean next(AiContext c) {
            Patrol p = c.world().get(c.agent(), Patrol.class);
            if (p == null || p.points.length < 2) {
                return false;
            }
            int n = p.points.length / 2;
            p.next = Math.floorMod(p.next, n);
            return go(c, p.points[p.next * 2], p.points[p.next * 2 + 1]);
        }

        @Override
        public Status update(AiContext c, float delta) {
            Patrol p = c.world().get(c.agent(), Patrol.class);
            if (p == null || p.points.length < 2 || c.mover() == null) {
                return Status.FAILURE;
            }
            if (c.mover().arrived(c.agent())) {
                p.next++;
                next(c);
            }
            return Status.RUNNING;
        }

        @Override
        public void abort(AiContext c) {
            if (c.mover() != null) {
                c.mover().stop(c.agent());
            }
        }
    }
}
