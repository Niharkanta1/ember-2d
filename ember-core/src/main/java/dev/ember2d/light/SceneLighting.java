package dev.ember2d.light;

import dev.ember2d.assets.Assets;
import dev.ember2d.core.PublicApi;
import dev.ember2d.data.SceneLightingData;
import java.util.Map;

/**
 * Applies a scene file's {@code lighting} block (F-060, {@link SceneLightingData}) the way the editor's lit Scene View
 * shows it. The game still creates its {@link Lighting}:
 *
 * <pre>{@code
 * SceneLightingData block = loaded.settings().lighting();          // null without a block
 * lighting = new Lighting(world, renderer, time, SceneLighting.settings(block));
 * SceneLighting.apply(block, lighting, assets);
 * lighting.attach(sprites);
 * }</pre>
 *
 * Values the block does not set keep their defaults ({@link LightingSettings}, {@link LightingEnvironment}).
 */
@PublicApi
public final class SceneLighting {

    private SceneLighting() {
    }

    /** New settings with the block's values over the defaults; the defaults when {@code block} is null. */
    public static LightingSettings settings(SceneLightingData block) {
        LightingSettings s = new LightingSettings();
        if (block == null) {
            return s;
        }
        if (block.normalMaps() != null) {
            s.normalMaps = block.normalMaps();
        }
        if (block.bands() != null) {
            s.bands = block.bands();
        }
        if (block.mode() != null) {
            s.mode = CompositeMode.valueOf(block.mode());
        }
        if (block.lightmapScale() != null) {
            s.lightmapScale = block.lightmapScale();
        }
        if (block.compositeLayer() != null) {
            s.compositeLayer = block.compositeLayer();
        }
        return s;
    }

    /** Sets the environment's ambient light and sun from the block (only what it sets). Nothing when null. */
    public static void environment(SceneLightingData block, LightingEnvironment env) {
        if (block == null) {
            return;
        }
        if (block.ambient() != null) {
            env.ambient.set(block.ambient());
        }
        if (block.ambientIntensity() != null) {
            env.ambientIntensity = block.ambientIntensity();
        }
        DirectionalLight sun = env.sun;
        if (block.sunEnabled() != null) {
            sun.enabled = block.sunEnabled();
        }
        if (block.sunColor() != null) {
            sun.color.set(block.sunColor());
        }
        if (block.sunIntensity() != null) {
            sun.intensity = block.sunIntensity();
        }
        if (block.sunAngle() != null) {
            sun.angle = block.sunAngle();
        }
        if (block.sunCastShadows() != null) {
            sun.castShadows = block.sunCastShadows();
        }
        if (block.sunShadowLength() != null) {
            sun.shadowLength = block.sunShadowLength();
        }
        if (block.sunSourceSpread() != null) {
            sun.sourceSpread = block.sunSourceSpread();
        }
        if (block.sunShadowLayers() != null) {
            sun.shadowLayers = block.sunShadowLayers();
        }
        if (block.sunElevation() != null) {
            sun.elevation = block.sunElevation();
        }
    }

    /**
     * Applies the block to a lighting: the environment ({@link #environment}) and the normal map pairs
     * ({@link Lighting#setNormalMap(Assets, String, String)}; the textures must be loaded). Nothing when null.
     */
    public static void apply(SceneLightingData block, Lighting lighting, Assets assets) {
        if (block == null) {
            return;
        }
        environment(block, lighting.environment());
        for (Map.Entry<String, String> pair : block.normalMapPairs().entrySet()) {
            lighting.setNormalMap(assets, pair.getKey(), pair.getValue());
        }
    }
}
