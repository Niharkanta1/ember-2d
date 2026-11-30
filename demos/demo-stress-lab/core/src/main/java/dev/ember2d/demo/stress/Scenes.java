package dev.ember2d.demo.stress;

import dev.ember2d.app.Scene;

/** The Stress Lab's scenes by name (F-037); names are used by the menu and {@code -Dstress.scene}. */
final class Scenes {

    static final String[] NAMES = {"crates", "crates-lit", "swarm", "storm", "particles", "everything", "ecs"};
    static final String[] TITLES = {"Crate Drop", "Crate Drop, lit", "Sprite Swarm", "Bullet Storm", "Particle Storm",
            "Everything at once", "ECS throughput"};

    private Scenes() {
    }

    static String title(String name) {
        for (int i = 0; i < NAMES.length; i++) {
            if (NAMES[i].equals(name)) {
                return TITLES[i];
            }
        }
        throw new IllegalArgumentException("Stress Lab: no scene \"" + name + "\"; scenes: "
                + String.join(", ", NAMES));
    }

    /** A new scene by name. */
    static Scene create(String name) {
        String title = title(name);
        return switch (name) {
            case "crates" -> new StressScene(name, title, false, 300, new CratesPart());
            case "crates-lit" -> new StressScene(name, title, true, 300, new CratesPart());
            case "swarm" -> new StressScene(name, title, false, 1000, new SwarmPart());
            case "storm" -> new StressScene(name, title, false, 600, new StormPart());
            case "particles" -> new StressScene(name, title, false, 100, new SparksPart());
            case "everything" -> new StressScene(name, title, true, 900, new CratesPart(), new SwarmPart(),
                    new StormPart(), new SparksPart());
            default -> new StressScene(name, title, false, 10000, new EcsPart());
        };
    }
}
