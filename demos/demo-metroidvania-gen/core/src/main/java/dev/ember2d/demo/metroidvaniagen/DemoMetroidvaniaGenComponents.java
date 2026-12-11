package dev.ember2d.demo.metroidvaniagen;

import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.ComponentSetup;
import dev.ember2d.kit.platformer.PlatformerKit;

/** Every component the demo's prefabs create (also drives the R8 keep rules). */
public final class DemoMetroidvaniaGenComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        PlatformerKit.register(registry);   // PlatformerBody (the hero)
    }
}
