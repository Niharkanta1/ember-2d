package dev.ember2d.editor.material;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * Undo and redo for one Material tab (F-059), as the other tabs keep it: snapshots of the immutable document, at most
 * {@link #LIMIT} steps, and "unsaved" follows the content. A drag changes the document live with {@link #change} and
 * becomes one step with {@link #commit} when the widget is let go.
 */
final class MaterialHistory {

    static final int LIMIT = 100;

    private record Edit(MaterialDocument before, MaterialDocument after, String label) {
    }

    private final Deque<Edit> undo = new ArrayDeque<>();
    private final Deque<Edit> redo = new ArrayDeque<>();
    private MaterialDocument current;
    private MaterialDocument saved;
    private MaterialDocument pending;   // the document before the change in progress

    MaterialHistory(MaterialDocument loaded) {
        reset(loaded);
    }

    MaterialDocument current() {
        return current;
    }

    /** Shows a change now; it becomes undoable at {@link #commit}. */
    void change(MaterialDocument after) {
        Objects.requireNonNull(after, "after");
        if (pending == null) {
            pending = current;
        }
        current = after;
    }

    /** Ends the change in progress as one step; nothing when it changed nothing. */
    void commit(String label) {
        MaterialDocument before = pending;
        pending = null;
        if (before == null || before.sameContent(current)) {
            return;
        }
        undo.addLast(new Edit(before, current, label));
        if (undo.size() > LIMIT) {
            undo.removeFirst();
        }
        redo.clear();
    }

    /** A change and its commit. */
    void record(MaterialDocument after, String label) {
        change(after);
        commit(label);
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

    void undo() {
        commit(null);
        Edit e = undo.pollLast();
        if (e != null) {
            redo.addLast(e);
            current = e.before();
        }
    }

    void redo() {
        commit(null);
        Edit e = redo.pollLast();
        if (e != null) {
            undo.addLast(e);
            current = e.after();
        }
    }

    boolean dirty() {
        return !current.sameContent(saved);
    }

    void markSaved() {
        saved = current;
    }

    MaterialDocument saved() {
        return saved;
    }

    /** Starts again from a document read from disk. */
    void reset(MaterialDocument loaded) {
        current = Objects.requireNonNull(loaded, "loaded");
        saved = loaded;
        pending = null;
        undo.clear();
        redo.clear();
    }
}
