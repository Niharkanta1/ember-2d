package dev.ember2d.editor.scene;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Undo/redo of scene edits (F-048): steps, labels, merging, redo clearing, the limit, the saved marker. */
class SceneHistoryTest {

    private final EcsSceneDocument empty = EcsSceneDocument.empty();
    private final SceneHistory history = new SceneHistory(empty, SceneHistory.Selection.NONE);

    private static String id(EcsSceneDocument document, int index) {
        return document.entities().get(index).id();
    }

    private static SceneHistory.Selection select(String entityId) {
        return new SceneHistory.Selection(entityId, null);
    }

    @Test
    void undoAndRedoRestoreDocumentsSelectionAndLabels() {
        EcsSceneDocument one = empty.addEntity();
        history.record(one, select(id(one, 0)), "Add Entity", null);
        EcsSceneDocument named = one.updateEntity(id(one, 0), "Hello", List.of());
        history.record(named, select(id(one, 0)), "Edit Name", "name:" + id(one, 0));

        assertThat(history.undoLabel()).isEqualTo("Edit Name");
        SceneHistory.Step step = history.undo();
        assertThat(step.document()).isEqualTo(one);
        assertThat(step.selection().entityId()).isEqualTo(id(one, 0));
        assertThat(step.label()).isEqualTo("Edit Name");
        assertThat(history.undoLabel()).isEqualTo("Add Entity");
        assertThat(history.redoLabel()).isEqualTo("Edit Name");

        SceneHistory.Step back = history.undo();
        assertThat(back.document()).isEqualTo(empty);
        assertThat(back.selection()).isEqualTo(SceneHistory.Selection.NONE);
        assertThat(history.canUndo()).isFalse();
        assertThat(history.undo()).isNull();

        assertThat(history.redo().document()).isEqualTo(one);
        assertThat(history.redo().document()).isEqualTo(named);
        assertThat(history.canRedo()).isFalse();
        assertThat(history.redo()).isNull();
    }

    @Test
    void typingInOneFieldIsOneStepUntilTheFieldIsClosed() {
        EcsSceneDocument one = empty.addEntity();
        history.record(one, select(id(one, 0)), "Add Entity", null);
        String key = "name:" + id(one, 0);
        for (String name : List.of("H", "He", "Hel", "Hello")) {
            history.record(one.updateEntity(id(one, 0), name, List.of()), select(id(one, 0)), "Edit Name", key);
        }
        assertThat(history.undoSize()).isEqualTo(2);

        history.closeStep();
        history.record(one.updateEntity(id(one, 0), "Hello!", List.of()), select(id(one, 0)), "Edit Name", key);
        assertThat(history.undoSize()).isEqualTo(3);

        history.undo();
        assertThat(history.undo().document().entities().get(0).name()).isEqualTo(one.entities().get(0).name());
    }

    @Test
    void aDifferentKeyOrAnUnmergeableEditStartsANewStep() {
        EcsSceneDocument one = empty.addEntity();
        history.record(one, null, "Add Entity", null);
        EcsSceneDocument two = one.addEntity();
        history.record(two, null, "Add Entity", null);   // null keys never merge
        EcsSceneDocument named = two.updateEntity(id(two, 0), "A", List.of());
        history.record(named, null, "Edit Name", "name:" + id(two, 0));
        history.record(named.updatePlacement(id(two, 0), null, 3f, 0f), null, "Edit Position",
                "position:" + id(two, 0));

        assertThat(history.undoSize()).isEqualTo(4);
    }

    @Test
    void aNewEditClearsRedoAndAnUnchangedDocumentRecordsNothing() {
        EcsSceneDocument one = empty.addEntity();
        history.record(one, null, "Add Entity", null);
        history.undo();
        assertThat(history.canRedo()).isTrue();

        EcsSceneDocument other = empty.addEntity();
        history.record(other, null, "Add Entity", null);
        assertThat(history.canRedo()).isFalse();

        history.record(other, null, "Nothing", null);
        assertThat(history.undoSize()).isEqualTo(1);
    }

    @Test
    void theOldestStepsAreDroppedPastTheLimit() {
        EcsSceneDocument document = empty;
        for (int i = 0; i < SceneHistory.LIMIT + 5; i++) {
            document = document.addEntity();
            history.record(document, null, "Add Entity", null);
        }
        assertThat(history.undoSize()).isEqualTo(SceneHistory.LIMIT);

        SceneHistory.Step oldest = null;
        while (history.canUndo()) {
            oldest = history.undo();
        }
        assertThat(oldest.document().entities()).hasSize(5);   // the first five steps were dropped
    }

    @Test
    void dirtyFollowsTheSavedDocumentThroughUndoAndRedo() {
        assertThat(history.dirty(empty)).isFalse();
        EcsSceneDocument one = empty.addEntity();
        history.record(one, null, "Add Entity", null);
        assertThat(history.dirty(history.current())).isTrue();

        history.markSaved(one);
        assertThat(history.dirty(history.current())).isFalse();
        EcsSceneDocument moved = one.updatePlacement(id(one, 0), null, 0f, 3f);
        history.record(moved, null, "Edit Position", "position:" + id(one, 0));
        assertThat(history.dirty(history.current())).isTrue();

        history.undo();
        assertThat(history.dirty(history.current())).isFalse();   // back to the saved state
        history.undo();
        assertThat(history.dirty(history.current())).isTrue();
        history.redo();
        assertThat(history.dirty(history.current())).isFalse();
    }

    @Test
    void undoRestoresTheSelectionFromBeforeTheEdit() {
        EcsSceneDocument two = empty.addEntity().addEntity();
        history.record(two, select(id(two, 1)), "Add Entity", null);
        history.select(new SceneHistory.Selection(id(two, 0), null));   // the user selects the first one
        EcsSceneDocument removed = two.removeEntity(id(two, 0));
        history.record(removed, SceneHistory.Selection.NONE, "Remove Entity", null);

        SceneHistory.Step step = history.undo();
        assertThat(step.document()).isEqualTo(two);
        assertThat(step.selection().entityId()).isEqualTo(id(two, 0));
    }
}
