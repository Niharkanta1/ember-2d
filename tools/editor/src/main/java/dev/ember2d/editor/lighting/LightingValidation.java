package dev.ember2d.editor.lighting;

import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.light.Light;
import dev.ember2d.light.LightOccluder;
import dev.ember2d.light.LightType;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.light.LightingStats;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileShape;
import dev.ember2d.tilemap.TileShapeUse;
import dev.ember2d.tilemap.TileShapes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The Lighting panel's checks (F-060), on the preview world as the runtime spawned it. Each finding names the entity
 * when there is one; scene-wide findings have none. The checks are:
 * <ol>
 *   <li>a light whose circle does not touch the map: "outside the map";</li>
 *   <li>a shadow-casting light no occluder shares a layer bit with: "casts no shadows";</li>
 *   <li>a spotlight whose inner angle is wider than its outer one, a radius of 0 or less, an intensity outside
 *   0..4;</li>
 *   <li>an occluder the runtime would skip: too few points, a box or circle of no size;</li>
 *   <li>normal maps on and textures drawn without one (one line listing them);</li>
 *   <li>more lights or shadowed lights in the view than the budgets (from the last preview frame);</li>
 *   <li>the composite layer is not among the preview layers (the preview then adds it last and lights every
 *   layer).</li>
 * </ol>
 */
public final class LightingValidation {

    /** The largest light intensity the runtime is made for. */
    static final float MAX_INTENSITY = 4f;

    private LightingValidation() {
    }

    /**
     * Checks a preview world.
     *
     * @param names                  scene entity ID to entity name
     * @param mapBounds              the map's world rectangle, or null without a map (rule 1 is skipped)
     * @param tileOccluderLayers     the layer bits of the map's occluder tile shapes, 0 for none
     * @param texturesWithoutNormals texture IDs drawn in lit layers that have no normal map
     * @param layers                 the preview's render layers
     * @param stats                  the last preview frame's statistics, or null before one (rule 6 is skipped)
     */
    public static List<LightingProblem> check(LightingWorld lighting, Map<String, String> names, Rectangle mapBounds,
            int tileOccluderLayers, LightingSettings settings, Set<String> texturesWithoutNormals, List<String> layers,
            LightingStats stats) {
        List<LightingProblem> out = new ArrayList<>();
        World world = lighting.world();
        int occluderLayers = tileOccluderLayers;
        for (Map.Entry<String, Integer> e : lighting.entities().entrySet()) {
            LightOccluder o = world.get(e.getValue(), LightOccluder.class);
            if (o != null && o.enabled) {
                occluderLayers |= o.layers;
            }
        }
        for (Map.Entry<String, Integer> e : lighting.entities().entrySet()) {
            String id = e.getKey();
            String name = names.getOrDefault(id, id);
            int entity = e.getValue();
            Light light = world.get(entity, Light.class);
            if (light != null) {
                checkLight(id, name, light, world.get(entity, Transform.class), mapBounds, occluderLayers, out);
            }
            LightOccluder occluder = world.get(entity, LightOccluder.class);
            if (occluder != null) {
                String problem = occluderProblem(occluder);
                if (problem != null) {
                    out.add(new LightingProblem(id, name, "Occluder '" + name + "': " + problem));
                }
            }
        }
        if (settings.normalMaps && !texturesWithoutNormals.isEmpty()) {
            out.add(new LightingProblem(null, null, "Normal maps are on, but these textures have none (they light "
                    + "flat): " + String.join(", ", new TreeSet<>(texturesWithoutNormals))));
        }
        if (stats != null && stats.overBudget > 0) {
            out.add(new LightingProblem(null, null, stats.overBudget + " light(s) over the budget of "
                    + settings.maxLights + " (LightingSettings.maxLights) were not drawn"));
        }
        if (stats != null && stats.shadowsOverBudget > 0) {
            out.add(new LightingProblem(null, null, stats.shadowsOverBudget + " light(s) over the budget of "
                    + settings.maxShadowedLights + " shadowed lights (LightingSettings.maxShadowedLights) were "
                    + "drawn without shadows"));
        }
        if (!layers.contains(settings.compositeLayer)) {
            out.add(new LightingProblem(null, null, "The composite layer \"" + settings.compositeLayer
                    + "\" is not among the preview layers " + layers + "; the preview adds it last, so every layer "
                    + "is lit. Set the layers in the Lighting panel to the game's Renderer.setLayers order"));
        }
        return out;
    }

    private static void checkLight(String id, String name, Light light, Transform t, Rectangle mapBounds,
            int occluderLayers, List<LightingProblem> out) {
        if (light.radius <= 0f) {
            out.add(new LightingProblem(id, name, light(name) + "radius " + light.radius + " is 0 or less: it lights nothing"));
        }
        if (light.intensity < 0f || light.intensity > MAX_INTENSITY) {
            out.add(new LightingProblem(id, name, light(name) + "intensity " + light.intensity + " is outside 0..4"));
        }
        if (light.type == LightType.SPOT && light.innerAngle > light.outerAngle) {
            out.add(new LightingProblem(id, name, light(name) + "inner angle " + light.innerAngle + " is wider than the outer angle "
                    + light.outerAngle));
        }
        if (mapBounds != null && t != null && light.radius > 0f) {
            float[] offset = LightGizmos.rotate(light.offset.x, light.offset.y, t.rotation);
            float x = t.position.x + offset[0];
            float y = t.position.y + offset[1];
            if (!touches(mapBounds, x, y, light.radius)) {
                out.add(new LightingProblem(id, name, light(name) + "is outside the map"));
            }
        }
        if (light.enabled && light.castShadows && (light.shadowLayers & occluderLayers) == 0) {
            out.add(new LightingProblem(id, name, light(name) + "casts no shadows: no occluder on its layers (shadowLayers "
                    + light.shadowLayers + ")"));
        }
    }

    private static String light(String name) {
        return "Light '" + name + "' ";
    }

    /** Whether a circle touches a rectangle. */
    static boolean touches(Rectangle r, float x, float y, float radius) {
        float nx = Math.max(r.x, Math.min(x, r.x + r.width));
        float ny = Math.max(r.y, Math.min(y, r.y + r.height));
        float dx = x - nx;
        float dy = y - ny;
        return dx * dx + dy * dy <= radius * radius;
    }

    /** Why the runtime would skip an occluder, or null. */
    static String occluderProblem(LightOccluder o) {
        return switch (o.shape) {
            case POLYGON -> o.points == null || o.points.length / 2 < 3
                    ? "a POLYGON occluder needs at least 3 points; the runtime skips it" : null;
            case POLYLINE -> o.points == null || o.points.length / 2 < 2
                    ? "a POLYLINE occluder needs at least 2 points; the runtime skips it" : null;
            case BOX -> o.box.width <= 0f || o.box.height <= 0f
                    ? "a BOX occluder of no size (" + o.box.width + " x " + o.box.height + ") blocks nothing" : null;
            case CIRCLE -> o.radius <= 0f ? "a CIRCLE occluder of radius " + o.radius + " blocks nothing" : null;
        };
    }

    /** The layer bits of a map's occluder tile shapes, 0 for none or no map. */
    public static int tileOccluderLayers(TileMap map) {
        if (map == null) {
            return 0;
        }
        TileShapes shapes = map.shapes();
        int bits = 0;
        for (int i = 0; i < shapes.size(); i++) {
            TileShape shape = shapes.get(i);
            if (shape.has(TileShapeUse.OCCLUDER)) {
                bits |= shape.occluderLayers();
            }
        }
        return bits;
    }
}
