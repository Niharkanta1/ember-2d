package dev.ember2d.demo.climate;

import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.climate.ClimateKit;
import dev.ember2d.data.ComponentSetup;
import dev.ember2d.light.LightingKit;

/**
 * Every component your prefabs and maps create. Register your own components here (and the kits', for example
 * {@code CommonKit.register(registry)}); the Android release build keeps exactly these through R8.
 */
public final class DemoClimateComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        LightingKit.register(registry);   // Light (street lamps) and LightOccluder (trees)
        ClimateKit.register(registry);    // Seasonal (trees), here so the release build's keep rules include it
    }
}
