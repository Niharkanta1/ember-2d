package dev.ember2d.kit.procgen.gen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * The simplest steps (F-040):
 * <ul>
 *   <li>{@code fill} the grid with a {@code kind};</li>
 *   <li>{@code border}: a frame {@code width} cells wide (default 1) of a {@code kind} (default {@code wall});</li>
 *   <li>{@code rect}: {@code x, y, w, h} of a {@code kind};</li>
 *   <li>{@code mark} a {@code name} at {@code x, y};</li>
 *   <li>{@code connect}: joins every region of {@code kind} (default {@code floor}) to the biggest with tunnels
 *       {@code width} wide (default 1), for generators that can leave islands (wave function collapse).</li>
 * </ul>
 */
@PublicApi
public final class BasicSteps {

    private BasicSteps() {
    }

    public static void register(StepRegistry r) {
        r.step("fill", () -> new Step() {
            @Override
            public void run(GenContext c) {
                c.grid().fill(c.kind("kind", "empty"));
            }

            @Override
            public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
                kinds.id(p.getString("kind", "empty"));
            }
        });
        r.step("border", () -> new Step() {
            @Override
            public void run(GenContext c) {
                IntGrid g = c.grid();
                int kind = c.kind("kind", "wall");
                int w = c.params().getInt("width", 1);
                for (int y = 0; y < g.height(); y++) {
                    for (int x = 0; x < g.width(); x++) {
                        if (x < w || y < w || x >= g.width() - w || y >= g.height() - w) {
                            g.set(x, y, kind);
                        }
                    }
                }
            }

            @Override
            public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
                kinds.id(p.getString("kind", "wall"));
            }
        });
        r.step("rect", () -> new Step() {
            @Override
            public void run(GenContext c) {
                JsonValue p = c.params();
                c.grid().fill(p.getInt("x"), p.getInt("y"), p.getInt("w"), p.getInt("h"), c.kind("kind", "floor"));
            }

            @Override
            public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
                for (String f : new String[] {"x", "y", "w", "h"}) {
                    if (!p.has(f)) {
                        problems.add("needs \"" + f + "\"");
                    }
                }
                kinds.id(p.getString("kind", "floor"));
            }
        });
        r.step("connect", () -> new Step() {
            @Override
            public void run(GenContext c) {
                Carve.connect(c.grid(), c.kind("kind", "floor"), c.params().getInt("width", 1),
                        new dev.ember2d.kit.procgen.grid.GridRegions());
            }

            @Override
            public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
                kinds.id(p.getString("kind", "floor"));
            }
        });
        r.step("mark", () -> new Step() {
            @Override
            public void run(GenContext c) {
                JsonValue p = c.params();
                c.grid().mark(p.getString("name"), p.getInt("x"), p.getInt("y"));
            }

            @Override
            public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
                if (!p.has("name") || !p.has("x") || !p.has("y")) {
                    problems.add("needs \"name\", \"x\" and \"y\"");
                }
            }
        });
    }
}
