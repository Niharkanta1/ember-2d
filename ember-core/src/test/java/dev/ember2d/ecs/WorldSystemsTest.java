package dev.ember2d.ecs;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link World#systems} lists the systems in the order {@link World#runPhase} runs them (F-052). */
class WorldSystemsTest {

    /** Records its name when it runs. */
    abstract static class Recording extends EntitySystem {
        final List<String> log;

        Recording(World world, Phase phase, List<String> log) {
            super(phase, world.family(Transform.class));
            this.log = log;
        }

        @Override
        protected void begin() {
            log.add(getClass().getSimpleName());
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    static final class LateA extends Recording {
        LateA(World w, List<String> log) {
            super(w, Phase.LATE, log);
        }
    }

    static final class FixedA extends Recording {
        FixedA(World w, List<String> log) {
            super(w, Phase.FIXED, log);
        }
    }

    static final class RenderA extends Recording {
        RenderA(World w, List<String> log) {
            super(w, Phase.RENDER, log);
        }
    }

    static final class FixedB extends Recording {
        FixedB(World w, List<String> log) {
            super(w, Phase.FIXED, log);
        }
    }

    static final class InputA extends Recording {
        InputA(World w, List<String> log) {
            super(w, Phase.INPUT, log);
        }
    }

    static final class UpdateA extends Recording {
        UpdateA(World w, List<String> log) {
            super(w, Phase.UPDATE, log);
        }
    }

    @Test
    void systemsAreListedInRunOrder() {
        World world = new World(false);
        List<String> ran = new ArrayList<>();
        world.addSystem(new LateA(world, ran));
        world.addSystem(new FixedA(world, ran));
        world.addSystem(new RenderA(world, ran));
        world.addSystem(new FixedB(world, ran));
        world.addSystem(new InputA(world, ran));
        world.addSystem(new UpdateA(world, ran));

        List<EntitySystem> listed = new ArrayList<>();
        world.systems(listed);
        assertThat(listed).extracting(s -> s.getClass().getSimpleName())
                .containsExactly("InputA", "FixedA", "FixedB", "UpdateA", "LateA", "RenderA");

        TimeState time = new TimeState(1f / 60f);
        for (Phase phase : Phase.values()) {
            world.runPhase(phase, time);
        }
        assertThat(ran).as("the order runPhase used").containsExactlyElementsOf(
                listed.stream().map(s -> s.getClass().getSimpleName()).toList());

        listed.clear();
        world.systems(listed);
        assertThat(listed).as("listing changes nothing").hasSize(6);
        List<EntitySystem> empty = new ArrayList<>();
        new World(false).systems(empty);
        assertThat(empty).isEmpty();
    }
}
