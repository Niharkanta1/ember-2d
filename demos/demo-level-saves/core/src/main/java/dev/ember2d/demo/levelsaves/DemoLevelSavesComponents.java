package dev.ember2d.demo.levelsaves;

import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.ComponentSetup;

/** Every component the demo's prefabs and maps create (also drives the R8 keep rules). */
public final class DemoLevelSavesComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        registry.register(Chest.class, Chest::new);
    }
}
