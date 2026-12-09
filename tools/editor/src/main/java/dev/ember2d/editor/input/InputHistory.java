package dev.ember2d.editor.input;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * Undo and redo for one Input tab (F-063), as the UI Layout tab keeps it: snapshots of the file's text (a few KB),
 * at most {@link #LIMIT} steps, and "unsaved" follows the content. Dragging a control in the touch preview or a number
 * field changes the text live with {@link #change} and becomes one step with {@link #commit} when it is let go.
 */
final class InputHistory {

    static final int LIMIT = 100;

    private record Edit(String before, String after, String label) {
    }

    private final Deque<Edit> undo = new ArrayDeque<>();
    private final Deque<Edit> redo = new ArrayDeque<>();
    private String current;
    private String saved;
    private String pending;   // the text before the change in progress

    InputHistory(String loaded) {
        reset(loaded);
    }

    String current() {
        return current;
    }

    /** Shows a change now; it becomes undoable at {@link #commit}. */
    void change(String after) {
        Objects.requireNonNull(after, "after");
        if (pending == null) {
            pending = current;
        }
        current = after;
    }

    /** Ends the change in progress as one step; nothing when it changed nothing. */
    void commit(String label) {
        String before = pending;
        pending = null;
        if (before == null || before.equals(current)) {
            return;
        }
        undo.addLast(new Edit(before, current, label));
        if (undo.size() > LIMIT) {
            undo.removeFirst();
        }
        redo.clear();
    }

    /** A change and its commit. */
    void record(String after, String label) {
        change(after);
        commit(label);
    }

    boolean changing() {
        return pending != null;
    }

    boolean canUndo() {
        return !undo.isEmpty() || pending != null && !pending.equals(current);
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
        return !current.equals(saved);
    }

    void markSaved() {
        saved = current;
    }

    /** Starts again from text read from disk. */
    void reset(String loaded) {
        current = Objects.requireNonNull(loaded, "loaded");
        saved = loaded;
        pending = null;
        undo.clear();
        redo.clear();
    }
}
