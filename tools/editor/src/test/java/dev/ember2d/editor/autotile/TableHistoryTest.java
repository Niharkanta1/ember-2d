package dev.ember2d.editor.autotile;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.autotile.AutotileTableDocument.WeightedTile;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Undo/redo of a bitmask table (F-057): merge keys, the step limit and the saved marker. */
class TableHistoryTest {

    private static AutotileTableDocument tile(AutotileTableDocument d, int mask, int tile, float weight) {
        return d.withTiles(mask, List.of(new WeightedTile(tile, weight)));
    }

    @Test
    void editsWithTheSameKeyMergeUntilTheStepCloses() {
        AutotileTableDocument start = AutotileTableDocument.create(Masks.WANG16, "rock", "t");
        TableHistory h = new TableHistory(start);
        AutotileTableDocument a = tile(start, 1, 2, 1f);
        h.record(a, "Assign", null);
        AutotileTableDocument b = a.withTiles(1, List.of(new WeightedTile(2, 1f), new WeightedTile(3, 2f)));
        h.record(b, "Weight", "weight:1");
        AutotileTableDocument c = a.withTiles(1, List.of(new WeightedTile(2, 1f), new WeightedTile(3, 4f)));
        h.record(c, "Weight", "weight:1");
        assertThat(h.size()).isEqualTo(2);
        h.closeStep();
        h.record(a.withTiles(1, List.of(new WeightedTile(2, 1f), new WeightedTile(3, 5f))), "Weight", "weight:1");
        assertThat(h.size()).isEqualTo(3);
        h.record(h.current(), "Nothing", null);
        assertThat(h.size()).as("an unchanged document records nothing").isEqualTo(3);

        assertThat(h.undo()).isSameAs(c);
        assertThat(h.undo()).isSameAs(a);
        assertThat(h.redoLabel()).isEqualTo("Weight");
        assertThat(h.redo()).isSameAs(c);
        assertThat(h.undo()).isSameAs(a);
        assertThat(h.undo()).isSameAs(start);
        assertThat(h.undo()).isNull();
    }

    @Test
    void keepsAtMostTheLimit() {
        AutotileTableDocument d = AutotileTableDocument.create(Masks.WANG16, "rock", "t");
        TableHistory h = new TableHistory(d);
        for (int i = 0; i < TableHistory.LIMIT + 20; i++) {
            d = tile(d, 0, i, 1f);
            h.record(d, "Assign", null);
        }
        assertThat(h.size()).isEqualTo(TableHistory.LIMIT);
        int undone = 0;
        while (h.undo() != null) {
            undone++;
        }
        assertThat(undone).isEqualTo(TableHistory.LIMIT);
    }

    @Test
    void dirtyFollowsTheContent() {
        AutotileTableDocument start = AutotileTableDocument.create(Masks.WANG16, "rock", "t");
        TableHistory h = new TableHistory(start);
        assertThat(h.dirty()).isFalse();
        h.record(tile(start, 1, 1, 1f), "Assign", null);
        assertThat(h.dirty()).isTrue();
        h.undo();
        assertThat(h.dirty()).isFalse();
        h.redo();
        h.markSaved();
        assertThat(h.dirty()).isFalse();
        h.record(tile(h.current(), 2, 1, 1f), "Assign", null);
        h.record(h.current().withTiles(2, List.of()), "Clear", null);
        assertThat(h.dirty()).as("back to the saved content").isFalse();
    }
}
