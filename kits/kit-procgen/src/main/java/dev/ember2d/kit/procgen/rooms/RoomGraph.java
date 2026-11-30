package dev.ember2d.kit.procgen.rooms;

import java.util.ArrayList;
import java.util.List;
import dev.ember2d.core.PublicApi;

/**
 * The rooms of a stitched level and how they connect (F-040), shared by the stitching steps as {@code "rooms"}: for
 * placement rules (rooms with a tag, depth from the start, the main path) and the debug overlay.
 */
@PublicApi
public final class RoomGraph {

    /** A placed room. */
    public static final class Node {
        public final Room room;
        /** The room's bottom-left cell in the level. */
        public final int x;
        public final int y;
        /** Rooms from the start (the start is 0). */
        public int depth;
        /** On the path from the start to the exit. */
        public boolean main;
        public final List<Node> links = new ArrayList<>();
        final boolean[] used;

        Node(Room room, int x, int y) {
            this.room = room;
            this.x = x;
            this.y = y;
            used = new boolean[room.connectors.size];
        }

        public int centerX() {
            return x + room.width / 2;
        }

        public int centerY() {
            return y + room.height / 2;
        }

        public boolean contains(int cx, int cy) {
            return cx >= x && cy >= y && cx < x + room.width && cy < y + room.height;
        }
    }

    final List<Node> nodes = new ArrayList<>();
    Node start;
    Node exit;

    public List<Node> nodes() {
        return nodes;
    }

    /** The start room, or null. */
    public Node start() {
        return start;
    }

    /** The exit room, or null. */
    public Node exit() {
        return exit;
    }

    /** The room containing a cell, or null (corridors are in none). */
    public Node at(int x, int y) {
        for (Node n : nodes) {
            if (n.contains(x, y)) {
                return n;
            }
        }
        return null;
    }

    /** How many placed rooms have a tag. */
    public int count(String tag) {
        int c = 0;
        for (Node n : nodes) {
            if (n.room.hasTag(tag)) {
                c++;
            }
        }
        return c;
    }

    void link(Node a, Node b) {
        a.links.add(b);
        b.links.add(a);
    }

    /** Depths from the start by breadth-first search. */
    void depths() {
        for (Node n : nodes) {
            n.depth = -1;
        }
        if (start == null) {
            return;
        }
        List<Node> queue = new ArrayList<>();
        start.depth = 0;
        queue.add(start);
        for (int i = 0; i < queue.size(); i++) {
            Node n = queue.get(i);
            for (Node m : n.links) {
                if (m.depth < 0) {
                    m.depth = n.depth + 1;
                    queue.add(m);
                }
            }
        }
    }
}
