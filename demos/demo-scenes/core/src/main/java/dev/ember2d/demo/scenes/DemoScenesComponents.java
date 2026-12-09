package dev.ember2d.demo.scenes;

import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.ComponentSetup;

/**
 * Every component the scene files create: {@link Area} (name and ground colour) and {@link Door} (the next scene
 * file). The Android release build keeps exactly these through R8.
 */
public final class DemoScenesComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        registry.register(Area.class, Area::new);
        registry.register(Door.class, Door::new);
    }
}
