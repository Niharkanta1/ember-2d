package dev.ember2d.kit.topdown.tactics;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.topdown.ai.PathPlanner;
import dev.ember2d.kit.topdown.shooter.ThrowSystem;
import dev.ember2d.kit.topdown.shooter.WeaponLibrary;
import dev.ember2d.kit.topdown.shooter.WeaponSystem;
import java.util.Objects;

/**
 * What the top-down combat actions use (F-038): the cover points, and optionally the path planner (to pick walkable
 * flee points), the weapon system and library (shooting, reloading, the {@code throw} definition) and the throw system
 * (grenades). Give it to {@link TopDownActions#register} and {@link TacticalInputs#register}.
 */
@PublicApi
public final class Tactics {

    public final CoverPoints cover;
    public PathPlanner paths;
    public WeaponSystem weapons;
    public WeaponLibrary weaponDefs;
    public ThrowSystem throwing;

    public Tactics(CoverPoints cover) {
        this.cover = Objects.requireNonNull(cover, "cover");
    }
}
