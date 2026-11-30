package dev.ember2d.kit.ai.tree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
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
import dev.ember2d.kit.ai.Sight;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Behaviour trees: composites, decorators, aborts, data, built-in leaves (F-038, I-1010). */
class TreeTest {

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

    /** Records start, update and abort as "name:start" and so on; succeeds after "ticks" updates (fails if "fail"). */
    final class Probe implements Action {
        @Override
        public int intSlots() {
            return 1;
        }

        @Override
        public void start(AiContext c) {
            log.add(c.paramString("name") + ":start");
            c.setIntState(0, 0);
        }

        @Override
        public Status update(AiContext c, float delta) {
            int n = c.intState(0) + 1;
            c.setIntState(0, n);
            log.add(c.paramString("name") + ":" + n);
            if (n < c.param("ticks", 1f)) {
                return Status.RUNNING;
            }
            return c.param("fail") != 0f ? Status.FAILURE : Status.SUCCESS;
        }

        @Override
        public void abort(AiContext c) {
            log.add(c.paramString("name") + ":abort");
        }
    }

    final List<String> log = new ArrayList<>();
    final Set<String> flags = new HashSet<>();
    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(1f / 60f);
    final FakeAssets assets = new FakeAssets();
    final ActionRegistry registry = new ActionRegistry()
            .action("probe", Probe::new)
            .condition("flag", () -> c -> flags.contains(c.paramString("name")));
    final TreeLibrary trees = new TreeLibrary(assets, registry);
    final AiLibrary layouts = new AiLibrary(assets);
    final BehaviourSystem system = new BehaviourSystem(world, trees, layouts, time, events);
    final List<Object> delivered = new ArrayList<>();

    TreeTest() {
        assets.put("ai/test.board", """
                {"version": 1, "slots": {"hp": "float", "ammo": "int", "alert": "bool", "goal": "point",
                                         "foe": "entity", "other": "entity"}}
                """);
        world.addSystem(system);
        events.onGlobal(AiSignal.class, delivered::add);
        events.onGlobal(Say.class, delivered::add);
        events.beginFrame();
    }

    private final Map<String, String> ids = new LinkedHashMap<>();

    /** An agent running this tree JSON (one asset per distinct tree; the first is "ai/t"). */
    int agent(String treeJson) {
        String id = ids.computeIfAbsent(treeJson, k -> ids.isEmpty() ? "ai/t" : "ai/t" + ids.size());
        assets.put(id, treeJson);
        int e = world.create();
        world.add(e, new Transform());
        world.add(e, new Blackboard()).layout = "ai/test.board";
        world.add(e, new Behaviour()).tree = id;
        return e;
    }

    void ticks(int n) {
        for (int i = 0; i < n; i++) {
            world.runPhase(Phase.FIXED, time);
            events.flush();
        }
    }

    static String probe(String name, int ticks) {
        return "{\"action\": \"probe\", \"name\": \"" + name + "\", \"ticks\": " + ticks + "}";
    }

    static String tree(String root) {
        return "{\"version\": 1, \"root\": " + root + "}";
    }

    @Test
    void aSequenceRunsChildrenInOrderAndStopsAtAFailure() {
        int e = agent(tree("{\"sequence\": [" + probe("a", 2) + ", "
                + "{\"action\": \"probe\", \"name\": \"b\", \"fail\": true}, " + probe("c", 1) + "]}"));
        world.get(e, Behaviour.class).loop = false;
        ticks(3);
        assertThat(log).containsExactly("a:start", "a:1", "a:2", "b:start", "b:1");
        assertThat(world.get(e, Behaviour.class).lastStatus()).isEqualTo(Status.FAILURE);
        assertThat(world.get(e, Behaviour.class).isDone()).isTrue();
        ticks(2);
        assertThat(log).hasSize(5);
    }

    @Test
    void aSelectorStopsAtTheFirstSuccessAndLoops() {
        agent(tree("{\"selector\": [{\"action\": \"probe\", \"name\": \"a\", \"fail\": true}, " + probe("b", 1) + ", "
                + probe("c", 1) + "]}"));
        ticks(2);
        assertThat(log).containsExactly("a:start", "a:1", "b:start", "b:1", "a:start", "a:1", "b:start", "b:1");
    }

    @Test
    void parallelPoliciesAndAbortingTheRest() {
        int e = agent(tree("{\"parallel\": [" + probe("fast", 2) + ", " + probe("slow", 5) + "], \"policy\": \"one\"}"));
        world.get(e, Behaviour.class).loop = false;
        ticks(2);
        assertThat(log).containsExactly("fast:start", "fast:1", "slow:start", "slow:1", "fast:2", "slow:2",
                "slow:abort");
        assertThat(world.get(e, Behaviour.class).lastStatus()).isEqualTo(Status.SUCCESS);

        log.clear();
        int all = agent(tree("{\"parallel\": [" + probe("fast", 2) + ", " + probe("slow", 3) + "]}"));
        world.get(all, Behaviour.class).loop = false;
        ticks(3);
        assertThat(log).containsSubsequence("fast:2", "slow:3");
        assertThat(world.get(all, Behaviour.class).lastStatus()).isEqualTo(Status.SUCCESS);
    }

    @Test
    void theRandomSelectorIsSeededPerAgent() {
        String json = tree("{\"random\": [" + probe("a", 1) + ", " + probe("b", 1) + ", " + probe("c", 1) + "]}");
        List<String> firsts = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            agent(json);
        }
        ticks(1);
        for (String line : log) {
            if (line.endsWith(":1")) {
                firsts.add(line);
            }
        }
        assertThat(firsts).hasSize(12);
        assertThat(new HashSet<>(firsts)).as("different agents start differently").hasSizeGreaterThan(1);
        List<String> again = new ArrayList<>(log);
        log.clear();
        World other = new World(false);
        BehaviourSystem twin = new BehaviourSystem(other, trees, layouts, time, events);
        other.addSystem(twin);
        for (int i = 0; i < 12; i++) {
            int e = other.create();
            other.add(e, new Transform());
            other.add(e, new Blackboard()).layout = "ai/test.board";
            other.add(e, new Behaviour()).tree = "ai/t";
        }
        other.runPhase(Phase.FIXED, time);
        assertThat(log).as("the same seed, the same choices").isEqualTo(again);
    }

    @Test
    void decoratorsInvertSucceedRepeatAndRetry() {
        int inv = agent(tree("{\"invert\": {\"action\": \"probe\", \"name\": \"x\", \"fail\": true}}"));
        world.get(inv, Behaviour.class).loop = false;
        int rep = agent(tree("{\"repeat\": 3, \"child\": " + probe("r", 1) + "}"));
        world.get(rep, Behaviour.class).loop = false;
        ticks(5);
        assertThat(world.get(inv, Behaviour.class).lastStatus()).isEqualTo(Status.SUCCESS);
        assertThat(log.stream().filter(l -> l.equals("r:1")).count()).as("three runs, one per tick").isEqualTo(3);
        assertThat(world.get(rep, Behaviour.class).lastStatus()).isEqualTo(Status.SUCCESS);

        log.clear();
        int retry = agent(tree("{\"retry\": 2, \"child\": {\"action\": \"probe\", \"name\": \"f\", \"fail\": true}}"));
        world.get(retry, Behaviour.class).loop = false;
        int succeed = agent(tree("{\"succeed\": {\"action\": \"probe\", \"name\": \"g\", \"fail\": true}}"));
        world.get(succeed, Behaviour.class).loop = false;
        int forever = agent(tree("{\"repeat\": \"forever\", \"child\": " + probe("h", 1) + "}"));
        ticks(10);
        assertThat(world.get(retry, Behaviour.class).lastStatus()).isEqualTo(Status.FAILURE);
        assertThat(log.stream().filter(l -> l.equals("f:1")).count()).isEqualTo(2);
        assertThat(world.get(succeed, Behaviour.class).lastStatus()).isEqualTo(Status.SUCCESS);
        assertThat(world.get(forever, Behaviour.class).lastStatus()).isNull();
        assertThat(log.stream().filter(l -> l.equals("h:1")).count()).isEqualTo(10);
    }

    @Test
    void cooldownTimeoutAndGuardAbort() {
        // cooldown: the child runs, then the node fails for 0.5 s
        int cd = agent(tree("{\"selector\": [{\"cooldown\": 0.5, \"child\": " + probe("c", 1) + "}, "
                + probe("else", 1) + "]}"));
        ticks(31);   // half a second and a tick
        assertThat(log.stream().filter(l -> l.equals("c:1")).count()).isEqualTo(2);
        assertThat(log.stream().filter(l -> l.equals("else:1")).count()).isEqualTo(29);
        world.destroy(cd);
        ticks(1);

        log.clear();
        int to = agent(tree("{\"timeout\": 0.1, \"child\": " + probe("t", 100) + "}"));
        world.get(to, Behaviour.class).loop = false;
        ticks(10);
        assertThat(log).contains("t:abort");
        assertThat(world.get(to, Behaviour.class).lastStatus()).isEqualTo(Status.FAILURE);

        log.clear();
        flags.add("go");
        int g = agent(tree("{\"guard\": \"flag\", \"name\": \"go\", \"child\": " + probe("w", 100) + "}"));
        world.get(g, Behaviour.class).loop = false;
        ticks(3);
        flags.remove("go");
        ticks(1);
        assertThat(log).containsExactly("w:start", "w:1", "w:2", "w:3", "w:abort");
        assertThat(world.get(g, Behaviour.class).lastStatus()).isEqualTo(Status.FAILURE);
    }

    @Test
    void switchingOrReloadingATreeAbortsWhatRuns() {
        int e = agent(tree(probe("long", 100)));
        ticks(2);
        assets.put("ai/other", tree(probe("next", 1)));
        world.get(e, Behaviour.class).tree = "ai/other";
        ticks(1);
        assertThat(log).containsExactly("long:start", "long:1", "long:2", "long:abort", "next:start", "next:1");

        log.clear();
        world.get(e, Behaviour.class).tree = "ai/t";
        ticks(1);
        assets.put("ai/t", tree(probe("reloaded", 1)));
        assets.generation++;
        ticks(1);
        assertThat(log).containsExactly("long:start", "long:1", "long:abort", "reloaded:start", "reloaded:1");

        log.clear();
        world.get(e, Behaviour.class).restart();
        ticks(1);
        assertThat(log).containsExactly("reloaded:start", "reloaded:1");
        world.get(e, Behaviour.class).tree = null;
        ticks(1);
        assertThat(world.get(e, Behaviour.class).running()).isNull();
    }

    @Test
    void everyTreeProblemIsListedWithItsPath() {
        AiDataException e = catchThrowableOfType(AiDataException.class, () -> BehaviourTree.parse(new JsonReader().parse("""
                {"version": 1, "root": {"sequence": [
                   {"action": "jump"},
                   {"action": "wait"},
                   {"selector": []},
                   {"repeat": -2, "child": {"condition": "check", "slot": "hp"}},
                   {"guard": "flag"},
                   {"action": "move_to"},
                   {"sequence": [], "selector": []},
                   {"cooldown": 1, "child": {"action": "wait", "seconds": [1]}},
                   {"parallel": [{"action": "wait", "seconds": 1}], "policy": "some"},
                   {"foo": 1}]}}
                """), "ai/bad", "ai/bad.json", registry));
        assertThat(e.getMessage()).startsWith("Bad AI data ai/bad.json:");
        assertThat(e.problems()).anyMatch(p -> p.startsWith("root.sequence[0].action: unknown action \"jump\""));
        assertThat(e.problems()).contains(
                "root.sequence[1]: needs a number parameter \"seconds\"",
                "root.sequence[2].selector: must be a non-empty array of nodes",
                "root.sequence[3].repeat: must be a number > 0 or \"forever\" (times)",
                "root.sequence[3].child: needs \"is\", \"above\", \"below\" or \"equals\"",
                "root.sequence[4].child: is missing",
                "root.sequence[5]: needs \"target\" (a point or entity slot) or \"x\" and \"y\"",
                "root.sequence[6]: has both \"sequence\" and \"selector\"; one kind per node",
                "root.sequence[7].child.seconds: parameters must be numbers, booleans or strings",
                "root.sequence[8].policy: must be \"one\" or \"all\"");
        assertThat(e.problems()).anyMatch(p -> p.startsWith("root.sequence[9]: names no kind"));
        assertThatThrownBy(() -> trees.tree("ai/ghost")).hasMessageContaining("no JSON asset \"ai/ghost\"");
    }

    @Test
    void builtInLeaves() {
        Map<Integer, Vector2> targets = new LinkedHashMap<>();
        int[] stops = {0};
        system.setMover(new Mover() {
            @Override
            public void moveTo(int agent, float x, float y, float speedScale) {
                targets.put(agent, new Vector2(x, y));
            }

            @Override
            public boolean arrived(int agent) {
                Vector2 t = targets.get(agent);
                return t != null && world.get(agent, Transform.class).position.epsilonEquals(t, 0.01f);
            }

            @Override
            public void stop(int agent) {
                stops[0]++;
            }
        });
        int e = agent(tree("""
                {"sequence": [
                   {"action": "set", "slot": "hp", "value": 0.25},
                   {"action": "set", "slot": "ammo", "value": 7},
                   {"action": "set", "slot": "alert", "value": true},
                   {"action": "set", "slot": "goal", "x": 4, "y": 2},
                   {"action": "set", "slot": "foe", "from": "other"},
                   {"condition": "check", "slot": "hp", "below": 0.5},
                   {"condition": "check", "slot": "alert", "is": true},
                   {"condition": "check", "slot": "foe", "is": true},
                   {"action": "face", "target": "goal"},
                   {"action": "move_to", "target": "goal", "speed": 2},
                   {"action": "wait", "seconds": 0.1},
                   {"action": "emit", "name": "shoot"},
                   {"action": "say", "text": "Halt!"}]}
                """));
        world.add(e, new Sight());
        Behaviour b = world.get(e, Behaviour.class);
        b.loop = false;
        ticks(1);
        Blackboard board = world.get(e, Blackboard.class);
        int other = world.create();
        board.setEntity(board.key("other"), other);
        ticks(1);
        assertThat(b.lastStatus()).as("check foe failed the first time: foe was not set").isEqualTo(Status.FAILURE);
        b.restart();
        ticks(1);
        assertThat(board.getFloat(board.key("hp"))).isEqualTo(0.25f);
        assertThat(board.getInt(board.key("ammo"))).isEqualTo(7);
        assertThat(board.getEntity(board.key("foe"))).isEqualTo(other);
        assertThat(world.get(e, Sight.class).facing.angleDeg()).isCloseTo(26.565f, within(0.01f));
        assertThat(targets.get(e)).isEqualTo(new Vector2(4f, 2f));
        ticks(3);
        assertThat(b.lastStatus()).as("still moving").isNull();
        world.get(e, Transform.class).teleport(4f, 2f);
        ticks(10);
        assertThat(b.lastStatus()).isEqualTo(Status.SUCCESS);
        assertThat(delivered).containsExactly(new AiSignal(e, "shoot"), new Say(e, "Halt!", 2f));

        assets.put("ai/follow", tree("{\"action\": \"move_to\", \"target\": \"foe\"}"));
        world.add(other, new Transform()).teleport(9f, 9f);
        b.tree = "ai/follow";
        ticks(1);
        assertThat(targets.get(e)).isEqualTo(new Vector2(9f, 9f));
        world.get(other, Transform.class).teleport(1f, 9f);
        ticks(20);
        assertThat(targets.get(e)).as("follows the entity").isEqualTo(new Vector2(1f, 9f));
        b.tree = null;
        ticks(1);
        assertThat(stops[0]).as("aborted: the mover stopped").isEqualTo(1);
    }

    @Test
    void tickingTwoHundredTreesAllocatesNothing() {
        String json = tree("""
                {"repeat": "forever", "child": {"selector": [
                   {"guard": "check", "slot": "alert", "is": true, "child": {"action": "wait", "seconds": 0.2}},
                   {"sequence": [{"action": "set", "slot": "hp", "value": 1}, {"action": "wait", "seconds": 0.1},
                                 {"random": [{"action": "wait", "seconds": 0.05}, {"timeout": 1, "child":
                                    {"cooldown": 0.3, "child": {"action": "set", "slot": "alert", "value": true}}}]}]}]}}
                """);
        for (int i = 0; i < 200; i++) {
            agent(json);
        }
        ticks(120);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long before = mx.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 600; i++) {
            world.runPhase(Phase.FIXED, time);
        }
        assertThat(mx.getThreadAllocatedBytes(tid) - before).as("bytes over 600 ticks of 200 trees")
                .isLessThan(16 * 1024);
    }
}
