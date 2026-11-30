package dev.ember2d.kit.ai;

import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;

/** Reads a number about the agent itself for {@link SelfSense} (F-038): health, ammo, any component value. */
@PublicApi
public interface Probe {

    float read(World world, int agent);
}
