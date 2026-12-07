package dev.ember2d.editor.scene;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * Undo/redo for the open scene (F-048), without UI: snapshots of the immutable {@link EcsSceneDocument} with the
 * selection and a label. Edits with the same merge key go into one step until {@link #closeStep}; at most
 * {@link #LIMIT} undo steps are kept. Also remembers the document last saved or loaded, so "unsaved" can follow the
 * content ({@link #dirty}).
 */
public final class SceneHistory {

    static final int LIMIT = 100;

    /** The entity and component selected in the World panel and Inspector; either may be null. */
    public record Selection(String entityId, String componentType) {
        public static final Selection NONE = new Selection(null, null);
    }

    /** A state to show: the document, its selection, and the label of the edit that produced (or undid) it. */
    public record Step(EcsSceneDocument document, Selection selection, String label) {
    }

    /** One undoable edit: the state before and after it. */
    private record Edit(Step before, Step after, String mergeKey) {
    }

    private final Deque<Edit> undo = new ArrayDeque<>();
    private final Deque<Edit> redo = new ArrayDeque<>();
    private EcsSceneDocument current;
    private EcsSceneDocument saved;
    private Selection selection;
    private boolean stepOpen;

    public SceneHistory(EcsSceneDocument loaded, Selection selection) {
        this.current = Objects.requireNonNull(loaded, "loaded");
        this.saved = loaded;
        this.selection = selection == null ? Selection.NONE : selection;
    }

    /**
     * Records the edit that turned the current document into {@code after}. When {@code mergeKey} is not null and
     * equals the open step's key, the open step's result is replaced instead of adding a step. An unchanged document
     * records nothing.
     */
    public void record(EcsSceneDocument after, Selection afterSelection, String label, String mergeKey) {
        Objects.requireNonNull(after, "after");
        Selection sel = afterSelection == null ? Selection.NONE : afterSelection;
        if (after.equals(current)) {
            selection = sel;
            return;
        }
        Edit last = undo.peekLast();
        if (stepOpen && mergeKey != null && last != null && mergeKey.equals(last.mergeKey())) {
            undo.removeLast();
            undo.addLast(new Edit(last.before(), new Step(after, sel, label), mergeKey));
        } else {
            undo.addLast(new Edit(new Step(current, selection, label), new Step(after, sel, label), mergeKey));
            if (undo.size() > LIMIT) {
                undo.removeFirst();
            }
        }
        redo.clear();
        current = after;
        selection = sel;
        stepOpen = mergeKey != null;
    }

    /** The edited widget lost focus: the next edit starts a new step even with the same key. */
    public void closeStep() {
        stepOpen = false;
    }

    /** Selection changed without an edit (kept so undo can restore what was selected before the next edit). */
    public void select(Selection selected) {
        selection = selected == null ? Selection.NONE : selected;
        stepOpen = false;
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    /** Label of the step {@link #undo} would take back, or null. */
    public String undoLabel() {
        return undo.isEmpty() ? null : undo.peekLast().after().label();
    }

    /** Label of the step {@link #redo} would apply again, or null. */
    public String redoLabel() {
        return redo.isEmpty() ? null : redo.peekLast().after().label();
    }

    /** Takes back the last step and returns the state to show, or null when there is nothing to undo. */
    public Step undo() {
        Edit edit = undo.pollLast();
        if (edit == null) {
            return null;
        }
        redo.addLast(edit);
        stepOpen = false;
        current = edit.before().document();
        selection = edit.before().selection();
        return new Step(current, selection, edit.after().label());
    }

    /** Applies the last undone step again and returns the state to show, or null when there is nothing to redo. */
    public Step redo() {
        Edit edit = redo.pollLast();
        if (edit == null) {
            return null;
        }
        undo.addLast(edit);
        stepOpen = false;
        current = edit.after().document();
        selection = edit.after().selection();
        return edit.after();
    }

    /** The document was saved: it is the new "saved" state. History is kept. */
    public void markSaved(EcsSceneDocument document) {
        saved = Objects.requireNonNull(document, "document");
        stepOpen = false;
    }

    /** Whether {@code document} differs from the last saved or loaded document. */
    public boolean dirty(EcsSceneDocument document) {
        return !saved.equals(document);
    }

    EcsSceneDocument current() {
        return current;
    }

    int undoSize() {
        return undo.size();
    }
}
