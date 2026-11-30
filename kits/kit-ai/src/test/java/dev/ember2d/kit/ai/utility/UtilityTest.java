package dev.ember2d.kit.ai.utility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.kit.ai.AiDataException;
import dev.ember2d.kit.ai.AiLibrary;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.kit.ai.ThinkSystem;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import dev.ember2d.kit.ai.tree.Behaviour;
import dev.ember2d.kit.ai.tree.BehaviourSystem;
import dev.ember2d.kit.ai.tree.TreeLibrary;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Utility AI: curves, scoring, stability, cooldowns, guards, tokens, variety, urgency (F-038, I-1020). */
class UtilityTest {

    static final class FakeAssets implements Assets {
        final Map<String, JsonValue> files = new LinkedHashMap<>();
        int generation;

        void put(String id, String json) {
            files.put(id, new JsonReader().parse(json));
        }

        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(files.get(id));
        }

        @Override
        public TextureRegion region(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return files.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return files.containsKey(id);
        }

        @Override
        public int generation() {
            return generation;
        }

        @Override
        public String path(String id) {
            return id + ".json";
        }
    }

    static final String SET = """
            {"version": 1, "board": "ai/u.board", "commitment": 0.2, "minSwitchSeconds": 0.5,
             "options": {
               "fight": {"tree": "ai/fight", "considerations": [{"input": "health", "range": [0, 1]}]},
               "flee":  {"tree": "ai/flee", "considerations": [{"input": "health", "range": [0, 1], "curve": "inverse"}]},
               "heal":  {"tree": "ai/heal", "cooldown": 2, "when": {"condition": "check", "slot": "kits", "above": 0},
                         "considerations": [{"input": "health", "range": [1, 0], "curve": "step", "at": 0.7},
                                            {"input": "health", "range": [1, 0]}]},
               "dodge": {"tree": "ai/dodge", "urgent": true, "considerations": [{"input": "grenade", "range": [0, 1]}]},
               "rush":  {"tree": "ai/rush", "token": "attack", "weight": 0.9,
                         "considerations": [{"input": "courage", "range": [0, 1]}]}}}
            """;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(1f / 60f);
    final FakeAssets assets = new FakeAssets();
    final ActionRegistry registry = new ActionRegistry();
    final AiLibrary layouts = new AiLibrary(assets);
    final TreeLibrary trees = new TreeLibrary(assets, registry);
    final OptionLibrary options = new OptionLibrary(assets, registry, layouts);
    final ThinkSystem think = new ThinkSystem(world, layouts, time, events);
    final UtilitySystem utility = new UtilitySystem(world, options, events);
    final BehaviourSystem behaviours = new BehaviourSystem(world, trees, layouts, time, events);
    final Set<String> denied = new HashSet<>();

    UtilityTest() {
        assets.put("ai/u.board", """
                {"version": 1, "slots": {"health": "float", "kits": "int", "grenade": "float", "courage": "float"}}
                """);
        assets.put("ai/u.options", SET);
        for (String t : List.of("fight", "flee", "dodge", "rush")) {
            assets.put("ai/" + t, "{\"version\": 1, \"root\": {\"action\": \"wait\", \"seconds\": 100}}");
        }
        assets.put("ai/heal", "{\"version\": 1, \"root\": {\"action\": \"wait\", \"seconds\": 0.5}}");
        think.setBudgetMillis(0f);
        think.addThinker(utility);
        world.addSystem(think);
        world.addSystem(utility);
        world.addSystem(behaviours);
        utility.setTokenGate(new TokenGate() {
            @Override
            public boolean available(World w, int agent, String token) {
                return !denied.contains(token);
            }

            @Override
            public boolean take(World w, int agent, String token) {
                return !denied.contains(token);
            }

            @Override
            public void release(World w, int agent, String token) {
            }
        });
    }

    int agent(float health) {
        int e = world.create();
        world.add(e, new Transform());
        world.add(e, new Brain()).options = "ai/u.options";
        Blackboard b = world.add(e, new Blackboard());
        b.layout = "ai/u.board";
        layouts.bind(b);
        b.set(b.key("health"), health);
        return e;
    }

    void seconds(float s) {
        int steps = Math.round(s * 60f);
        for (int i = 0; i < steps; i++) {
            world.runPhase(Phase.FIXED, time);
        }
    }

    Blackboard board(int e) {
        return world.get(e, Blackboard.class);
    }

    String chosen(int e) {
        return world.has(e, Choice.class) ? world.get(e, Choice.class).current() : null;
    }

    @Test
    void curvesMapZeroToOne() {
        JsonReader r = new JsonReader();
        List<String> p = new ArrayList<>();
        assertThat(Curve.parse(r.parse("{}"), "c", p).apply(0.3f)).isEqualTo(0.3f);
        assertThat(Curve.parse(r.parse("{\"curve\": \"inverse\"}"), "c", p).apply(0.3f)).isCloseTo(0.7f, within(1e-6f));
        assertThat(Curve.parse(r.parse("{\"curve\": \"quadratic\", \"exponent\": 3}"), "c", p).apply(0.5f))
                .isEqualTo(0.125f);
        assertThat(Curve.parse(r.parse("{\"curve\": \"logistic\"}"), "c", p).apply(0.5f)).isEqualTo(0.5f);
        assertThat(Curve.parse(r.parse("{\"curve\": \"step\", \"at\": 0.6}"), "c", p).apply(0.59f)).isZero();
        assertThat(Curve.parse(r.parse("{\"curve\": \"step\", \"at\": 0.6}"), "c", p).apply(0.6f)).isEqualTo(1f);
        assertThat(Curve.parse(r.parse("{\"curve\": \"bell\"}"), "c", p).apply(0.5f)).isEqualTo(1f);
        assertThat(Curve.parse(r.parse("{\"curve\": \"bell\"}"), "c", p).apply(0.75f))
                .isCloseTo((float) Math.exp(-1), within(1e-6f));
        Curve points = Curve.parse(r.parse("{\"curve\": {\"points\": [[0, 1], [0.5, 0.8], [1, 0.4]]}}"), "c", p);
        assertThat(points.apply(0.25f)).isCloseTo(0.9f, within(1e-6f));
        assertThat(points.apply(0.75f)).isCloseTo(0.6f, within(1e-6f));
        assertThat(points.apply(2f)).isCloseTo(0.4f, within(1e-6f));
        assertThat(p).isEmpty();
    }

    @Test
    void theBestOptionRunsItsTreeAndScoresAreCompensated() {
        int strong = agent(0.9f);
        int weak = agent(0.2f);
        seconds(0.3f);
        assertThat(chosen(strong)).isEqualTo("fight");
        assertThat(world.get(strong, Behaviour.class).tree).isEqualTo("ai/fight");
        assertThat(chosen(weak)).isEqualTo("flee");
        OptionScores s = world.get(weak, Choice.class).scores();
        assertThat(s.score("heal")).as("no kits: the guard holds it at 0").isZero();
        board(weak).set(board(weak).key("kits"), 1);
        world.get(weak, Choice.class).sinceSwitch = 10f;
        seconds(0.2f);
        // health 0.2: step(1 - 0.2 >= 0.7) = 1 and 1 - 0.2 = 0.8; two considerations: 0.8 + 0.2 x 0.5 x 0.8 = 0.88
        assertThat(world.get(weak, Choice.class).scores().score("heal")).isCloseTo(0.88f, within(1e-4f));
        assertThat(chosen(weak)).as("flee 0.8 with the commitment bonus, 0.96, still beats heal").isEqualTo("flee");
        board(weak).set(board(weak).key("health"), 0.35f);
        world.get(weak, Choice.class).sinceSwitch = 10f;
        seconds(0.2f);
        assertThat(world.get(weak, Choice.class).scores().score("heal")).as("health above 0.3").isZero();
        StringBuilder line = new StringBuilder();
        world.get(weak, Choice.class).scores().describe(line, 3);
        assertThat(line.toString()).startsWith("flee 0.");
    }

    @Test
    void commitmentAndTheMinimumTimeKeepAChoice() {
        int e = agent(0.55f);
        seconds(0.3f);
        assertThat(chosen(e)).isEqualTo("fight");
        board(e).set(board(e).key("health"), 0.47f);   // flee 0.53 < fight 0.47 x 1.2
        seconds(1f);
        assertThat(chosen(e)).as("commitment").isEqualTo("fight");
        board(e).set(board(e).key("health"), 0.3f);   // flee 0.7 > 0.36
        seconds(0.2f);
        assertThat(chosen(e)).isEqualTo("flee");
        board(e).set(board(e).key("health"), 0.9f);
        seconds(0.25f);
        assertThat(chosen(e)).as("within 0.5 s of switching").isEqualTo("flee");
        seconds(0.5f);
        assertThat(chosen(e)).isEqualTo("fight");
    }

    @Test
    void anEndedOptionCoolsDownAndTheAgentDecidesAtOnce() {
        int e = agent(0.25f);
        board(e).set(board(e).key("kits"), 1);
        seconds(0.3f);
        assertThat(chosen(e)).isEqualTo("heal");
        seconds(0.6f);   // the heal tree waits 0.5 s, then the agent decides again at once
        assertThat(chosen(e)).isEqualTo("flee");
        assertThat(world.get(e, Choice.class).scores().score("heal")).as("cooling down").isZero();
        seconds(2.2f);
        assertThat(world.get(e, Choice.class).scores().score("heal")).as("cooled down")
                .isCloseTo(0.84375f, within(1e-4f));
    }

    @Test
    void tokensAndUrgentOptions() {
        int e = agent(0.5f);
        board(e).set(board(e).key("courage"), 1f);   // rush 0.9 > fight 0.5
        denied.add("attack");
        seconds(0.3f);
        assertThat(chosen(e)).as("no attack token").isEqualTo("fight");
        denied.clear();
        world.get(e, Choice.class).sinceSwitch = 10f;
        seconds(0.3f);
        assertThat(chosen(e)).isEqualTo("rush");

        board(e).set(board(e).key("grenade"), 1f);
        world.runPhase(Phase.FIXED, time);
        assertThat(chosen(e)).as("urgent: within one step, not at the next think").isEqualTo("dodge");
    }

    @Test
    void varietyIsSeededAndNoOptionMeansIdle() {
        assets.put("ai/v.options", """
                {"version": 1, "random": 0.2, "options": {
                  "a": {"tree": "ai/fight", "considerations": [{"input": "health"}]},
                  "b": {"tree": "ai/flee", "considerations": [{"input": "health"}]},
                  "c": {"tree": "ai/rush", "weight": 0.95, "considerations": [{"input": "health"}]}}}
                """);
        List<String> first = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            int e = agent(0.8f);
            world.get(e, Brain.class).options = "ai/v.options";
        }
        seconds(0.3f);
        for (int e : world.family(Choice.class).entities().toArray()) {
            first.add(chosen(e));
        }
        assertThat(new HashSet<>(first)).as("several near-best options get picked").hasSizeGreaterThan(1);

        int idle = agent(0f);
        world.get(idle, Brain.class).options = "ai/v.options";
        seconds(0.3f);
        assertThat(world.get(idle, Choice.class).current()).isNull();
        assertThat(world.get(idle, Choice.class).idleReason()).isEqualTo("no option above 0");
        assertThat(world.get(idle, Behaviour.class).tree).isNull();
    }

    @Test
    void everyOptionProblemIsListedWithItsPath() {
        AiDataException e = catchThrowableOfType(AiDataException.class, () -> OptionSet.parse(new JsonReader().parse("""
                {"version": 1, "random": 2, "options": {
                   "a": {"considerations": [{"input": "nope"}, {"input": "health", "range": [1, 1]},
                                            {"input": "health", "curve": "wobbly"},
                                            {"input": "health", "curve": {"points": [[0, 1]]}}]},
                   "b": {"tree": "ai/x", "when": {"condition": "teleport"}, "considerations": []},
                   "c": {"tree": "ai/x", "urgent": "yes", "weight": -1, "considerations": [{"input": 3}]}}}
                """), "ai/bad", "ai/bad.json", registry, Set.of(), layouts.layout("ai/u.board")));
        assertThat(e.problems()).contains(
                "commitment and minSwitchSeconds must be >= 0, random 0 to 1",
                "options.a.tree: must name a behaviour tree asset",
                "options.a.considerations[0].input: \"nope\" is neither a registered input nor a slot of ai/u.board",
                "options.a.considerations[1].range: must be [from, to] with from != to",
                "options.a.considerations[2].curve: must be linear, inverse, quadratic, logistic, step, bell or "
                        + "{\"points\": [[x, y], ...]}",
                "options.a.considerations[3].curve.points: must be at least two [x, y] pairs",
                "options.b.considerations: must be a non-empty array",
                "options.c.urgent: must be true or false",
                "options.c: weight and cooldown must be >= 0",
                "options.c.considerations[0].input: must name an input or blackboard slot");
        assertThat(e.problems()).anyMatch(p -> p.startsWith("options.b.when: must be {\"condition\": name"));
    }

    @Test
    void customInputsAndNoAllocationForTwoHundredAgents() {
        options.input("courage", c -> 0.75f);
        int e = agent(0.2f);
        seconds(0.3f);
        assertThat(world.get(e, Choice.class).scores().score("rush")).isCloseTo(0.9f * 0.75f, within(1e-5f));
        for (int i = 0; i < 200; i++) {
            agent(i / 200f);
        }
        seconds(3f);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long before = mx.getThreadAllocatedBytes(tid);
        seconds(10f);
        assertThat(mx.getThreadAllocatedBytes(tid) - before).as("bytes over 600 steps of 200 deciding agents")
                .isLessThan(16 * 1024);
    }
}
