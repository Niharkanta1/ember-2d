package dev.ember2d.demo.rpg;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.app.EngineContext;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.light.Light;
import dev.ember2d.light.Lighting;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.light.Occluders;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.tilemap.TileMap;

/**
 * The cellar's lighting (F-031): the first scene lit with Ember2D's lighting. A dark ambient light, flickering torches
 * on the walls, a lantern on the player that casts shadows, and a glow on the chest. The walls' outlines (merged from
 * the collision grid) and the four pillars cast the shadows; wall faces turned to a light are lit. Pixel-art settings:
 * the lightmap at the virtual resolution, multiplied, so lit pixels keep the art's colours.
 */
final class CellarLights {

    /** Torches on the walls, in tiles: three on the top wall, one by the bottom wall. */
    private static final float[] TORCHES = {4.5f, 13.4f, 12.5f, 13.4f, 20.5f, 13.4f, 12.5f, 1.6f};

    private final Lighting lighting;
    private final World world;
    private final IntArray torches = new IntArray();
    private final Light lantern;
    private float time;

    CellarLights(World world, EngineContext context, SpriteRenderSystem sprites, TileMap map, int player,
            int chest) {
        this.world = world;
        LightingSettings settings = new LightingSettings();   // MULTIPLY, lightmap at the virtual resolution
        lighting = new Lighting(world, context.renderer(), context.time(), settings);
        lighting.environment().ambient.set(0.16f, 0.14f, 0.24f, 1f);
        Occluders.fromTileGrid(lighting.occluders(), map.collision(), 1);
        float tile = map.tileWidth();
        for (int i = 0; i < TORCHES.length; i += 2) {
            int e = world.create();
            world.add(e, new Transform()).teleport(TORCHES[i] * tile, TORCHES[i + 1] * tile);
            Light l = world.add(e, new Light());
            l.color.set(1f, 0.62f, 0.3f, 1f);
            l.radius = 5.5f * tile;
            l.intensity = 1f;
            l.sourceRadius = 0.15f * tile;
            torches.add(e);
        }
        lantern = world.add(player, new Light());
        lantern.color.set(1f, 0.9f, 0.7f, 1f);
        lantern.radius = 4f * tile;
        lantern.intensity = 0.8f;
        lantern.offset.set(0f, 0.4f * tile);
        lantern.sourceRadius = 0.1f * tile;
        lantern.priority = 10;   // never dropped by a budget
        if (chest != World.NONE) {
            Light glow = world.add(chest, new Light());
            glow.color.set(Color.GOLD);
            glow.radius = 1.6f * tile;
            glow.intensity = 0.6f;
            glow.offset.set(0f, 0.5f * tile);
            glow.castShadows = false;
        }
        lighting.attach(sprites);
    }

    /** Torches and the lantern flicker. */
    void update(float delta) {
        time += delta;
        for (int i = 0; i < torches.size; i++) {
            Light l = world.get(torches.get(i), Light.class);
            l.intensity = 0.9f + 0.08f * MathUtils.sin(time * 11f + i * 2.1f) + 0.05f * MathUtils.sin(time * 23f + i);
        }
        lantern.intensity = 0.8f + 0.04f * MathUtils.sin(time * 9f);
    }

    Lighting lighting() {
        return lighting;
    }

    void dispose() {
        lighting.dispose();
    }
}
