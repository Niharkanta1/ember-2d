package dev.ember2d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.grid.CellKinds;
import java.util.List;

/**
 * One step of a generation pipeline (F-040): a shape generator, a painter, a placement pass, a check, or a game's own
 * step registered by name in the {@link StepRegistry}. One instance serves every generation of its pipeline: keep
 * state in the {@link GenContext}, not in fields. {@link GenContext#fail} rejects the attempt (the generator retries
 * with a derived seed).
 */
@PublicApi
public interface Step {

    void run(GenContext c);

    /** Checks the step's parameters when the pipeline is loaded; add each problem (without the path). */
    default void validate(JsonValue params, CellKinds kinds, List<String> problems) {
    }
}
