package dev.ember2d.climate;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;

/**
 * Seasonal looks for a sprite (F-039): season name to region ID ({@link #regions}) and to palette-swap texture ID
 * ({@link #palettes}, F-026), for trees that lose their leaves or clothes that change. A season not listed keeps the
 * sprite's own region and palette. Applied by {@link SeasonalSystem}. In prefabs:
 * {@code "Seasonal": {"regions": {"winter": "trees/bare"}, "palettes": {"autumn": "palette.autumn"}}}.
 */
@PublicApi
public final class Seasonal {

    public final ObjectMap<String, String> regions = new ObjectMap<>();
    public final ObjectMap<String, String> palettes = new ObjectMap<>();

    // the sprite's own look, captured the first time the system sees it, and the season last applied
    String applied;
    boolean captured;
    String ownRegionId;
    TextureRegion ownRegion;
    String ownPalette;
}
