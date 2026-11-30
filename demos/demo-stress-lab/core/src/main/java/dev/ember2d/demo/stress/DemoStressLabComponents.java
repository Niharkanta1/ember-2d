package dev.ember2d.demo.stress;

import dev.ember2d.box2d.Box2dKit;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.ComponentSetup;
import dev.ember2d.light.LightingKit;

/** The demo's components for the registry (F-010); also read by the build for R8 keep rules. */
public final class DemoStressLabComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        Box2dKit.register(registry);
        LightingKit.register(registry);
        registry.register(Drift.class, Drift::new);
    }
}
