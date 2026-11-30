package dev.ember2d.kit.ai.utility;

import com.badlogic.gdx.math.RandomXS128;
import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.BlackboardLayout;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.kit.ai.Thinker;
import dev.ember2d.kit.ai.tree.AiContext;
import dev.ember2d.kit.ai.tree.Behaviour;
import java.util.Objects;

/**
 * Utility AI (F-038): picks each agent's option from its {@link Brain#options} set and runs the option's tree on its
 * {@link Behaviour}. Add it twice: as a {@link Thinker} to the {@code ThinkSystem} (decides at the think rate) and as
 * a system to the world (every fixed step it keeps the clocks, decides again at once when the running option's tree
 * ended, and lets urgent options preempt). The agent gets a {@link Choice} and a {@link Behaviour} if it lacks them.
 * Deterministic for a seed; allocation-free once the agents have their components.
 */
@PublicApi
public final class UtilitySystem extends EntitySystem implements Thinker {

    private final OptionLibrary options;
    private final EventBus events;
    private final AiContext context = new AiContext();
    private TokenGate gate;
    private long seed;

    public UtilitySystem(World world, OptionLibrary options, EventBus events) {
        super(Phase.FIXED, world.family(Brain.class, Blackboard.class, Choice.class, Behaviour.class));
        this.options = Objects.requireNonNull(options, "options");
        this.events = Objects.requireNonNull(events, "events");
    }

    /** The token limits (squads, I-1030); without one, options with a token are always allowed. */
    public void setTokenGate(TokenGate gate) {
        this.gate = gate;
    }

    public void setSeed(long seed) {
        this.seed = seed;
    }

    /**
     * Forces an agent's option (debugging), or back to scoring with null; takes effect at the agent's next decision.
     *
     * @throws IllegalArgumentException for an option its set does not have
     */
    public void force(int agent, String option) {
        Choice c = world().get(agent, Choice.class);
        if (c == null || c.set == null) {
            throw new IllegalArgumentException("Agent " + agent + " has not chosen yet");
        }
        if (option == null) {
            c.forced = -1;
            return;
        }
        for (int i = 0; i < c.set.size(); i++) {
            if (c.set.name(i).equals(option)) {
                c.forced = i;
                c.sinceSwitch = Float.MAX_VALUE;
                return;
            }
        }
        throw new IllegalArgumentException("No option \"" + option + "\" in " + c.set.id());
    }

    // ---- the think rate --------------------------------------------------------------------------

    @Override
    public void think(World world, int agent, Brain brain, Blackboard board, float delta) {
        if (brain.options == null) {
            return;
        }
        Choice choice = world.has(agent, Choice.class) ? world.get(agent, Choice.class) : world.add(agent, new Choice());
        Behaviour behaviour = world.has(agent, Behaviour.class) ? world.get(agent, Behaviour.class)
                : world.add(agent, new Behaviour());
        decide(world, agent, brain, board, choice, behaviour, false);
    }

    // ---- every fixed step ------------------------------------------------------------------------

    @Override
    protected void begin() {
        options.checkReload();
    }

    @Override
    protected void process(int agent, float delta) {
        World world = world();
        Brain brain = world.get(agent, Brain.class);
        Choice choice = world.get(agent, Choice.class);
        Behaviour behaviour = world.get(agent, Behaviour.class);
        choice.clock += delta;
        choice.sinceSwitch += delta;
        if (brain.options == null || choice.set == null) {
            return;
        }
        Blackboard board = world.get(agent, Blackboard.class);
        if (choice.current >= 0 && ended(choice, behaviour)) {
            decide(world, agent, brain, board, choice, behaviour, false);
        } else if (choice.set.hasUrgent) {
            decide(world, agent, brain, board, choice, behaviour, true);
        }
    }

    private static boolean ended(Choice c, Behaviour b) {
        return b.isDone() || !c.set.trees[c.current].equals(b.tree);
    }

    // ---- deciding --------------------------------------------------------------------------------

    private void decide(World world, int agent, Brain brain, Blackboard board, Choice c, Behaviour b,
            boolean urgentOnly) {
        OptionSet set = options.set(brain.options);
        if (c.set != set) {
            bind(c, set, agent);
        }
        if (c.current >= 0 && ended(c, b)) {
            leave(world, agent, c);
        }
        context.set(world, agent, board, events, c.random);
        int n = set.size();
        float[] scores = c.scores.scores;
        if (urgentOnly) {
            // between thinks: only urgent options are scored; one beats the running option's last score (without
            // the commitment bonus) and takes over at once
            float bar = c.current >= 0 ? c.currentRaw : 0f;
            int urgent = -1;
            for (int i = 0; i < n; i++) {
                if (set.urgent[i] && i != c.current) {
                    float s = score(set, i, board, c);
                    scores[i] = s;
                    if (s > bar && (urgent < 0 || s > scores[urgent])) {
                        urgent = i;
                    }
                }
            }
            if (urgent >= 0) {
                enter(world, agent, c, b, urgent);
            }
            return;
        }
        int best = -1;
        for (int i = 0; i < n; i++) {
            float s = score(set, i, board, c);
            if (i == c.current) {
                c.currentRaw = s;
                s *= 1f + set.commitment;
            }
            scores[i] = s;
            if (s > 0f && (best < 0 || s > scores[best])) {
                best = i;
            }
        }
        if (best < 0 && c.forced >= 0) {
            best = c.forced;
        }
        if (best < 0) {
            if (c.current >= 0) {
                leave(world, agent, c);
            }
            b.tree = null;
            c.scores.chosen = null;
            c.idleReason = "no option above 0";
            return;
        }
        c.idleReason = null;
        if (set.random > 0f) {
            best = pickNear(scores, best, set.random, c.random);
        }
        if (c.forced >= 0) {
            best = c.forced;
        }
        if (c.current >= 0 && best != c.current && c.sinceSwitch < set.minSwitchSeconds && !set.urgent[best]) {
            return;   // committed for a while
        }
        if (best != c.current) {
            enter(world, agent, c, b, best);
        }
    }

    private float score(OptionSet set, int i, Blackboard board, Choice c) {
        if (c.clock < c.readyAt[i]) {
            return 0f;
        }
        String token = set.tokens[i];
        if (token != null && gate != null && !gate.available(context.world(), context.agent(), token)) {
            return 0f;
        }
        if (set.when[i] != null && !set.when[i].test(context.withParams(set.whenParams[i]))) {
            return 0f;
        }
        String[] inputs = set.inputs[i];
        int k = inputs.length;
        float compensation = 1f - 1f / k;
        float product = 1f;
        for (int j = 0; j < k; j++) {
            float raw = read(inputs[j], board);
            float min = set.mins[i][j];
            float x = (raw - min) / (set.maxes[i][j] - min);
            float s = set.curves[i][j].apply(x);
            s += (1f - s) * compensation * s;
            product *= s;
            if (product == 0f) {
                break;
            }
        }
        return set.weights[i] * product;
    }

    private float read(String input, Blackboard board) {
        Input custom = options.inputFor(input);
        if (custom != null) {
            return custom.read(context);
        }
        int key = board.key(input);
        return key == BlackboardLayout.NO_KEY ? 0f : board.number(key);
    }

    private static int pickNear(float[] scores, int best, float margin, RandomXS128 random) {
        float floor = scores[best] * (1f - margin);
        float total = 0f;
        for (float s : scores) {
            if (s >= floor && s > 0f) {
                total += s;
            }
        }
        float r = random.nextFloat() * total;
        for (int i = 0; i < scores.length; i++) {
            if (scores[i] >= floor && scores[i] > 0f) {
                r -= scores[i];
                if (r <= 0f) {
                    return i;
                }
            }
        }
        return best;
    }

    private void enter(World world, int agent, Choice c, Behaviour b, int option) {
        String from = c.current >= 0 ? c.set.name(c.current) : "-";
        if (c.current >= 0) {
            leave(world, agent, c);
        }
        String token = c.set.tokens[option];
        if (token != null && gate != null) {
            if (!gate.take(world, agent, token)) {
                return;
            }
            c.heldToken = token;
        }
        c.record(Math.round(c.clock * 100f) / 100f + " s: " + from + " -> " + c.set.name(option) + " (" + Math.round(c.scores.scores[option] * 100f) / 100f + ")");
        c.current = option;
        c.currentRaw = c.scores.scores[option];
        c.sinceSwitch = 0f;
        c.scores.chosen = c.set.name(option);
        b.tree = c.set.trees[option];
        b.loop = false;
        b.restart();
    }

    private void leave(World world, int agent, Choice c) {
        c.readyAt[c.current] = c.clock + c.set.cooldowns[c.current];
        if (c.heldToken != null && gate != null) {
            gate.release(world, agent, c.heldToken);
        }
        c.heldToken = null;
        c.current = -1;
        c.scores.chosen = null;
    }

    private void bind(Choice c, OptionSet set, int agent) {
        c.set = set;
        c.readyAt = new float[set.size()];
        c.scores.names = set.names;
        c.scores.scores = new float[set.size()];
        c.scores.chosen = null;
        c.current = -1;
        if (c.random == null) {
            c.random = new RandomXS128(seed ^ (agent * 0xC2B2AE3D27D4EB4FL) ^ 0x2545F4914F6CDD1DL);
        }
    }
}
