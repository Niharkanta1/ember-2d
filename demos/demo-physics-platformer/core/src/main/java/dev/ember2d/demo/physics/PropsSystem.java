package dev.ember2d.demo.physics;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.box2d.Box2dSystem;
import dev.ember2d.box2d.PrismaticJoint;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.collision.Collider;
import dev.ember2d.core.Phase;
import dev.ember2d.core.Time;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.render.Sprite;

/**
 * The level's moving parts, each fixed step before the physics step: lifts follow their path, spawners drop spiked
 * balls, pressure plates open their doors while weighed down, shards fade, fireflies drift.
 */
final class PropsSystem extends EntitySystem {

    private final Box2dSystem physics;
    private final PrefabLibrary prefabs;
    private final Family movers;
    private final Family spawners;
    private final Family plates;
    private final Family shards;
    private final Family fireflies;
    private final IntArray found = new IntArray();
    private final IntArray spawned = new IntArray();
    private final java.util.Map<String, Object> overrides = new java.util.HashMap<>();
    private float elapsed;

    private final Time time;

    PropsSystem(World world, Box2dSystem physics, PrefabLibrary prefabs, Time time) {
        super(Phase.FIXED, world.family(Transform.class, Mover.class));
        this.physics = physics;
        this.prefabs = prefabs;
        this.time = time;
        this.movers = family();
        this.spawners = world.family(Transform.class, Spawner.class);
        this.plates = world.family(Transform.class, Plate.class, Collider.class);
        this.shards = world.family(Shard.class);
        this.fireflies = world.family(Transform.class, Firefly.class);
    }

    @Override
    protected void begin() {
        elapsed += fixedDelta();
    }

    private float fixedDelta() {
        return time.fixedDelta();
    }

    @Override
    protected void process(int entity, float delta) {
        Mover m = world().get(entity, Mover.class);
        Transform t = world().get(entity, Transform.class);
        RigidBody rb = world().get(entity, RigidBody.class);
        if (Float.isNaN(m.startX)) {
            m.startX = t.position.x;
            m.startY = t.position.y;
        }
        float length = (float) Math.hypot(m.dx, m.dy);
        if (rb == null || length == 0f) {
            return;
        }
        m.t += m.direction * m.speed * delta / length;
        if (m.t >= 1f || m.t <= 0f) {
            m.t = MathUtils.clamp(m.t, 0f, 1f);
            m.direction = -m.direction;
        }
        // the velocity that reaches the path point next step: kinematic bodies carry what stands on them
        float tx = m.startX + m.dx * m.t;
        float ty = m.startY + m.dy * m.t;
        rb.setVelocity((tx - t.position.x) / delta, (ty - t.position.y) / delta);
    }

    @Override
    protected void end() {
        float delta = fixedDelta();
        spawn(delta);
        weigh();
        fade(delta);
        drift();
    }

    private void spawn(float delta) {
        IntArray list = spawners.entities();
        for (int i = 0; i < list.size; i++) {
            int e = list.get(i);
            Spawner s = world().get(e, Spawner.class);
            s.timer -= delta;
            if (s.timer > 0f) {
                continue;
            }
            s.timer = s.interval;
            int alive = 0;
            for (int k = spawned.size - 1; k >= 0; k--) {
                if (world().isAlive(spawned.get(k))) {
                    alive++;
                } else {
                    spawned.removeIndex(k);
                }
            }
            if (alive < s.max) {
                Transform t = world().get(e, Transform.class);
                overrides.clear();
                overrides.put("RigidBody.velocityX", s.velocityX);
                overrides.put("RigidBody.velocityY", s.velocityY);
                spawned.add(prefabs.spawn(world(), s.prefab, t.position.x, t.position.y, overrides));
            }
        }
    }

    /** Plates: anything dynamic on top (the hero, a crate) holds the door open. */
    private void weigh() {
        IntArray list = plates.entities();
        for (int i = 0; i < list.size; i++) {
            int e = list.get(i);
            Plate plate = world().get(e, Plate.class);
            Transform t = world().get(e, Transform.class);
            Collider c = world().get(e, Collider.class);
            found.clear();
            float x0 = t.position.x + c.box.x;
            float y0 = t.position.y + c.box.y;
            physics.queryBox(x0, y0, x0 + c.box.width, y0 + c.box.height + 0.4f, ~0, found);
            boolean pressed = false;
            for (int k = 0; k < found.size; k++) {
                RigidBody rb = world().get(found.get(k), RigidBody.class);
                if (rb != null && rb.type == dev.ember2d.box2d.BodyType.DYNAMIC && !rb.sensor) {
                    pressed = true;
                    break;
                }
            }
            if (pressed != plate.pressed) {
                plate.pressed = pressed;
                int door = plate.door == null ? World.NONE : plate.door.entity(world());
                PrismaticJoint slide = door == World.NONE ? null : world().get(door, PrismaticJoint.class);
                if (slide != null) {
                    slide.setMotorSpeed(pressed ? 2.5f : -2f);
                }
                Sprite sprite = world().get(e, Sprite.class);
                if (sprite != null) {
                    sprite.tint.set(pressed ? 0.6f : 1f, pressed ? 1f : 1f, pressed ? 0.6f : 1f, 1f);
                }
            }
        }
    }

    private void fade(float delta) {
        IntArray list = shards.entities();
        for (int i = list.size - 1; i >= 0; i--) {
            int e = list.get(i);
            Shard s = world().get(e, Shard.class);
            s.age += delta;
            Sprite sprite = world().get(e, Sprite.class);
            if (sprite != null) {
                sprite.tint.a = MathUtils.clamp((s.life - s.age) / 0.6f, 0f, 1f);
            }
            if (s.age >= s.life) {
                world().destroy(e);
            }
        }
    }

    private void drift() {
        IntArray list = fireflies.entities();
        for (int i = 0; i < list.size; i++) {
            int e = list.get(i);
            Firefly f = world().get(e, Firefly.class);
            Transform t = world().get(e, Transform.class);
            if (Float.isNaN(f.homeX)) {
                f.homeX = t.position.x;
                f.homeY = t.position.y;
                f.phase = (e * 0.618f) % 1f * MathUtils.PI2;
            }
            float a = elapsed * f.speed + f.phase;
            t.position.set(f.homeX + MathUtils.sin(a * 1.3f) * f.range, f.homeY + MathUtils.sin(a * 0.9f + 1f) * f.range * 0.6f);
        }
    }
}
