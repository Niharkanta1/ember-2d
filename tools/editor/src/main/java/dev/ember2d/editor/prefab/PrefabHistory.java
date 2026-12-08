package dev.ember2d.editor.prefab;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * Undo and redo for one open prefab (F-053), with the scene history's rules (F-048): snapshots of the immutable
 * document with the selected component, edits with the same merge key form one step until {@link #closeStep}, at most
 * {@link #LIMIT} steps, and "unsaved" follows the content.
 */
final class PrefabHistory {

    static final int LIMIT = 100;

    /** A state to show: the document, the selected component (or null), and the step's label. */
    record Step(PrefabDocument document, String component, String label) {
    }

    private record Edit(Step before, Step after, String mergeKey) {
    }

    private final Deque<Edit> undo = new ArrayDeque<>();
    private final Deque<Edit> redo = new ArrayDeque<>();
    private PrefabDocument current;
    private PrefabDocument saved;
    private String component;
    private boolean stepOpen;

    PrefabHistory(PrefabDocument loaded) {
        this.current = Objects.requireNonNull(loaded, "loaded");
        this.saved = loaded;
    }

    PrefabDocument current() {
        return current;
    }

    String component() {
        return component;
    }

    void select(String selected) {
        component = selected;
        stepOpen = false;
    }

    /** Records the edit that produced {@code after}; an unchanged document records nothing. */
    void record(PrefabDocument after, String selected, String label, String mergeKey) {
        Objects.requireNonNull(after, "after");
        if (after.equals(current)) {
            component = selected;
            return;
        }
        Edit last = undo.peekLast();
        if (stepOpen && mergeKey != null && last != null && mergeKey.equals(last.mergeKey())) {
            undo.removeLast();
            undo.addLast(new Edit(last.before(), new Step(after, selected, label), mergeKey));
        } else {
            undo.addLast(new Edit(new Step(current, component, label), new Step(after, selected, label), mergeKey));
            if (undo.size() > LIMIT) {
                undo.removeFirst();
            }
        }
        redo.clear();
        current = after;
        component = selected;
        stepOpen = mergeKey != null;
    }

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
        return undo.isEmpty() ? null : undo.peekLast().after().label();
    }

    String redoLabel() {
        return redo.isEmpty() ? null : redo.peekLast().after().label();
    }

    Step undo() {
        Edit edit = undo.pollLast();
        if (edit == null) {
            return null;
        }
        redo.addLast(edit);
        stepOpen = false;
        current = edit.before().document();
        component = edit.before().component();
        return new Step(current, component, edit.after().label());
    }

    Step redo() {
        Edit edit = redo.pollLast();
        if (edit == null) {
            return null;
        }
        undo.addLast(edit);
        stepOpen = false;
        current = edit.after().document();
        component = edit.after().component();
        return edit.after();
    }

    void markSaved(PrefabDocument document) {
        saved = Objects.requireNonNull(document, "document");
        stepOpen = false;
    }

    boolean dirty() {
        return !saved.equals(current);
    }

    /** The prefab was renamed on disk: every state takes the new ID, so undo cannot bring the old ID back. */
    void renamed(String newId) {
        Deque<Edit> u = new ArrayDeque<>();
        for (Edit e : undo) {
            u.addLast(rename(e, newId));
        }
        Deque<Edit> r = new ArrayDeque<>();
        for (Edit e : redo) {
            r.addLast(rename(e, newId));
        }
        undo.clear();
        undo.addAll(u);
        redo.clear();
        redo.addAll(r);
        current = current.withId(newId);
        saved = saved.withId(newId);
    }

    private static Edit rename(Edit e, String id) {
        return new Edit(new Step(e.before().document().withId(id), e.before().component(), e.before().label()),
                new Step(e.after().document().withId(id), e.after().component(), e.after().label()), e.mergeKey());
    }

    int undoSize() {
        return undo.size();
    }
}
