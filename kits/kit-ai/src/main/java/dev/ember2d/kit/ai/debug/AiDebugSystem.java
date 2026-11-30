package dev.ember2d.kit.ai.debug;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.debug.DebugOverlay;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.BlackboardLayout;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.kit.ai.Sight;
import dev.ember2d.kit.ai.SightSense;
import dev.ember2d.kit.ai.SlotType;
import dev.ember2d.kit.ai.tree.Behaviour;
import dev.ember2d.kit.ai.utility.Choice;
import java.util.Objects;

/**
 * The AI's view on the F3 overlay (F-038): over each agent its option and best three scores (or its tree), the running
 * tree path, its sight cone, a marker where it last saw its target, and lines to the points in {@link #lineSlots}
 * (default {@code cover_point}). Draws only while the overlay is visible; runs in the {@code LATE} phase.
 */
@PublicApi
public final class AiDebugSystem extends EntitySystem {

    private static final Color LABEL = new Color(1f, 1f, 0.6f, 1f);
    private static final Color CONE = new Color(0.4f, 0.8f, 1f, 1f);
    private static final Color SEEN = new Color(1f, 0.3f, 0.3f, 1f);
    private static final Color LINE = new Color(0.4f, 1f, 0.4f, 1f);
    private static final int ARC_STEPS = 8;

    /** Point slots drawn as a line from the agent (cover target, move target). */
    public final Array<String> lineSlots = new Array<>(new String[] {"cover_point"});

    private final DebugOverlay overlay;
    private final StringBuilder text = new StringBuilder(128);
    private final Vector2 point = new Vector2();

    public AiDebugSystem(World world, DebugOverlay overlay) {
        super(Phase.LATE, world.family(Brain.class, Transform.class));
        this.overlay = Objects.requireNonNull(overlay, "overlay");
    }

    @Override
    public boolean runsWhenPaused() {
        return true;
    }

    @Override
    protected void process(int agent, float delta) {
        if (!overlay.isVisible()) {
            return;
        }
        World world = world();
        Vector2 at = world.get(agent, Transform.class).position;
        text.setLength(0);
        if (world.has(agent, Choice.class)) {
            Choice c = world.get(agent, Choice.class);
            String current = c.current();
            text.append(current != null ? current : c.idleReason() != null ? c.idleReason() : "-");
            text.append('\n');
            c.scores().describe(text, 3);
        }
        if (world.has(agent, Behaviour.class)) {
            if (text.length() > 0) {
                text.append('\n');
            }
            world.get(agent, Behaviour.class).describeRunning(text);
        }
        if (world.get(agent, Brain.class).paused) {
            text.append("\n(paused)");
        }
        overlay.label(at.x, at.y + 1f, text, LABEL);

        if (world.has(agent, Sight.class)) {
            Sight s = world.get(agent, Sight.class);
            float facing = s.facing.angleDeg();
            float half = Math.min(180f, s.fovDegrees / 2f);
            float px = at.x + MathUtils.cosDeg(facing - half) * s.range;
            float py = at.y + MathUtils.sinDeg(facing - half) * s.range;
            overlay.line(at.x, at.y, px, py, CONE);
            for (int i = 1; i <= ARC_STEPS; i++) {
                float a = facing - half + 2f * half * i / ARC_STEPS;
                float qx = at.x + MathUtils.cosDeg(a) * s.range;
                float qy = at.y + MathUtils.sinDeg(a) * s.range;
                overlay.line(px, py, qx, qy, CONE);
                px = qx;
                py = qy;
            }
            overlay.line(at.x, at.y, px, py, CONE);
        }
        if (!world.has(agent, Blackboard.class)) {
            return;
        }
        Blackboard board = world.get(agent, Blackboard.class);
        int target = board.key(SightSense.TARGET);
        int seen = board.key(SightSense.POINT);
        if (target != BlackboardLayout.NO_KEY && seen != BlackboardLayout.NO_KEY
                && board.getEntity(target) != World.NONE) {
            board.getPoint(seen, point);
            overlay.rect(point.x - 0.25f, point.y - 0.25f, 0.5f, 0.5f, SEEN);
        }
        for (int i = 0; i < lineSlots.size; i++) {
            int key = board.key(lineSlots.get(i));
            if (key != BlackboardLayout.NO_KEY && BlackboardLayout.type(key) == SlotType.POINT) {
                board.getPoint(key, point);
                if (!point.isZero()) {
                    overlay.line(at.x, at.y, point.x, point.y, LINE);
                }
            }
        }
    }
}
