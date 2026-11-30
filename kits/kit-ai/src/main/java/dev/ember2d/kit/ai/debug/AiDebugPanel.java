package dev.ember2d.kit.ai.debug;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.debug.DebugPanel;
import dev.ember2d.debug.DebugPanelUi;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.BlackboardLayout;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.kit.ai.SlotType;
import dev.ember2d.kit.ai.tree.Behaviour;
import dev.ember2d.kit.ai.utility.Choice;
import dev.ember2d.kit.ai.utility.UtilitySystem;
import java.util.Objects;

/**
 * The dev tools' AI panel (F-038): pick an agent, watch its blackboard live, force one of its options or let it score
 * again, pause its brain, and print its decision log. Add it with {@code context.debug().addPanel(...)} and remove it
 * when the scene ends. Debug only: it allocates while open.
 */
@PublicApi
public final class AiDebugPanel implements DebugPanel {

    private static final Log LOG = Log.get("ai");

    private final World world;
    private final UtilitySystem utility;
    private final Family agents;
    private int selected = -1;

    /** @param utility the utility system for forcing options, or null */
    public AiDebugPanel(World world, UtilitySystem utility) {
        this.world = Objects.requireNonNull(world, "world");
        this.utility = utility;
        agents = world.family(Brain.class);
    }

    @Override
    public String title() {
        return "AI";
    }

    @Override
    public void build(DebugPanelUi ui) {
        IntArray list = agents.entities();
        if (list.size == 0) {
            ui.text("No agents");
            return;
        }
        String[] names = new String[list.size];
        for (int i = 0; i < list.size; i++) {
            int e = list.get(i);
            String name = world.name(e);
            String option = world.has(e, Choice.class) ? world.get(e, Choice.class).current() : null;
            names[i] = (name != null ? name : "#" + e) + (option != null ? "  " + option : "");
        }
        selected = Math.min(ui.list("Agents", names, Math.max(0, selected)), list.size - 1);
        int agent = list.get(Math.max(0, selected));

        Brain brain = world.get(agent, Brain.class);
        brain.paused = ui.checkbox("Pause brain", brain.paused);
        if (world.has(agent, Behaviour.class)) {
            StringBuilder path = new StringBuilder("Tree: ");
            world.get(agent, Behaviour.class).describeRunning(path);
            ui.text(path);
        }
        if (world.has(agent, Choice.class)) {
            Choice choice = world.get(agent, Choice.class);
            StringBuilder scores = new StringBuilder("Scores: ");
            choice.scores().describe(scores, 5);
            ui.text(scores);
            if (utility != null) {
                ui.text("Force an option" + (choice.forced() != null ? " (forced: " + choice.forced() + ")" : "") + ":");
                for (int i = 0; i < choice.scores().count(); i++) {
                    if (i > 0) {
                        ui.sameLine();
                    }
                    if (ui.button(choice.scores().name(i))) {
                        utility.force(agent, choice.scores().name(i));
                    }
                }
                if (ui.button("Score again")) {
                    utility.force(agent, null);
                }
            }
            if (ui.button("Print decision log")) {
                LOG.info("Decisions of " + names[Math.max(0, selected)] + ":\n  " + String.join("\n  ", choice.log()));
            }
        }
        if (world.has(agent, Blackboard.class)) {
            Blackboard board = world.get(agent, Blackboard.class);
            BlackboardLayout layout = board.boundLayout();
            if (layout != null) {
                ui.text("Blackboard (" + layout.id() + "):");
                Vector2 p = new Vector2();
                for (int i = 0; i < layout.size(); i++) {
                    int key = layout.slotKey(i);
                    SlotType t = BlackboardLayout.type(key);
                    String value = switch (t) {
                        case POINT -> board.getPoint(key, p).toString();
                        case BOOL -> String.valueOf(board.getBool(key));
                        case ENTITY -> board.getEntity(key) == World.NONE ? "none" : "#" + board.getEntity(key);
                        case INT -> String.valueOf(board.getInt(key));
                        case FLOAT -> String.valueOf(Math.round(board.getFloat(key) * 1000f) / 1000f);
                    };
                    ui.text("  " + layout.name(i) + " = " + value);
                }
            }
        }
    }
}
