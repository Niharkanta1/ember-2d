package dev.ember2d.climate;

import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.World;
import dev.ember2d.render.Sprite;
import java.util.Objects;

/**
 * Gives {@link Seasonal} sprites the region and palette of the current season (F-039). Runs in {@code UPDATE}; an
 * entity is touched only when the season changed since it was last updated, or when it is new.
 */
@PublicApi
public final class SeasonalSystem extends EntitySystem {

    private final Climate climate;

    public SeasonalSystem(World world, Climate climate) {
        super(Phase.UPDATE, world.family(Seasonal.class, Sprite.class));
        this.climate = Objects.requireNonNull(climate, "climate");
    }

    @Override
    protected void process(int entity, float delta) {
        String season = climate.clock().season();
        Seasonal s = world().get(entity, Seasonal.class);
        if (season.equals(s.applied)) {
            return;
        }
        Sprite sprite = world().get(entity, Sprite.class);
        if (!s.captured) {
            s.captured = true;
            s.ownRegionId = sprite.regionId;
            s.ownRegion = sprite.regionId == null ? sprite.region : null;
            s.ownPalette = sprite.paletteId;
        }
        String region = s.regions.get(season);
        if (region != null) {
            if (!region.equals(sprite.regionId)) {
                sprite.regionId = region;
                sprite.region = null;   // resolved from the ID on the next draw
            }
        } else if (!Objects.equals(sprite.regionId, s.ownRegionId)
                || (s.ownRegionId == null && sprite.region != s.ownRegion)) {
            sprite.regionId = s.ownRegionId;
            sprite.region = s.ownRegion;
        }
        String palette = s.palettes.get(season);
        sprite.paletteId = palette != null ? palette : s.ownPalette;
        s.applied = season;
    }
}
