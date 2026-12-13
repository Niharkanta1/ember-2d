package dev.ember2d.demo.worldview;

import dev.ember2d.kit.platformer.JumpReachability;
import dev.ember2d.kit.platformer.PlatformerBody;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.StepSetup;
import dev.ember2d.kit.procgen.world.AbilityProfiles;

/**
 * The game's setup for tools (F-082): registers the hero's ability profiles as {@value #HERO}, so the editor's World
 * tab runs the progression check with the same jumps as the game (found through
 * {@code META-INF/services/dev.ember2d.kit.procgen.StepSetup}). The game uses the same registry ({@link #profiles}).
 */
public final class WorldViewSteps implements StepSetup {

    /** The profile name the World tab picks. */
    public static final String HERO = "hero";

    @Override
    public void register(StepRegistry steps) {
        // one cell per world unit: 16-pixel tiles at 16 pixels per unit; the hero prefab's body keeps the defaults
        steps.profiles(HERO, JumpReachability.profiles(new PlatformerBody(), 1f, "wall"));
    }

    /** The hero's profiles, from a registry set up as the editor sets it up. */
    static AbilityProfiles profiles() {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        new WorldViewSteps().register(steps);
        return steps.profiles(HERO);
    }
}
