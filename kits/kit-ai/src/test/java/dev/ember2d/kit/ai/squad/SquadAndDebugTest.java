package dev.ember2d.kit.ai.squad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.debug.DebugOverlay;
import dev.ember2d.debug.DebugPanelUi;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.kit.ai.AiLibrary;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.kit.ai.Sight;
import dev.ember2d.kit.ai.SightSense;
import dev.ember2d.kit.ai.ThinkSystem;
import dev.ember2d.kit.ai.TileLineOfSight;
import dev.ember2d.kit.ai.debug.AiDebugPanel;
import dev.ember2d.kit.ai.debug.AiDebugSystem;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import dev.ember2d.kit.ai.tree.Behaviour;
import dev.ember2d.kit.ai.tree.BehaviourSystem;
import dev.ember2d.kit.ai.tree.TreeLibrary;
import dev.ember2d.kit.ai.utility.Choice;
import dev.ember2d.kit.ai.utility.OptionLibrary;
import dev.ember2d.kit.ai.utility.UtilitySystem;
import dev.ember2d.kit.common.Health;
import dev.ember2d.kit.common.Team;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Squads, tokens, shared memory and the debug view and panel (F-038, I-1030). */
class SquadAndDebugTest {

    static final class FakeAssets implements Assets {
        final Map<String, JsonValue> files = new LinkedHashMap<>();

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
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(1f / 60f);
    final FakeAssets assets = new FakeAssets();
    final ActionRegistry registry = new ActionRegistry();
    final AiLibrary layouts = new AiLibrary(assets);
    final TreeLibrary trees = new TreeLibrary(assets, registry);
    final OptionLibrary options = new OptionLibrary(assets, registry, layouts);
    final ThinkSystem think = new ThinkSystem(world, layouts, time, events);
    final Squads squads = new Squads(world, time);
    final UtilitySystem utility = new UtilitySystem(world, options, events);
    final DebugOverlay overlay = new DebugOverlay(true, true);

    SquadAndDebugTest() {
        assets.put("ai/s.board", """
                {"version": 1, "slots": {"courage": "float", "see_target": "entity", "see_visible": "bool",
                  "see_point": "point", "see_age": "float", "squad_threat": "entity", "squad_point": "point",
                  "squad_age": "float", "cover_point": "point"}}
                """);
        assets.put("ai/s.options", """
                {"version": 1, "options": {
                   "attack": {"tree": "ai/wait", "token": "attack", "considerations": [{"input": "courage"}]},
                   "hold":   {"tree": "ai/wait", "weight": 0.5, "considerations": [{"input": "courage"}]}}}
                """);
        assets.put("ai/wait", "{\"version\": 1, \"root\": {\"sequence\": [{\"action\": \"wait\", \"seconds\": 100}]}}");
        squads.define("attack", 2, 0f).define("grenade", 1, 5f);
        think.setBudgetMillis(0f);
        think.addSense(new SightSense(new TileLineOfSight(new dev.ember2d.collision.TileGrid(40, 40, 1f, 1f))));
        think.addSense(new SquadSense(squads));
        think.addThinker(utility);
        utility.setTokenGate(squads);
        world.addSystem(squads);
        world.addSystem(think);
        world.addSystem(utility);
        world.addSystem(new BehaviourSystem(world, trees, layouts, time, events));
        world.addSystem(new AiDebugSystem(world, overlay));
    }

    int member(String squad, float x) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f);
        world.add(e, new Team()).id = 1;
        world.add(e, new Health());
        world.add(e, new Brain()).options = "ai/s.options";
        Blackboard b = world.add(e, new Blackboard());
        b.layout = "ai/s.board";
        layouts.bind(b);
        b.set(b.key("courage"), 1f);
        world.add(e, new Squad()).id = squad;
        world.add(e, new Sight());
        return e;
    }

    void seconds(float s) {
        for (int i = 0; i < Math.round(s * 60f); i++) {
            world.runPhase(Phase.FIXED, time);
            world.runPhase(Phase.LATE, time);
        }
    }

    @Test
    void tokensLimitHoldersPerSquadAndCoolDown() {
        assertThat(squads.take("a", "attack", 1)).isTrue();
        assertThat(squads.take("a", "attack", 2)).isTrue();
        assertThat(squads.take("a", "attack", 3)).as("two at once").isFalse();
        assertThat(squads.take("b", "attack", 3)).as("another squad").isTrue();
        assertThat(squads.available("a", "attack", 1)).as("a holder keeps it").isTrue();
        squads.release("a", "attack", 1);
        assertThat(squads.take("a", "attack", 3)).isTrue();
        assertThat(squads.holders("a", "attack")).isEqualTo(2);
        assertThat(squads.take("a", "smoke", 9)).as("undefined: no limit").isTrue();

        assertThat(squads.take("a", "grenade", 1)).isTrue();
        squads.release("a", "grenade", 1);
        assertThat(squads.take("a", "grenade", 2)).as("1 per 5 s").isFalse();
        seconds(5.1f);
        assertThat(squads.take("a", "grenade", 2)).isTrue();
        assertThatThrownBy(() -> squads.define("x", 0, 0f)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyTwoMembersAttackAndADeadHolderFreesItsToken() {
        int a = member("room", 0f);
        int b = member("room", 2f);
        int c = member("room", 4f);
        seconds(0.5f);
        int attacking = 0;
        for (int e : new int[] {a, b, c}) {
            attacking += "attack".equals(world.get(e, Choice.class).current()) ? 1 : 0;
        }
        assertThat(attacking).isEqualTo(2);
        int holder = "attack".equals(world.get(a, Choice.class).current()) ? a : b;
        world.destroy(holder);
        seconds(1f);
        attacking = 0;
        for (int e : new int[] {a, b, c}) {
            if (world.isAlive(e)) {
                attacking += "attack".equals(world.get(e, Choice.class).current()) ? 1 : 0;
            }
        }
        assertThat(attacking).as("the freed token went to the third").isEqualTo(2);
    }

    @Test
    void membersShareWhatOneSees() {
        int scout = member("room", 0f);
        int blind = member("room", 20f);
        world.get(blind, Sight.class).facing.set(1f, 0f);
        int enemy = world.create();
        world.add(enemy, new Transform()).teleport(5f, 0f);
        world.add(enemy, new Team()).id = 2;
        world.add(enemy, new Health());
        seconds(0.5f);
        Blackboard board = world.get(blind, Blackboard.class);
        assertThat(board.getEntity(board.key("see_target"))).as("cannot see it (behind)").isEqualTo(World.NONE);
        assertThat(board.getEntity(board.key("squad_threat"))).isEqualTo(enemy);
        assertThat(board.getPoint(board.key("squad_point"), new Vector2())).isEqualTo(new Vector2(5f, 0f));
        assertThat(board.getFloat(board.key("squad_age"))).isLessThan(0.3f);
        assertThat(scout).isNotEqualTo(blind);
    }

    @Test
    void theDebugViewLabelsAgentsAndThePanelForcesPausesAndLogs() {
        int e = member("room", 0f);
        Blackboard board = world.get(e, Blackboard.class);
        board.setPoint(board.key("cover_point"), 3f, 4f);
        seconds(0.5f);
        overlay.recordFrame(1f / 60f, 0L, 0L, 0L, 0, 0);   // the engine's end of frame forgets the labels
        world.runPhase(Phase.LATE, time);
        assertThat(overlay.labelCount()).isEqualTo(1);
        StringBuilder path = new StringBuilder();
        world.get(e, Behaviour.class).describeRunning(path);
        assertThat(path.toString()).isEqualTo("sequence > action wait");

        List<String> shown = new ArrayList<>();
        List<String> click = new ArrayList<>();
        boolean[] pause = {false};
        DebugPanelUi ui = new DebugPanelUi() {
            @Override
            public void text(CharSequence line) {
                shown.add(line.toString());
            }

            @Override
            public boolean button(String label) {
                return click.remove(label);
            }

            @Override
            public void sameLine() {
            }

            @Override
            public boolean checkbox(String label, boolean value) {
                return pause[0];
            }

            @Override
            public int list(String label, String[] items, int selected) {
                shown.add("list " + String.join(",", items));
                return 0;
            }
        };
        AiDebugPanel panel = new AiDebugPanel(world, utility);
        panel.build(ui);
        assertThat(shown).anyMatch(s -> s.startsWith("list #") && s.contains("attack"));
        assertThat(shown).anyMatch(s -> s.startsWith("  cover_point = (3.0,4.0)"));
        click.add("hold");
        panel.build(ui);
        seconds(0.3f);
        assertThat(world.get(e, Choice.class).current()).as("forced").isEqualTo("hold");
        assertThat(world.get(e, Choice.class).forced()).isEqualTo("hold");
        assertThat(world.get(e, Choice.class).log()).hasSize(2).last().asString().contains("attack -> hold");
        click.add("Score again");
        pause[0] = true;
        panel.build(ui);
        assertThat(world.get(e, Brain.class).paused).isTrue();
        seconds(0.5f);
        assertThat(world.get(e, Choice.class).current()).as("paused: no new decision").isEqualTo("hold");
        assertThat(panel.title()).isEqualTo("AI");
    }
}
