package dev.ember2d.demo.tileshapes;

import dev.ember2d.box2d.Box2dKit;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.ComponentSetup;
import dev.ember2d.light.LightingKit;

/**
 * Every component the demo's prefabs and maps can create; the Android release build keeps exactly these through R8.
 */
public final class DemoTileShapesComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        Box2dKit.register(registry);      // RigidBody (F-033)
        LightingKit.register(registry);   // Light, LightOccluder (F-031)
    }
}
