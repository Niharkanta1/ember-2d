package dev.ember2d.editor.prefab;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Per-prefab undo (F-053), with the scene history's rules. */
class PrefabHistoryTest {

    private final PrefabDocument start = PrefabDocument.empty("coin", 1).addComponent("Health");

    @Test
    void typingMergesUntilTheStepClosesAndDirtyFollowsTheContent() {
        PrefabHistory history = new PrefabHistory(start);
        history.record(start.updateComponent("Health", "{\"max\": 1}"), "Health", "Edit Health.max", "f:max");
        history.record(start.updateComponent("Health", "{\"max\": 12}"), "Health", "Edit Health.max", "f:max");
        assertThat(history.undoSize()).isEqualTo(1);
        history.closeStep();
        history.record(history.current().removeComponent("Health"), null, "Remove Health", null);
        assertThat(history.undoSize()).isEqualTo(2);
        assertThat(history.dirty()).isTrue();

        assertThat(history.undo().component()).isEqualTo("Health");
        assertThat(history.undo().document()).isEqualTo(start);
        assertThat(history.dirty()).as("back to the loaded file").isFalse();
        assertThat(history.redo().label()).isEqualTo("Edit Health.max");
        history.markSaved(history.current());
        assertThat(history.dirty()).isFalse();
    }

    @Test
    void anUnchangedDocumentRecordsNothingAndHistoryIsLimited() {
        PrefabHistory history = new PrefabHistory(start);
        history.record(start, "Health", "Nothing", null);
        assertThat(history.canUndo()).isFalse();
        PrefabDocument doc = start;
        for (int i = 0; i < PrefabHistory.LIMIT + 5; i++) {
            doc = doc.updateComponent("Health", "{\"max\": " + i + "}");
            history.record(doc, "Health", "Edit", null);
        }
        assertThat(history.undoSize()).isEqualTo(PrefabHistory.LIMIT);
    }

    @Test
    void renamedGivesEveryStepTheNewId() {
        PrefabHistory history = new PrefabHistory(start);
        history.record(start.addComponent("Sprite"), "Sprite", "Add Sprite", null);
        history.renamed("gem");
        assertThat(history.current().id()).isEqualTo("gem");
        assertThat(history.undo().document().id()).isEqualTo("gem");
        assertThat(history.dirty()).isFalse();
    }
}
