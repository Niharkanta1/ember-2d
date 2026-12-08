package dev.ember2d.ecs;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A family gives its required and excluded component types (F-052). */
class FamilyTypesTest {

    static final class Health {
    }

    static final class Hidden {
    }

    @Test
    void familiesGiveTheirTypes() {
        World world = new World(false);
        Family family = world.family(Transform.class, Health.class).exclude(Hidden.class);
        List<Class<?>> required = new ArrayList<>();
        List<Class<?>> excluded = new ArrayList<>();
        family.required(required);
        family.excluded(excluded);
        assertThat(required).containsExactly(Transform.class, Health.class);
        assertThat(excluded).containsExactly(Hidden.class);

        List<Class<?>> none = new ArrayList<>();
        world.family(Transform.class).excluded(none);
        assertThat(none).isEmpty();
    }
}
