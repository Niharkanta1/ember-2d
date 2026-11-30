package dev.ember2d.kit.topdown.tactics;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.BlackboardLayout;
import dev.ember2d.kit.ai.SightSense;
import dev.ember2d.kit.ai.squad.Squad;
import dev.ember2d.kit.ai.tree.AiContext;
import dev.ember2d.kit.ai.utility.OptionLibrary;
import dev.ember2d.kit.common.Health;
import dev.ember2d.kit.topdown.rpg.Inventory;
import dev.ember2d.kit.topdown.shooter.Weapon;
import dev.ember2d.kit.topdown.shooter.WeaponDef;

/**
 * Consideration inputs for top-down combat (F-038), computed when an option is scored:
 * <ul>
 *   <li>{@code health_fraction}: health / max (1 without {@code Health});</li>
 *   <li>{@code threat_distance}: distance to {@code see_point} ({@link #FAR} when unknown);</li>
 *   <li>{@code threat_in_cover_seconds}: how long the threat has been out of sight while staying near where it was
 *       last seen with something solid right next to it, between it and the agent (a player camping behind a crate;
 *       0 when it is seen, has moved on, or is only hidden by the agent's own cover);</li>
 *   <li>{@code cover_distance}: distance to the nearest free cover hidden from {@code see_point} ({@link #FAR} when
 *       there is none within {@link #FAR});</li>
 *   <li>{@code ammo_fraction}: rounds left / magazine (0 while reloading, 1 for unlimited or no weapon);</li>
 *   <li>{@code grenades} and {@code medkits}: the inventory's count of {@code grenade} and {@code medkit};</li>
 *   <li>{@code allies}: living members of the agent's {@code Squad}, not counting itself.</li>
 * </ul>
 */
@PublicApi
public final class TacticalInputs {

    /** The distance reported when there is nothing to measure. */
    public static final float FAR = 12f;
    /** How far a hidden threat may be from where it was seen and still count as camping, world units. */
    public static final float CAMP_RADIUS = 1.5f;
    /** Cover counts as the threat's own when it blocks the line this close to the threat, world units. */
    public static final float CAMP_COVER = 2f;

    private TacticalInputs() {
    }

    public static void register(OptionLibrary options, Tactics tactics, World world) {
        Vector2 a = new Vector2();
        Vector2 b = new Vector2();
        TacticalQuery query = new TacticalQuery();
        Family squads = world.family(Squad.class, Health.class);
        options.input("health_fraction", c -> {
            Health h = c.world().get(c.agent(), Health.class);
            if (h == null || h.max <= 0) {
                return 1f;
            }
            return (h.current < 0 ? h.max : h.current) / (float) h.max;
        });
        options.input("threat_distance", c -> {
            if (!point(c, SightSense.POINT, b)) {
                return FAR;
            }
            return c.world().get(c.agent(), Transform.class).position.dst(b);
        });
        options.input("threat_in_cover_seconds", c -> {
            Blackboard board = c.board();
            int visible = board.key(SightSense.VISIBLE);
            int target = board.key(SightSense.TARGET);
            int age = board.key(SightSense.AGE);
            if (visible == BlackboardLayout.NO_KEY || target == BlackboardLayout.NO_KEY
                    || age == BlackboardLayout.NO_KEY || board.getBool(visible) || !point(c, SightSense.POINT, b)) {
                return 0f;
            }
            int threat = board.getEntity(target);
            if (threat == World.NONE || !c.world().isAlive(threat) || !c.world().has(threat, Transform.class)) {
                return 0f;
            }
            Vector2 p = c.world().get(threat, Transform.class).position;
            if (p.dst2(b) > CAMP_RADIUS * CAMP_RADIUS) {
                return 0f;
            }
            Vector2 self = c.world().get(c.agent(), Transform.class).position;
            float dx = self.x - p.x;
            float dy = self.y - p.y;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            float k = len < 1e-4f ? 0f : Math.min(1f, CAMP_COVER / len);
            boolean behindCover = !tactics.cover.clear(p.x, p.y, p.x + dx * k, p.y + dy * k);
            return behindCover ? board.getFloat(age) : 0f;
        });
        options.input("cover_distance", c -> {
            a.set(c.world().get(c.agent(), Transform.class).position);
            query.from(a.x, a.y).notTakenBy(c.agent()).maxDistance(FAR).minThreatDistance(2f).flank(0f).hidden(true);
            if (point(c, SightSense.POINT, b)) {
                query.threat(b.x, b.y);
            } else {
                query.noThreat();
            }
            return tactics.cover.nearest(query, b) < 0 ? FAR : a.dst(b);
        });
        options.input("ammo_fraction", c -> {
            Weapon w = c.world().get(c.agent(), Weapon.class);
            if (w == null || tactics.weaponDefs == null || w.weapon.isEmpty()) {
                return 1f;
            }
            if (w.reloading) {
                return 0f;
            }
            WeaponDef def = tactics.weaponDefs.get(w.weapon);
            return def.magazine <= 0 || w.ammo < 0 ? 1f : w.ammo / (float) def.magazine;
        });
        options.input("grenades", c -> {
            Inventory inv = c.world().get(c.agent(), Inventory.class);
            return inv == null ? 0f : inv.count("grenade");
        });
        options.input("medkits", c -> {
            Inventory inv = c.world().get(c.agent(), Inventory.class);
            return inv == null ? 0f : inv.count("medkit");
        });
        options.input("allies", c -> {
            Squad own = c.world().get(c.agent(), Squad.class);
            if (own == null) {
                return 0f;
            }
            IntArray list = squads.entities();
            int n = 0;
            for (int i = 0; i < list.size; i++) {
                int e = list.get(i);
                if (e != c.agent() && !c.world().get(e, Health.class).dead
                        && java.util.Objects.equals(own.id, c.world().get(e, Squad.class).id)) {
                    n++;
                }
            }
            return n;
        });
    }

    private static boolean point(AiContext c, String slot, Vector2 out) {
        int key = c.board().key(slot);
        if (key == BlackboardLayout.NO_KEY) {
            return false;
        }
        c.board().getPoint(key, out);
        return !out.isZero();
    }
}
