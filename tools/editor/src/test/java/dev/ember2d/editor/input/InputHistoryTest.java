package dev.ember2d.editor.input;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Undo and redo for the Input tab (F-063). */
class InputHistoryTest {

    @Test
    void aDragIsOneStepAndUndoRedoFollowTheText() {
        InputHistory h = new InputHistory("a");
        h.change("b");
        h.change("c");
        assertThat(h.dirty()).isTrue();
        h.commit("Move joystick");
        assertThat(h.undoLabel()).isEqualTo("Move joystick");
        h.undo();
        assertThat(h.current()).isEqualTo("a");
        assertThat(h.dirty()).isFalse();
        h.redo();
        assertThat(h.current()).isEqualTo("c");
        h.markSaved();
        h.record("d", "Add binding");
        h.undo();
        assertThat(h.dirty()).isFalse();
        assertThat(h.canRedo()).isTrue();
        h.record("e", "Remove binding");
        assertThat(h.canRedo()).as("a new edit drops redo").isFalse();
    }

    @Test
    void keepsAtMostTheLimit() {
        InputHistory h = new InputHistory("0");
        for (int i = 1; i <= InputHistory.LIMIT + 10; i++) {
            h.record(Integer.toString(i), "edit");
        }
        int steps = 0;
        while (h.canUndo()) {
            h.undo();
            steps++;
        }
        assertThat(steps).isEqualTo(InputHistory.LIMIT);
        assertThat(h.current()).isEqualTo("10");
    }
}
