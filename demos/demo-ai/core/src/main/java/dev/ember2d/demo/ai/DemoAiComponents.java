package dev.ember2d.demo.ai;

import dev.ember2d.camera.CameraFollow;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.ComponentSetup;
import dev.ember2d.kit.ai.AiKit;
import dev.ember2d.kit.bullets.BulletsKit;
import dev.ember2d.kit.common.CommonKit;
import dev.ember2d.kit.topdown.TopDownKit;
import dev.ember2d.kit.topdown.rpg.RpgKit;
import dev.ember2d.kit.topdown.shooter.ShooterKit;
import dev.ember2d.kit.topdown.tactics.TacticsKit;

/** Every component the AI demo's prefabs and maps use (also drives the R8 keep rules). */
public final class DemoAiComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        CommonKit.register(registry);    // Health, Team, Hurtbox, HitFlash
        BulletsKit.register(registry);   // BulletTarget
        TopDownKit.register(registry);   // TopDownBody, Steering
        ShooterKit.register(registry);   // Aim, Weapon
        RpgKit.register(registry);       // Inventory
        TacticsKit.register(registry);   // Patrol
        AiKit.register(registry);        // Brain, Blackboard, Sight, Hearing, Behaviour, Squad
        registry.register(CameraFollow.class, CameraFollow::new);
    }
}
