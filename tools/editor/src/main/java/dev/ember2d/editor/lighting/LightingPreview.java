package dev.ember2d.editor.lighting;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.assets.FolderAssets;
import dev.ember2d.data.SceneLightingData;
import dev.ember2d.core.Phase;
import dev.ember2d.light.Light;
import dev.ember2d.light.Lighting;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.light.LightingStats;
import dev.ember2d.light.SceneLighting;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The lit Scene View (F-060, decision 2A): the {@link LightingWorld} drawn by the runtime's {@code SpriteRenderSystem},
 * {@code TileMapRenderer}, {@code TextRenderer} and {@link Lighting}, with the scene's lighting block applied by
 * {@link SceneLighting} as the game applies it. Built once per world and options; {@link #render} only draws. Any
 * failure turns the preview off with a reason ({@link #failure()}); the Scene View then draws its plain picture.
 */
public final class LightingPreview implements Disposable {

    /** What the toolbar sets: shadows off for every light (preview only) and the normal maps instead of the albedo. */
    public record Options(boolean shadows, boolean showNormals) {
    }

    private final StillTime time = new StillTime();
    private SwapBatch batch;
    private PassRenderer renderer;
    private SpriteRenderSystem sprites;
    private Lighting lighting;
    private LightingWorld built;
    private Object builtKey;
    private String failure;
    private final List<String> problems = new ArrayList<>();
    private final Set<String> texturesWithoutNormals = new LinkedHashSet<>();

    /**
     * Builds a new world and the runtime objects for it, unless they were built for an equal {@code key} (which must
     * cover the document, the assets, the options and the layers). A world holds one sprite system, so every build
     * starts from a new {@link LightingWorld}.
     *
     * @param layers the preview's render layers in order (the composite layer is added at the end if missing)
     * @param map    the loaded map, or null
     */
    public void prepare(Object key, java.util.function.Supplier<LightingWorld> worlds, Options options,
            List<String> layers, FolderAssets assets, TileMap map, OrthographicCamera camera, float pixelsPerUnit,
            MaterialLibrary materials) {
        if (key.equals(builtKey) && (renderer != null || failure != null)) {
            return;
        }
        release();
        builtKey = key;
        failure = null;
        problems.clear();
        LightingWorld world;
        try {
            world = worlds.get();
        } catch (RuntimeException e) {
            fail(e);
            return;
        }
        built = world;
        problems.addAll(world.problems());
        try {
            SceneLightingData block = world.lighting();
            LightingSettings settings = SceneLighting.settings(block);
            if (batch == null) {
                batch = new SwapBatch();
            }
            renderer = new PassRenderer(batch, camera, pixelsPerUnit, materials);
            renderer.setLayers(renderLayers(layers, settings.compositeLayer).toArray(new RenderLayer[0]));
            sprites = new SpriteRenderSystem(world.world(), renderer, assets, time);
            world.world().addSystem(sprites);
            if (map != null) {
                new TileMapRenderer(map, renderer, time).attachTo(sprites);
            }
            new TextRenderer(world.world(), renderer, assets, time).attachTo(sprites);
            lighting = new Lighting(world.world(), renderer, time, settings);
            loadNormalMaps(block, map, assets);
            if (map != null) {
                lighting.normalMapsFromTilesets(map, assets);
            }
            SceneLighting.apply(block, lighting, assets);
            if (!options.shadows()) {
                for (Integer e : world.entities().values()) {
                    Light light = world.world().get(e, Light.class);
                    if (light != null) {
                        light.castShadows = false;
                    }
                }
                lighting.environment().sun.castShadows = false;
            }
            lighting.attach(sprites);
            batch.swaps.clear();
            if (options.showNormals()) {
                lighting.environment().enabled = false;
                batch.swaps.putAll(normalTextures(block, map, assets));
            }
            texturesWithoutNormals.clear();
            if (settings.normalMaps) {
                texturesWithoutNormals.addAll(drawnTextureIdsWithoutNormals(world, block, assets,
                        litLayers(renderer.layers(), settings.compositeLayer)));
            }
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** The render layers: the given names (sorted by z, as the Scene View draws them) and the composite layer. */
    static List<RenderLayer> renderLayers(List<String> names, String compositeLayer) {
        List<RenderLayer> out = new ArrayList<>();
        for (String name : names) {
            out.add(new RenderLayer(name, name.equals(compositeLayer) ? SortMode.NONE : SortMode.Z));
        }
        if (!names.contains(compositeLayer)) {
            out.add(new RenderLayer(compositeLayer, SortMode.NONE));
        }
        if (out.isEmpty()) {
            out.add(new RenderLayer("world", SortMode.Z));
        }
        return out;
    }

    /**
     * Draws into the frame buffer: the passes (the lightmap), then the world pass with the composite. The caller has
     * set the camera (and any map parallax). Returns false when the preview failed ({@link #failure()}).
     */
    public boolean render(FrameBuffer target) {
        if (renderer == null || failure != null) {
            return false;
        }
        try {
            renderer.runPasses(target.getWidth(), target.getHeight());
            target.begin();
            try {
                Gdx.gl.glClearColor(0.09f, 0.09f, 0.11f, 1f);
                Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
                batch.setProjectionMatrix(renderer.worldCamera().combined);
                batch.setColor(1f, 1f, 1f, 1f);
                batch.begin();
                built.world().runPhase(Phase.RENDER, time);
            } finally {
                if (batch.isDrawing()) {
                    batch.end();
                }
                batch.setShader(null);
                target.end();
            }
            return true;
        } catch (RuntimeException e) {
            fail(e);
            return false;
        }
    }

    /** Why the preview is off, or null while it draws. */
    public String failure() {
        return failure;
    }

    /** Problems from building the world (entities left out, a bad lighting block). */
    public List<String> problems() {
        return List.copyOf(problems);
    }

    /** What lighting did in the last frame, or null before one. */
    public LightingStats stats() {
        return lighting == null ? null : lighting.stats();
    }

    /** The settings in use (from the scene's block), or null before {@link #prepare}. */
    public LightingSettings settings() {
        return lighting == null ? null : lighting.settings();
    }

    /** Texture IDs drawn by sprites and tilesets that have no normal map while normal mapping is on. */
    public Set<String> texturesWithoutNormals() {
        return Set.copyOf(texturesWithoutNormals);
    }

    private void fail(RuntimeException e) {
        failure = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        dev.ember2d.core.Log.get("editor.lighting").error("Lighting preview off: " + failure, e);
        release();
    }

    /** Loads the normal maps the block and the tilesets name (their groups), as the game would have loaded them. */
    private static void loadNormalMaps(SceneLightingData block, TileMap map, FolderAssets assets) {
        Set<String> ids = new LinkedHashSet<>();
        if (block != null) {
            ids.addAll(block.normalMapPairs().keySet());
            ids.addAll(block.normalMapPairs().values());
        }
        if (map != null) {
            for (TiledMapTileSet set : map.tiled().getTileSets()) {
                String id = set.getProperties().get("normalMap", null, String.class);
                if (id != null) {
                    ids.add(id);
                }
            }
        }
        Set<String> groups = new LinkedHashSet<>();
        for (String id : ids) {
            if (!assets.isLoaded(id) && !assets.groupsOf(id).isEmpty()) {
                groups.add(assets.groupsOf(id).get(0));
            }
        }
        for (String group : groups) {
            assets.loadGroup(group).finish();
        }
    }

    /** Texture to normal map texture, from the block's pairs and the tilesets' {@code normalMap} properties. */
    private static Map<Texture, Texture> normalTextures(SceneLightingData block, TileMap map, FolderAssets assets) {
        Map<Texture, Texture> out = new HashMap<>();
        if (block != null) {
            for (Map.Entry<String, String> pair : block.normalMapPairs().entrySet()) {
                if (assets.isLoaded(pair.getKey()) && assets.isLoaded(pair.getValue())) {
                    out.put(assets.get(pair.getKey(), Texture.class), assets.get(pair.getValue(), Texture.class));
                }
            }
        }
        if (map != null) {
            for (TiledMapTileSet set : map.tiled().getTileSets()) {
                String id = set.getProperties().get("normalMap", null, String.class);
                if (id == null || !assets.isLoaded(id)) {
                    continue;
                }
                Texture normal = assets.get(id, Texture.class);
                for (TiledMapTile tile : set) {
                    if (tile.getTextureRegion() != null) {
                        out.put(tile.getTextureRegion().getTexture(), normal);
                    }
                }
            }
        }
        return out;
    }

    /** The sprite texture IDs with no normal map pair (tilesets are checked by their own property). */
    /**
     * The layers drawn before the composite layer (the lit ones), and where a sprite with an unknown layer goes: the
     * {@code world} layer when there is one, else the first (as {@code SpriteRenderSystem} resolves it). Keyed by
     * layer name; {@code null} maps to whether that fallback layer is lit.
     */
    static Map<String, Boolean> litLayers(List<RenderLayer> layers, String compositeLayer) {
        Map<String, Boolean> lit = new HashMap<>();
        boolean before = true;
        String fallback = layers.isEmpty() ? null : layers.get(0).name();
        for (RenderLayer layer : layers) {
            if (layer.name().equals(compositeLayer)) {
                before = false;
            }
            lit.put(layer.name(), before && !layer.name().equals(compositeLayer));
            if (layer.name().equals("world")) {
                fallback = layer.name();
            }
        }
        lit.put(null, fallback != null && lit.get(fallback));
        return lit;
    }

    private static Set<String> drawnTextureIdsWithoutNormals(LightingWorld world, SceneLightingData block,
            FolderAssets assets, Map<String, Boolean> litLayers) {
        Set<String> out = new LinkedHashSet<>();
        for (Integer e : world.entities().values()) {
            dev.ember2d.render.Sprite sprite = world.world().get(e, dev.ember2d.render.Sprite.class);
            if (sprite == null || sprite.regionId == null) {
                continue;
            }
            Boolean lit = litLayers.get(sprite.layer);
            if (!(lit == null ? litLayers.get(null) : lit)) {
                continue;   // drawn after the composite: not lit, so no normal map is needed
            }
            String texture = sprite.regionId.contains("/") ? sprite.regionId.substring(0, sprite.regionId.indexOf('/'))
                    : sprite.regionId;
            if ((block == null || !block.normalMapPairs().containsKey(texture)) && assets.contains(texture)) {
                out.add(texture);
            }
        }
        return out;
    }

    private void release() {
        if (lighting != null) {
            lighting.dispose();
            lighting = null;
        }
        sprites = null;
        renderer = null;
    }

    /** Forgets the built objects (a new world, the assets reloaded); the next {@link #prepare} builds again. */
    public void reset() {
        release();
        built = null;
        builtKey = null;
        failure = null;
    }

    /** The world being drawn (entities by scene ID, for the gizmos), or null. */
    public LightingWorld world() {
        return built;
    }

    @Override
    public void dispose() {
        release();
        if (batch != null) {
            batch.dispose();
            batch = null;
        }
    }

    /** A sprite batch that can draw every texture's normal map in its place (the Show normals view). */
    private static final class SwapBatch extends SpriteBatch {
        final Map<Texture, Texture> swaps = new HashMap<>();

        @Override
        protected void switchTexture(Texture texture) {
            super.switchTexture(swaps.getOrDefault(texture, texture));
        }
    }
}
