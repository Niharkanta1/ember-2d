package dev.ember2d.demo.physics;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.box2d.BodyType;
import dev.ember2d.box2d.Box2dChains;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.Sprite;

/** Builds what map objects describe but cannot spawn alone (F-036): ropes, pools, the map's end walls, wind. */
final class LevelProps {

    private LevelProps() {
    }

    /** Category of the invisible walls at the map's ends: they block bodies but cast no shadow. */
    static final int BOUNDS = 16;

    /** Invisible walls at both ends of the map, as tall as the map plus a margin. */
    static void bounds(World world, Rectangle b) {
        for (float x : new float[] {b.x - 0.5f, b.x + b.width + 0.5f}) {
            int e = world.create();
            world.add(e, new Transform()).teleport(x, b.y + b.height / 2f);
            RigidBody rb = world.add(e, new RigidBody());
            rb.type = BodyType.STATIC;
            rb.width = 1f;
            rb.height = b.height + 20f;
            rb.category = BOUNDS;
        }
    }

    /** Ropes, chains and bridges from {@code RopeAnchor} objects (F-033). */
    static void ropes(World world, PrefabLibrary prefabs) {
        IntArray anchors = new IntArray(world.family(Transform.class, RopeAnchor.class).entities());
        for (int i = 0; i < anchors.size; i++) {
            int a = anchors.get(i);
            RopeAnchor rope = world.get(a, RopeAnchor.class);
            Transform from = world.get(a, Transform.class);
            int to = rope.to == null ? World.NONE : rope.to.entity(world);
            float tx = from.position.x;
            float ty = from.position.y - rope.length;
            if (to != World.NONE) {
                tx = world.get(to, Transform.class).position.x;
                ty = world.get(to, Transform.class).position.y;
            }
            int[] segments = Box2dChains.rope(world, prefabs, World.NONE, from.position.x, from.position.y,
                    to, tx, ty, rope.segments, rope.segment, rope.slack);
            // stretch each segment's picture to its length (the prefab's picture is 2 units wide for planks)
            for (int s : segments) {
                RigidBody rb = world.get(s, RigidBody.class);
                if (rb != null && rope.segment.equals("props/bridge")) {
                    world.get(s, Transform.class).scale.x = rb.width / 2f;
                }
            }
        }
    }

    /** Pools: a sensor body for the prefab's Buoyancy, a water sprite (F-035) and the hero's splash. */
    static IntArray water(World world, TextureRegion pixel, float ppu) {
        IntArray pools = new IntArray(world.family(Transform.class, Water.class).entities());
        for (int i = 0; i < pools.size; i++) {
            int e = pools.get(i);
            Water w = world.get(e, Water.class);
            Transform t = world.get(e, Transform.class);
            RigidBody rb = world.add(e, new RigidBody());
            rb.type = BodyType.STATIC;
            rb.sensor = true;
            rb.width = w.width;
            rb.height = w.height;
            rb.offset.set(0f, w.height / 2f);
            int surface = world.create();
            Transform st = world.add(surface, new Transform());
            st.teleport(t.position.x - w.width / 2f, t.position.y);
            st.scale.set(w.width * ppu, w.height * ppu);
            Sprite s = world.add(surface, new Sprite());
            s.region = pixel;
            s.layer = "water";
            s.tint.set(0.25f, 0.45f, 0.6f, 0.85f);
            s.materialId = MaterialLibrary.WATER;
        }
        return pools;
    }

    /** Each tuft sways a little differently (F-035). */
    static void windInTheGrass(World world) {
        IntArray list = world.family(Sprite.class).entities();
        for (int i = 0; i < list.size; i++) {
            Sprite s = world.get(list.get(i), Sprite.class);
            if (MaterialLibrary.WIND.equals(s.materialId)) {
                s.params.set("u_phase", MathUtils.random()).set("u_strength", MathUtils.random(0.08f, 0.16f));
            }
        }
    }

}
