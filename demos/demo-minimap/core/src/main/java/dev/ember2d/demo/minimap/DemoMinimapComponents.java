package dev.ember2d.demo.minimap;

import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.ComponentSetup;
import dev.ember2d.kit.platformer.PlatformerKit;

/** Every component the demo's prefabs create (also drives the R8 keep rules). */
public final class DemoMinimapComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        PlatformerKit.register(registry);   // PlatformerBody (the hero)
    }
}
