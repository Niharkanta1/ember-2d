package dev.ember2d.demo.lighting;

import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.ComponentSetup;
import dev.ember2d.light.LightingKit;

/**
 * Every component your prefabs and maps create. Register your own components here (and the kits', for example
 * {@code CommonKit.register(registry)}); the Android release build keeps exactly these through R8.
 */
public final class DemoLightingComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        LightingKit.register(registry);   // Light and LightOccluder, placed in the scene file (F-031, F-060)
    }
}
