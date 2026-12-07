package dev.ember2d.editor.autotile;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * Undo/redo for an open bitmask table (F-057), as {@code SceneHistory} does for scenes: snapshots of the immutable
 * {@link AutotileTableDocument}, at most {@link #LIMIT} steps. Edits with the same merge key go into one step until
 * {@link #closeStep} (a weight field losing focus). Remembers the document last saved, so "unsaved" follows the
 * content.
 */
final class TableHistory {

    static final int LIMIT = 100;

    private record Edit(AutotileTableDocument before, AutotileTableDocument after, String label, String mergeKey) {
    }

    private final Deque<Edit> undo = new ArrayDeque<>();
    private final Deque<Edit> redo = new ArrayDeque<>();
    private AutotileTableDocument current;
    private AutotileTableDocument saved;
    private boolean stepOpen;

    TableHistory(AutotileTableDocument loaded) {
        this.current = Objects.requireNonNull(loaded, "loaded");
        this.saved = loaded;
    }

    AutotileTableDocument current() {
        return current;
    }

    /** Records the edit that produced {@code after}; an edit that changes nothing records nothing. */
    void record(AutotileTableDocument after, String label, String mergeKey) {
        Objects.requireNonNull(after, "after");
        if (after.sameAs(current)) {
            return;
        }
        Edit last = undo.peekLast();
        if (stepOpen && mergeKey != null && last != null && mergeKey.equals(last.mergeKey())) {
            undo.removeLast();
            undo.addLast(new Edit(last.before(), after, label, mergeKey));
        } else {
            undo.addLast(new Edit(current, after, label, mergeKey));
            if (undo.size() > LIMIT) {
                undo.removeFirst();
            }
        }
        redo.clear();
        current = after;
        stepOpen = mergeKey != null;
    }

    /** The edited field lost focus: the next edit starts a new step. */
    void closeStep() {
        stepOpen = false;
    }

    boolean canUndo() {
        return !undo.isEmpty();
    }

    boolean canRedo() {
        return !redo.isEmpty();
    }

    String undoLabel() {
        return undo.isEmpty() ? null : undo.peekLast().label();
    }

    String redoLabel() {
        return redo.isEmpty() ? null : redo.peekLast().label();
    }

    /** Takes back the last step; returns the document to show, or null when there is none. */
    AutotileTableDocument undo() {
        Edit e = undo.pollLast();
        if (e == null) {
            return null;
        }
        redo.addLast(e);
        stepOpen = false;
        current = e.before();
        return current;
    }

    AutotileTableDocument redo() {
        Edit e = redo.pollLast();
        if (e == null) {
            return null;
        }
        undo.addLast(e);
        stepOpen = false;
        current = e.after();
        return current;
    }

    /** The current document was saved. */
    void markSaved() {
        saved = current;
        stepOpen = false;
    }

    /** Whether the table differs from the last save (or load). */
    boolean dirty() {
        return !current.sameAs(saved);
    }

    int size() {
        return undo.size();
    }
}
