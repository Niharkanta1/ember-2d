package dev.ember2d.kit.ai.tree;

import com.badlogic.gdx.math.RandomXS128;
import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.core.Time;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.kit.ai.AiLibrary;
import dev.ember2d.kit.ai.Blackboard;
import java.util.Objects;

/**
 * Ticks every agent's {@link Behaviour} tree once per fixed step (F-038), after the {@code ThinkSystem} when both are
 * added in that order. The agent's {@link Blackboard} is bound through the {@link AiLibrary} if it is not yet. Leaves
 * get a reused {@link AiContext}; nothing is allocated per tick.
 */
@PublicApi
public final class BehaviourSystem extends EntitySystem {

    /** Mixed into each agent's random seed, so trees of different games differ. */
    private long seed;
    private final TreeLibrary trees;
    private final AiLibrary layouts;
    private final EventBus events;
    private final AiContext context = new AiContext();
    private Mover mover;

    public BehaviourSystem(World world, TreeLibrary trees, AiLibrary layouts, Time time, EventBus events) {
        super(Phase.FIXED, world.family(Behaviour.class, Blackboard.class));
        this.trees = Objects.requireNonNull(trees, "trees");
        this.layouts = Objects.requireNonNull(layouts, "layouts");
        Objects.requireNonNull(time, "time");
        this.events = Objects.requireNonNull(events, "events");
    }

    /** The movement for {@code move_to} (kit-topdown steering, platformer walking). */
    public void setMover(Mover mover) {
        this.mover = mover;
    }

    /** Seeds the agents' random numbers (random selectors, game actions); agents seeded later use it. */
    public void setSeed(long seed) {
        this.seed = seed;
    }

    @Override
    protected void begin() {
        trees.checkReload();
    }

    @Override
    protected void process(int agent, float delta) {
        Behaviour b = world().get(agent, Behaviour.class);
        if (world().has(agent, dev.ember2d.kit.ai.Brain.class) && world().get(agent, dev.ember2d.kit.ai.Brain.class).paused) {
            return;
        }
        Blackboard board = world().get(agent, Blackboard.class);
        if (!board.isBound()) {
            layouts.bind(board);
        }
        AiContext c = context;
        c.world = world();
        c.agent = agent;
        c.board = board;
        c.events = events;
        c.mover = mover;
        if (b.random == null) {
            b.random = new RandomXS128(seed ^ (agent * 0x9E3779B97F4A7C15L) ^ 0x5DEECE66DL);
        }
        c.random = b.random;
        BehaviourTree wanted = b.tree == null ? null : trees.tree(b.tree);
        if (wanted != b.bound || b.restartRequested) {
            if (b.bound != null) {
                c.ints = b.ints;
                c.floats = b.floats;
                c.clock = b.clock;
                b.bound.abort(0, c);
            }
            bind(b, wanted);
        }
        if (b.bound == null || b.done) {
            return;
        }
        c.ints = b.ints;
        c.floats = b.floats;
        c.clock = b.clock;
        Status s = b.bound.tick(0, c, delta);
        b.clock += delta;
        if (s != Status.RUNNING) {
            b.last = s;
            b.done = !b.loop;
        }
    }

    private static void bind(Behaviour b, BehaviourTree tree) {
        b.bound = tree;
        b.boundId = tree == null ? null : tree.id();
        b.restartRequested = false;
        b.done = false;
        b.last = null;
        b.clock = 0f;
        if (tree == null) {
            return;
        }
        if (b.ints.length != tree.intCount) {
            b.ints = new int[tree.intCount];
        } else {
            java.util.Arrays.fill(b.ints, 0);
        }
        if (b.floats.length != tree.floatCount) {
            b.floats = new float[tree.floatCount];
        } else {
            java.util.Arrays.fill(b.floats, 0f);
        }
    }
}
