package dev.ember2d.climate;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.utils.Array;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.tilemap.TileMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Swaps the textures behind a map's tiles by season (F-039), so one Tiled map serves every season. A tileset with
 * the Tiled property {@code seasonal = true} has variants as texture assets {@code <tileset name>_<season>} (for
 * example {@code terrain_winter}) with the same size and layout; {@link #apply(String)} points every tile of the
 * tileset at the variant, or back at the tileset's own image for a season without one (logged once). Variants are
 * ordinary assets: load them with the map's group; nothing is created or disposed here.
 */
@PublicApi
public final class SeasonalTiles {

    /** The tileset property that marks a tileset as seasonal. */
    public static final String PROPERTY = "seasonal";
    private static final Log LOG = Log.get("climate");

    private static final class TilesetTextures {
        final String name;
        final Texture own;
        final Array<TextureRegion> regions = new Array<>();

        TilesetTextures(String name, Texture own) {
            this.name = name;
            this.own = own;
        }
    }

    private final TileMap map;
    private final Assets assets;
    private final List<TilesetTextures> sets = new ArrayList<>();
    private final Set<String> warned = new HashSet<>();
    private String applied;

    /**
     * @throws IllegalArgumentException if a seasonal tileset uses more than one image (an image collection)
     */
    public SeasonalTiles(TileMap map, Assets assets) {
        this.map = Objects.requireNonNull(map, "map");
        this.assets = Objects.requireNonNull(assets, "assets");
        for (TiledMapTileSet tileset : map.tiled().getTileSets()) {
            if (!seasonal(tileset.getProperties())) {
                continue;
            }
            TilesetTextures set = null;
            for (TiledMapTile tile : tileset) {
                TextureRegion region = tile.getTextureRegion();
                if (region == null) {
                    continue;
                }
                if (set == null) {
                    set = new TilesetTextures(tileset.getName(), region.getTexture());
                } else if (region.getTexture() != set.own) {
                    throw new IllegalArgumentException("Tiled map " + map.source() + ": seasonal tileset \""
                            + tileset.getName() + "\" uses more than one image; seasonal tilesets need a single image");
                }
                set.regions.add(region);
            }
            if (set != null) {
                sets.add(set);
            }
        }
    }

    private static boolean seasonal(MapProperties properties) {
        Object v = properties.get(PROPERTY);
        return Boolean.TRUE.equals(v) || "true".equals(v);
    }

    /** The names of the map's seasonal tilesets. */
    public List<String> tilesets() {
        List<String> names = new ArrayList<>();
        for (TilesetTextures set : sets) {
            names.add(set.name);
        }
        return names;
    }

    /** The season last applied, or null. */
    public String season() {
        return applied;
    }

    /**
     * Shows the season's variant of every seasonal tileset.
     *
     * @throws ClimateDataException if a variant's size differs from the tileset image's (names both)
     */
    public void apply(String season) {
        Objects.requireNonNull(season, "season");
        for (TilesetTextures set : sets) {
            String id = set.name + "_" + season;
            Texture texture = set.own;
            if (assets.contains(id)) {
                texture = assets.get(id, Texture.class);
                if (texture.getWidth() != set.own.getWidth() || texture.getHeight() != set.own.getHeight()) {
                    throw new ClimateDataException(map.source(), List.of("seasonal tileset \"" + set.name
                            + "\": the variant \"" + id + "\" is " + texture.getWidth() + "x" + texture.getHeight()
                            + " but the tileset image is " + set.own.getWidth() + "x" + set.own.getHeight()));
                }
            } else if (warned.add(id)) {
                LOG.info(map.source() + ": no texture asset \"" + id + "\"; tileset \"" + set.name
                        + "\" keeps its own image in " + season);
            }
            for (int i = 0; i < set.regions.size; i++) {
                set.regions.get(i).setTexture(texture);
            }
        }
        applied = season;
    }
}
