package dev.ember2d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MinimapGridsTest {

    @Test
    void oneColourPerCellByKind() {
        CellKinds kinds = new CellKinds(List.of("empty", "floor", "wall", "lava"));
        IntGrid grid = new IntGrid(3, 2);
        grid.set(0, 0, kinds.id("wall"));
        grid.set(1, 0, kinds.id("floor"));
        grid.set(2, 0, kinds.id("lava"));
        grid.set(0, 1, kinds.id("floor"));
        int[] c = MinimapGrids.of(grid, kinds, MinimapGrids.defaults());
        assertThat(c).containsExactly(0x3A3550FF, 0xB8B0C8FF, 0, 0xB8B0C8FF, 0, 0);

        Map<String, Integer> mine = Map.of("lava", 0xFF4000FF);
        assertThat(MinimapGrids.of(grid, kinds, mine)).containsExactly(0, 0, 0xFF4000FF, 0, 0, 0);
    }
}
