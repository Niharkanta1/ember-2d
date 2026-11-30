package dev.ember2d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import java.lang.management.ManagementFactory;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Thinking at a rate, staggered, within a budget (F-038, I-1000). */
class ThinkSystemTest {

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(1f / 60f);
    final AiFixtures.FakeAssets assets = AiFixtures.assets();
    final AiLibrary library = new AiLibrary(assets);
    final ThinkSystem think = new ThinkSystem(world, library, time, events);
    final Map<Integer, Integer> thoughts = new HashMap<>();

    ThinkSystemTest() {
        think.setBudgetMillis(0f);
        think.addThinker((w, agent, brain, board, delta) -> thoughts.merge(agent, 1, Integer::sum));
        world.addSystem(think);
    }

    void steps(int n) {
        for (int i = 0; i < n; i++) {
            world.runPhase(Phase.FIXED, time);
        }
    }

    int agent() {
        int e = world.create();
        world.add(e, new Brain());
        world.add(e, new Blackboard()).layout = "ai/soldier.board";
        return e;
    }

    @Test
    void agentsThinkAtTheirRateStaggered() {
        int[] agents = new int[60];
        for (int i = 0; i < agents.length; i++) {
            agents[i] = agent();
        }
        world.get(agents[0], Brain.class).thinkHz = 2f;
        steps(60);   // one second
        assertThat(thoughts.get(agents[0])).isBetween(1, 2);
        for (int i = 1; i < agents.length; i++) {
            assertThat(thoughts.get(agents[i])).as("8 Hz").isBetween(7, 8);
        }
        assertThat(world.get(agents[1], Blackboard.class).isBound()).as("bound on the first step").isTrue();
        // staggered: in any step only some agents think
        int most = 0;
        for (int s = 0; s < 30; s++) {
            steps(1);
            most = Math.max(most, think.thinksLastStep());
        }
        assertThat(most).as("of 60 agents at 8 Hz in a 60 Hz step").isLessThan(30);
    }

    @Test
    void theSensesRunBeforeTheThinkersWithTheTimeSinceTheLastThink() {
        StringBuilder order = new StringBuilder();
        float[] seen = new float[1];
        World other = new World(false);
        ThinkSystem own = new ThinkSystem(other, library, time, events);
        own.setBudgetMillis(0f);
        own.addSense((w, a, b, d) -> order.append('s'));
        own.addThinker((w, a, brain, b, d) -> {
            order.append('t');
            seen[0] = d;
        });
        other.addSystem(own);
        int e = other.create();
        other.add(e, new Brain()).thinkHz = 4f;
        other.add(e, new Blackboard()).layout = "ai/soldier.board";
        for (int i = 0; i < 60; i++) {
            other.runPhase(Phase.FIXED, time);
        }
        assertThat(order.toString()).startsWith("st").doesNotContain("ss").doesNotContain("tt");
        assertThat(seen[0]).isCloseTo(0.25f, org.assertj.core.api.Assertions.within(1e-4f));
    }

    @Test
    void theBudgetDefersAgentsToTheNextStep() {
        long[] clock = {0L};
        think.setNanoClock(() -> clock[0]);
        think.setBudgetMillis(1f);
        think.addSense((w, a, b, d) -> clock[0] += 400_000L);   // each think costs 0.4 ms
        for (int i = 0; i < 40; i++) {
            Brain b = world.get(agent(), Brain.class);
            b.thinkHz = 60f;   // everyone is due every step
        }
        steps(1);
        assertThat(think.thinksLastStep()).as("0.4 + 0.4 + 0.4 > 1 ms").isEqualTo(3);
        assertThat(think.deferredLastStep()).isEqualTo(37);
        assertThat(think.millisLastStep()).isEqualTo(1.2f);
        for (int i = 0; i < 20; i++) {
            steps(1);
        }
        assertThat(thoughts.values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(63);
        assertThat(thoughts).as("every agent got its turn").hasSize(40);
        assertThatThrownBy(() -> think.setBudgetMillis(-1f)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aHotReloadedLayoutIsBoundAgain() {
        int e = agent();
        steps(1);
        Blackboard board = world.get(e, Blackboard.class);
        assertThat(board.key("fear")).isEqualTo(BlackboardLayout.NO_KEY);
        assets.put("ai/soldier.board", "{\"version\": 1, \"slots\": {\"fear\": \"float\"}}");
        assets.generation++;
        steps(1);
        assertThat(board.key("fear")).isNotEqualTo(BlackboardLayout.NO_KEY);
    }

    @Test
    void aMissingLayoutStopsWithItsName() {
        int e = world.create();
        world.add(e, new Brain());
        world.add(e, new Blackboard()).layout = "ai/ghost.board";
        assertThatThrownBy(() -> steps(1)).hasMessageContaining("ai/ghost.board");
    }

    @Test
    void thinkingTwoHundredAgentsWithEverySenseAllocatesNothing() {
        // its own world: this test class's thinker boxes counts into a map
        TileGrid grid = new TileGrid(64, 64, 1f, 1f);
        World measured = new World(false);
        ThinkSystem clean = new ThinkSystem(measured, library, time, events);
        clean.setBudgetMillis(0f);
        clean.addSense(new SightSense(new TileLineOfSight(grid))).addSense(new HearingSense(measured, events))
                .addSense(new DamageSense(measured, events)).addSense(new SelfSense().add("health", SelfSense.health()));
        measured.addSystem(clean);
        for (int i = 0; i < 200; i++) {
            AiFixtures.soldier(measured, library, (i % 20) * 3f + 1f, (i / 20) * 3f + 1f);
            AiFixtures.body(measured, 2, (i % 20) * 3f + 2f, (i / 20) * 3f + 2f);
        }
        for (int i = 0; i < 120; i++) {
            measured.runPhase(Phase.FIXED, time);
        }
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long before = mx.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 600; i++) {   // ten seconds, about 16,000 thinks
            measured.runPhase(Phase.FIXED, time);
        }
        long allocated = mx.getThreadAllocatedBytes(tid) - before;
        assertThat(allocated).as("bytes over 600 steps of 200 agents").isLessThan(16 * 1024);
        assertThat(clean.thinksLastStep()).isPositive();
    }
}
