package dev.ember2d.kit.ai.squad;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.core.Time;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.utility.TokenGate;
import java.util.Objects;

/**
 * Squads (F-038): tokens with limits and cooldowns, and a shared memory of the threat. Add it to the world (it keeps
 * the clock and frees the tokens of agents that died) and give it to the {@code UtilitySystem} as its
 * {@link TokenGate}.
 *
 * <ul>
 *   <li>{@link #define(String, int, float)}: "attack" with 2 holders at once; "grenade" 1 holder, then 5 s until the next
 *       take. An undefined token has no limit.</li>
 *   <li>Memory: {@link SquadSense} reports what members see and gives every member the squad's threat.</li>
 * </ul>
 * An agent without a {@link Squad} is not limited. Allocation-free after each squad's first use.
 */
@PublicApi
public final class Squads extends EntitySystem implements TokenGate {

    private static final class TokenState {
        final IntArray holders = new IntArray(false, 4);
        float nextTake;
    }

    private static final class SquadState {
        final ObjectMap<String, TokenState> tokens = new ObjectMap<>();
        int threat = World.NONE;
        float threatX;
        float threatY;
        float reportedAt = -1e9f;
    }

    private final Time time;
    private final ObjectMap<String, int[]> limits = new ObjectMap<>();
    private final ObjectMap<String, Float> cooldowns = new ObjectMap<>();
    private final ObjectMap<String, SquadState> squads = new ObjectMap<>();
    private float clock;

    public Squads(World world, Time time) {
        super(Phase.FIXED, world.family(Squad.class));
        this.time = Objects.requireNonNull(time, "time");
    }

    /**
     * Defines a token: at most {@code maxHolders} at once per squad, and {@code cooldownSeconds} between takes.
     * Returns this.
     */
    public Squads define(String token, int maxHolders, float cooldownSeconds) {
        if (maxHolders < 1 || !(cooldownSeconds >= 0f)) {
            throw new IllegalArgumentException("A token needs at least one holder and a cooldown >= 0 (" + token + ")");
        }
        limits.put(token, new int[] {maxHolders});
        cooldowns.put(token, cooldownSeconds);
        return this;
    }

    /** Seconds of squad time (fixed steps). */
    public float clock() {
        return clock;
    }

    // ---- tokens ----------------------------------------------------------------------------------

    public boolean available(String squad, String token, int agent) {
        int[] limit = limits.get(token);
        if (squad == null || limit == null) {
            return true;
        }
        TokenState t = token(squad, token);
        return t.holders.contains(agent) || (t.holders.size < limit[0] && clock >= t.nextTake);
    }

    public boolean take(String squad, String token, int agent) {
        if (!available(squad, token, agent)) {
            return false;
        }
        int[] limit = limits.get(token);
        if (squad == null || limit == null) {
            return true;
        }
        TokenState t = token(squad, token);
        if (!t.holders.contains(agent)) {
            t.holders.add(agent);
            t.nextTake = clock + cooldowns.get(token);
        }
        return true;
    }

    public void release(String squad, String token, int agent) {
        if (squad == null || !limits.containsKey(token)) {
            return;
        }
        token(squad, token).holders.removeValue(agent);
    }

    /** How many members hold the token now. */
    public int holders(String squad, String token) {
        return squad == null || !limits.containsKey(token) ? 0 : token(squad, token).holders.size;
    }

    @Override
    public boolean available(World world, int agent, String token) {
        return available(squadOf(world, agent), token, agent);
    }

    @Override
    public boolean take(World world, int agent, String token) {
        return take(squadOf(world, agent), token, agent);
    }

    @Override
    public void release(World world, int agent, String token) {
        release(squadOf(world, agent), token, agent);
    }

    private static String squadOf(World world, int agent) {
        return world.has(agent, Squad.class) ? world.get(agent, Squad.class).id : null;
    }

    private TokenState token(String squad, String token) {
        SquadState s = squad(squad);
        TokenState t = s.tokens.get(token);
        if (t == null) {
            t = new TokenState();
            s.tokens.put(token, t);
        }
        return t;
    }

    private SquadState squad(String id) {
        SquadState s = squads.get(id);
        if (s == null) {
            s = new SquadState();
            squads.put(id, s);
        }
        return s;
    }

    // ---- shared memory ---------------------------------------------------------------------------

    /** A member saw the threat now at (x, y). */
    public void report(String squad, int threat, float x, float y) {
        SquadState s = squad(squad);
        s.threat = threat;
        s.threatX = x;
        s.threatY = y;
        s.reportedAt = clock;
    }

    /** The squad's last reported threat, or {@link World#NONE}. */
    public int threat(String squad) {
        SquadState s = squads.get(squad);
        return s == null ? World.NONE : s.threat;
    }

    public Vector2 threatPoint(String squad, Vector2 out) {
        SquadState s = squads.get(squad);
        return s == null ? out.setZero() : out.set(s.threatX, s.threatY);
    }

    /** Seconds since a member last reported the threat (very large if never). */
    public float threatAge(String squad) {
        SquadState s = squads.get(squad);
        return s == null ? 1e9f : clock - s.reportedAt;
    }

    // ---- every fixed step --------------------------------------------------------------------------

    @Override
    protected void begin() {
        clock += time.fixedDelta();
        World world = world();
        for (SquadState s : squads.values()) {
            for (TokenState t : s.tokens.values()) {
                for (int i = t.holders.size - 1; i >= 0; i--) {
                    if (!world.isAlive(t.holders.get(i))) {
                        t.holders.removeIndex(i);
                    }
                }
            }
            if (s.threat != World.NONE && !world.isAlive(s.threat)) {
                s.threat = World.NONE;
            }
        }
    }

    @Override
    protected void process(int entity, float delta) {
        // the work is per squad, in begin()
    }
}
