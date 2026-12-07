package dev.ember2d.editor.animation;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * Undo and redo for one open animation file (F-058), as {@code TableHistory} does for autotile tables: snapshots of the
 * immutable document, at most {@link #LIMIT} steps. Remembers the document last saved, so "unsaved" follows the
 * content (undoing back to the saved file is not unsaved).
 */
final class AnimationHistory<D extends AnimationDocument> {

    static final int LIMIT = 100;

    private record Edit<D>(D before, D after, String label) {
    }

    private final Deque<Edit<D>> undo = new ArrayDeque<>();
    private final Deque<Edit<D>> redo = new ArrayDeque<>();
    private D current;
    private D saved;

    AnimationHistory(D loaded) {
        this.current = Objects.requireNonNull(loaded, "loaded");
        this.saved = loaded;
    }

    D current() {
        return current;
    }

    /** Records the edit that produced {@code after}; an edit that changes nothing records nothing. */
    void record(D after, String label) {
        Objects.requireNonNull(after, "after");
        if (after.sameAs(current)) {
            return;
        }
        undo.addLast(new Edit<>(current, after, label));
        if (undo.size() > LIMIT) {
            undo.removeFirst();
        }
        redo.clear();
        current = after;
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
    D undo() {
        Edit<D> e = undo.pollLast();
        if (e == null) {
            return null;
        }
        redo.addLast(e);
        current = e.before();
        return current;
    }

    D redo() {
        Edit<D> e = redo.pollLast();
        if (e == null) {
            return null;
        }
        undo.addLast(e);
        current = e.after();
        return current;
    }

    void markSaved() {
        saved = current;
    }

    /** Whether the file differs from the last save (or load). */
    boolean dirty() {
        return !current.sameAs(saved);
    }

    /** The file was read again from disk: a fresh start. */
    void reset(D loaded) {
        undo.clear();
        redo.clear();
        current = Objects.requireNonNull(loaded, "loaded");
        saved = loaded;
    }
}
