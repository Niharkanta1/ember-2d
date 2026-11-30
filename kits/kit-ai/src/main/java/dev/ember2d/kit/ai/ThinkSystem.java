package dev.ember2d.kit.ai;

import com.badlogic.gdx.utils.Array;
import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.core.Time;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Runs the agents' brains (F-038), in the {@code FIXED} phase so decisions follow game time step by step.
 *
 * <p>Each agent with a {@link Brain} and a {@link Blackboard} thinks every {@code 1 / thinkHz} seconds: first the
 * {@link Sense}s, then the {@link Thinker}s (utility AI, schedules, game code), each with the time since the agent last
 * thought. Agents are <b>staggered</b> (each starts at its own point of the interval, from its entity handle) so a crowd
 * spreads over steps, and the system keeps to a <b>budget</b> per step ({@link #setBudgetMillis}; default 1.5 ms):
 * once spent, agents that are due wait for the next step and are counted in {@link #deferredLastStep()}. The budget
 * reads the wall clock, so for bit-identical runs (tests, replays) set it to 0 (unlimited).
 *
 * <p>The blackboard is bound to its layout from the {@link AiLibrary} on the agent's first step, and bound again after
 * a hot reload changed the layout.
 */
@PublicApi
public final class ThinkSystem extends EntitySystem {

    /** The default budget per fixed step, milliseconds. */
    public static final float DEFAULT_BUDGET_MILLIS = 1.5f;

    private final AiLibrary library;
    private final Time time;
    private final EventBus events;
    private final Array<Sense> senses = new Array<>(true, 4, Sense[]::new);
    private final Array<Thinker> thinkers = new Array<>(true, 4, Thinker[]::new);
    private LongSupplier nanos = System::nanoTime;
    private long budgetNanos = Math.round(DEFAULT_BUDGET_MILLIS * 1_000_000.0);
    private long stepStart;
    private boolean spent;
    private int thinks;
    private int deferred;
    private float millis;
    private int thinksLast;
    private int deferredLast;
    private int rotation;

    public ThinkSystem(World world, AiLibrary library, Time time, EventBus events) {
        super(Phase.FIXED, world.family(Brain.class, Blackboard.class));
        this.library = Objects.requireNonNull(library, "library");
        this.time = Objects.requireNonNull(time, "time");
        this.events = Objects.requireNonNull(events, "events");
    }

    /** Adds a sense, run in the order added. Returns this. */
    public ThinkSystem addSense(Sense sense) {
        senses.add(Objects.requireNonNull(sense, "sense"));
        return this;
    }

    /** Adds a decision step, run after the senses in the order added. Returns this. */
    public ThinkSystem addThinker(Thinker thinker) {
        thinkers.add(Objects.requireNonNull(thinker, "thinker"));
        return this;
    }

    /**
     * Sets the thinking budget per fixed step; 0 is unlimited.
     *
     * @throws IllegalArgumentException for a negative or non-finite value
     */
    public void setBudgetMillis(float ms) {
        if (!(ms >= 0f) || Float.isInfinite(ms)) {
            throw new IllegalArgumentException("budget must be a finite number of milliseconds >= 0 (was " + ms + ")");
        }
        budgetNanos = Math.round(ms * 1_000_000.0);
    }

    public AiLibrary library() {
        return library;
    }

    public EventBus events() {
        return events;
    }

    public Time time() {
        return time;
    }

    /** Agents that thought in the last fixed step. */
    public int thinksLastStep() {
        return thinksLast;
    }

    /** Agents that were due in the last fixed step but waited for the budget. */
    public int deferredLastStep() {
        return deferredLast;
    }

    /** Milliseconds spent thinking in the last fixed step. */
    public float millisLastStep() {
        return millis;
    }

    /** For tests: the clock the budget reads. */
    void setNanoClock(LongSupplier clock) {
        nanos = Objects.requireNonNull(clock, "clock");
    }

    @Override
    protected void begin() {
        library.checkReload();
        stepStart = nanos.getAsLong();
        spent = false;
        thinks = 0;
        deferred = 0;
        // Agents are visited from where the budget stopped last time, so a spent budget never starves the same ones.
        com.badlogic.gdx.utils.IntArray agents = family().entities();
        int n = agents.size;
        if (n == 0) {
            return;
        }
        int first = Math.floorMod(rotation, n);
        float delta = time.fixedDelta();
        boolean rotated = false;
        for (int k = 0; k < n; k++) {
            int i = first + k < n ? first + k : first + k - n;
            if (step(agents.get(i), delta) && spent && !rotated) {
                rotation = i + 1;   // the next step starts after the agent that spent the budget
                rotated = true;
            }
        }
    }

    @Override
    protected void process(int agent, float delta) {
        // all work is done in begin(), in a rotating order
    }

    /** Advances one agent; returns true if it thought. */
    private boolean step(int agent, float delta) {
        Brain brain = world().get(agent, Brain.class);
        if (brain.paused) {
            return false;
        }
        Blackboard board = world().get(agent, Blackboard.class);
        if (!board.isBound() || board.boundLayout() != library.layout(board.layout)) {
            library.bind(board);
        }
        float interval = brain.thinkHz > 0f ? 1f / brain.thinkHz : Float.MAX_VALUE;
        if (!brain.started) {
            brain.started = true;
            // the stagger: a fixed share of the interval from the entity handle (deterministic)
            brain.timer = interval == Float.MAX_VALUE ? 0f : interval * (((agent * 2654435761L) >>> 8) % 1024) / 1024f;
        }
        brain.timer += delta;
        brain.sinceThink += delta;
        if (brain.timer < interval) {
            return false;
        }
        if (spent) {
            deferred++;
            return false;
        }
        World world = world();
        float since = brain.sinceThink;
        for (int i = 0; i < senses.size; i++) {
            senses.items[i].sense(world, agent, board, since);
        }
        for (int i = 0; i < thinkers.size; i++) {
            thinkers.items[i].think(world, agent, brain, board, since);
        }
        brain.sinceThink = 0f;
        brain.timer -= interval;
        if (brain.timer >= interval) {
            brain.timer = 0f;   // waited past a whole interval for the budget: do not think twice in a row
        }
        thinks++;
        if (budgetNanos > 0 && nanos.getAsLong() - stepStart > budgetNanos) {
            spent = true;
        }
        return true;
    }

    @Override
    protected void end() {
        thinksLast = thinks;
        deferredLast = deferred;
        millis = (nanos.getAsLong() - stepStart) / 1_000_000f;
    }
}
