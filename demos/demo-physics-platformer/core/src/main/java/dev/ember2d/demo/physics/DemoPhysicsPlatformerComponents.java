package dev.ember2d.demo.physics;

import dev.ember2d.box2d.Box2dKit;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.ComponentSetup;
import dev.ember2d.kit.platformer.PlatformerKit;
import dev.ember2d.kit.platformer.box2d.PlatformerBox2dKit;
import dev.ember2d.light.LightingKit;

/** The demo's components usable from prefabs and Tiled (F-010); also read by the build for R8 keep rules. */
public final class DemoPhysicsPlatformerComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        PlatformerKit.register(registry);        // PlatformerBody, Patroller, ...
        PlatformerBox2dKit.register(registry);   // RopeGrab (F-032)
        Box2dKit.register(registry);             // RigidBody, joints, Buoyancy, Breakable, Grabbable (F-033)
        LightingKit.register(registry);          // Light, LightOccluder (F-031)
        registry.register(CameraFollow.class, CameraFollow::new)
                .register(Enemy.class, Enemy::new)
                .register(Hazard.class, Hazard::new)
                .register(Checkpoint.class, Checkpoint::new)
                .register(Goal.class, Goal::new)
                .register(RopeAnchor.class, RopeAnchor::new)
                .register(Water.class, Water::new)
                .register(Plate.class, Plate::new)
                .register(Spawner.class, Spawner::new)
                .register(Fruit.class, Fruit::new)
                .register(Firefly.class, Firefly::new)
                .register(Shard.class, Shard::new)
                .register(Mover.class, Mover::new);
    }
}
