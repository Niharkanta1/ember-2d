package dev.ember2d.kit.procgen;

import dev.ember2d.core.PublicApi;

/**
 * Registers a game's own steps and reachabilities (F-075), so tools can generate the game's levels as the game does:
 * the editor's Level Graph preview finds implementations on the game's classpath with {@link java.util.ServiceLoader}
 * (a file {@code META-INF/services/dev.ember2d.kit.procgen.StepSetup} naming the class). The class needs a public
 * constructor without arguments. Games call it themselves too, so both use the same registry:
 * <pre>{@code
 * StepRegistry steps = new StepRegistry();
 * ProcgenKit.register(steps);
 * new MySteps().register(steps);
 * }</pre>
 * Optional: without one, tools use the built-in steps only.
 */
@PublicApi
public interface StepSetup {

    /** Adds the game's steps ({@link StepRegistry#step}) and reachabilities ({@link StepRegistry#reach}). */
    void register(StepRegistry steps);
}
