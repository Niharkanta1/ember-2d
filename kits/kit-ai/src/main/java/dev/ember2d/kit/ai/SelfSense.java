package dev.ember2d.kit.ai;

import com.badlogic.gdx.utils.Array;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.common.Health;
import java.util.Objects;

/**
 * The agent's own state (F-038): each named {@link Probe} writes its float slot at every think. {@link #health()} is
 * the built-in probe for kit-common health as a share of the maximum.
 */
@PublicApi
public final class SelfSense implements Sense {

    private final Array<String> slots = new Array<>();
    private final Array<Probe> probes = new Array<>();

    /** Writes {@code probe}'s value into the float slot {@code slot}. Returns this. */
    public SelfSense add(String slot, Probe probe) {
        slots.add(Objects.requireNonNull(slot, "slot"));
        probes.add(Objects.requireNonNull(probe, "probe"));
        return this;
    }

    @Override
    public void sense(World world, int agent, Blackboard board, float delta) {
        for (int i = 0; i < slots.size; i++) {
            int key = board.key(slots.get(i));
            if (key != BlackboardLayout.NO_KEY) {
                board.set(key, probes.get(i).read(world, agent));
            }
        }
    }

    /** Health left as a share of the maximum, 0..1 (1 without {@link Health} or before its first update). */
    public static Probe health() {
        return (world, agent) -> {
            if (!world.has(agent, Health.class)) {
                return 1f;
            }
            Health h = world.get(agent, Health.class);
            if (h.dead) {
                return 0f;
            }
            return h.current < 0 || h.max <= 0 ? 1f : Math.min(1f, h.current / (float) h.max);
        };
    }
}
