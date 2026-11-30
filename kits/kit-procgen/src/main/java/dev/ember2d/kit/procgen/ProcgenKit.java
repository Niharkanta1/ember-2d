package dev.ember2d.kit.procgen;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.gen.BasicSteps;
import dev.ember2d.kit.procgen.paint.KindTiles;

/** Registers the built-in pipeline steps (F-040). */
@PublicApi
public final class ProcgenKit {

    private ProcgenKit() {
    }

    public static void register(StepRegistry steps) {
        BasicSteps.register(steps);
        steps.step("tiles", KindTiles::new);
    }
}
