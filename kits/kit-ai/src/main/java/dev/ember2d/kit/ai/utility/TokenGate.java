package dev.ember2d.kit.ai.utility;

import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;

/**
 * Limits how many agents may run options that need a token (F-038), for example squads' "attack: 2 at once".
 * {@link #available} is asked while scoring (an option whose token is not available scores 0); the chosen option's
 * token is taken and released when the agent switches away.
 */
@PublicApi
public interface TokenGate {

    /** Whether the agent could take the token now (true if it already holds it). */
    boolean available(World world, int agent, String token);

    /** Takes the token; false if that is no longer possible. */
    boolean take(World world, int agent, String token);

    void release(World world, int agent, String token);
}
