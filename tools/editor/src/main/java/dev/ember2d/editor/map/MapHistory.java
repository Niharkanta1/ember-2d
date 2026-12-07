package dev.ember2d.editor.map;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Undo/redo for an open map (F-056), as {@link SceneHistory} does for scenes: at most {@link #LIMIT} steps. Tile
 * edits of one stroke (same stroke key, until {@link #endStroke}) merge into one step, keeping each cell's first old
 * and last new gid. Also remembers the step that was last saved, so "unsaved" follows the content.
 */
final class MapHistory {

    static final int LIMIT = 100;

    private final Deque<MapDocument.Change> undo = new ArrayDeque<>();
    private final Deque<MapDocument.Change> redo = new ArrayDeque<>();
    private MapDocument.Change saved;
    private boolean savedUndone;
    private String openStroke;

    /** Records a change that was already applied. Empty tile changes record nothing. */
    void record(MapDocument.Change change, String strokeKey) {
        Objects.requireNonNull(change, "change");
        if (change instanceof MapDocument.TileChange t && t.indices().length == 0) {
            return;
        }
        MapDocument.Change last = undo.peekLast();
        if (strokeKey != null && strokeKey.equals(openStroke) && last instanceof MapDocument.TileChange a
                && change instanceof MapDocument.TileChange b && a.grid() == b.grid()) {
            undo.removeLast();
            undo.addLast(merge(a, b));
        } else {
            if (saved != null && redo.contains(saved)) {
                savedUndone = true;   // the saved state can no longer be reached
            }
            undo.addLast(change);
            if (undo.size() > LIMIT) {
                undo.removeFirst();
            }
        }
        redo.clear();
        openStroke = strokeKey;
    }

    private static MapDocument.TileChange merge(MapDocument.TileChange a, MapDocument.TileChange b) {
        Map<Integer, int[]> cells = new LinkedHashMap<>();
        for (int i = 0; i < a.indices().length; i++) {
            cells.put(a.indices()[i], new int[] {a.before()[i], a.after()[i]});
        }
        for (int i = 0; i < b.indices().length; i++) {
            int[] old = cells.get(b.indices()[i]);
            cells.put(b.indices()[i], new int[] {old != null ? old[0] : b.before()[i], b.after()[i]});
        }
        int n = cells.size();
        int[] idx = new int[n];
        int[] before = new int[n];
        int[] after = new int[n];
        int k = 0;
        for (Map.Entry<Integer, int[]> e : cells.entrySet()) {
            idx[k] = e.getKey();
            before[k] = e.getValue()[0];
            after[k] = e.getValue()[1];
            k++;
        }
        return new MapDocument.TileChange(a.label(), a.grid(), idx, before, after);
    }

    /** The mouse was released: the next tile edit starts a new step. */
    void endStroke() {
        openStroke = null;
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

    /** Takes back the last step on {@code document}; false when there is none. */
    boolean undo(MapDocument document) {
        MapDocument.Change c = undo.pollLast();
        if (c == null) {
            return false;
        }
        c.apply(document, true);
        redo.addLast(c);
        openStroke = null;
        return true;
    }

    boolean redo(MapDocument document) {
        MapDocument.Change c = redo.pollLast();
        if (c == null) {
            return false;
        }
        c.apply(document, false);
        undo.addLast(c);
        openStroke = null;
        return true;
    }

    /** The current state was saved. */
    void markSaved() {
        saved = undo.peekLast();
        savedUndone = false;
        openStroke = null;
    }

    /** Whether the map differs from the last save (or load). */
    boolean dirty() {
        return savedUndone || undo.peekLast() != saved;
    }

    int size() {
        return undo.size();
    }
}
