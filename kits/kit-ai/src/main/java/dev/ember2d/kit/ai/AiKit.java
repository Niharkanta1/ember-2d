package dev.ember2d.kit.ai;

import dev.ember2d.core.PublicApi;
import dev.ember2d.data.ComponentRegistry;

/** Registers the AI components (F-038) so prefabs and Tiled objects can carry them, like {@code LightingKit}. */
@PublicApi
public final class AiKit {

    private AiKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(Brain.class, Brain::new)
                .register(Blackboard.class, Blackboard::new)
                .register(Sight.class, Sight::new)
                .register(Hearing.class, Hearing::new)
                .register(dev.ember2d.kit.ai.tree.Behaviour.class, dev.ember2d.kit.ai.tree.Behaviour::new)
                .register(dev.ember2d.kit.ai.squad.Squad.class, dev.ember2d.kit.ai.squad.Squad::new)
                .register(dev.ember2d.kit.ai.schedule.Schedule.class, dev.ember2d.kit.ai.schedule.Schedule::new);
    }
}
