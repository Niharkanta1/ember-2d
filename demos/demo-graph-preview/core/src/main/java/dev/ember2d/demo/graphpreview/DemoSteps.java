package dev.ember2d.demo.graphpreview;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.kit.platformer.JumpReachability;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.ParamInfo;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.StepInfo;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.StepSetup;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * The game's own steps (F-075): the platformer's jump check ({@code jump}: 3 cells up, 5 across, through
 * {@code rock}) and a {@code lanterns} step that hangs a lantern on floor cells under a wall, at least
 * {@code every} cells apart. The game registers them itself ({@link Levels#generator}); the editor's Level Graph
 * preview finds this class through {@code META-INF/services/dev.ember2d.kit.procgen.StepSetup}, so it generates the
 * same levels as the game.
 */
public final class DemoSteps implements StepSetup {

    @Override
    public void register(StepRegistry steps) {
        steps.reach("jump", new JumpReachability(3, 5, new String[] {"rock"}, new String[0]));
        steps.step("lanterns", Lanterns::new, new StepInfo(StepInfo.PLACE,
                "Hangs a lantern prefab on floor cells with a wall above, at least `every` cells apart.",
                List.of(ParamInfo.of("on", ParamInfo.Type.KIND, "floor", "The floor kind lanterns stand on."),
                        ParamInfo.of("wall", ParamInfo.Type.KIND, "wall", "The kind that must be above the cell."),
                        ParamInfo.number("every", ParamInfo.Type.INT, "6", 2, 20, "Least distance between lanterns."),
                        ParamInfo.of("prefab", ParamInfo.Type.STRING, "pickup/heart", "The prefab placed.")),
                false));
    }

    /** The lanterns step: deterministic for the step's random stream, so the editor and the game agree. */
    static final class Lanterns implements Step {

        @Override
        public void run(GenContext c) {
            JsonValue p = c.params();
            IntGrid grid = c.grid();
            int on = c.kind("on", "floor");
            int wall = c.kind("wall", "wall");
            int every = Math.max(1, p.getInt("every", 6));
            String prefab = p.getString("prefab", "pickup/heart");
            int w = grid.width();
            IntArray cells = new IntArray();
            for (int y = 0; y < grid.height() - 1; y++) {
                for (int x = 0; x < w; x++) {
                    if (grid.get(x, y) == on && grid.get(x, y + 1) == wall) {
                        cells.add(y * w + x);
                    }
                }
            }
            RandomXS rng = c.rng();
            for (int k = cells.size - 1; k > 0; k--) {
                int j = rng.nextInt(k + 1);
                int t = cells.get(k);
                cells.set(k, cells.get(j));
                cells.set(j, t);
            }
            IntArray placed = new IntArray();
            for (int k = 0; k < cells.size; k++) {
                int i = cells.get(k);
                boolean near = false;
                for (int q = 0; q < placed.size && !near; q++) {
                    int o = placed.get(q);
                    near = Math.max(Math.abs(o % w - i % w), Math.abs(o / w - i / w)) < every;
                }
                if (!near) {
                    placed.add(i);
                    c.objects().add(prefab, i % w + 0.5f, i / w + 0.5f);
                }
            }
            if (placed.size == 0) {
                throw c.fail("no floor cell under a wall for a lantern");
            }
        }

        @Override
        public void validate(JsonValue params, CellKinds kinds, List<String> problems) {
            for (String k : new String[] {"on", "wall"}) {
                String name = params.getString(k, k.equals("on") ? "floor" : "wall");
                if (!kinds.has(name)) {
                    problems.add(k + ": unknown kind \"" + name + "\"");
                }
            }
        }
    }
}
