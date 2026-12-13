package dev.ember2d.kit.procgen.gen;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.Arrays;
import java.util.List;

/**
 * The {@code road} step (F-078): carves the cheapest way from a mark to each of some marks as a road, so they can be
 * reached however the terrain fell (roads across water are bridges).
 * <ul>
 *   <li>{@code from}: a mark (default {@code start}); {@code to}: a list of marks (required);</li>
 *   <li>{@code kind}: the road's cell kind (required); {@code costs}: {kind: cost} per step onto a cell of that kind
 *   (default 1; 0 or less: never crossed);</li>
 *   <li>a missing mark fails the attempt, and so does a mark that cannot be reached.</li>
 * </ul>
 * Each road is the cheapest path by Dijkstra's search (ties broken by cell index, so every platform digs the same).
 */
public final class RoadStep implements Step {

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        IntGrid g = c.grid();
        int w = g.width();
        int n = w * g.height();
        int road = c.kind("kind", "road");
        int[] cost = new int[c.kinds().size()];
        Arrays.fill(cost, 1);
        JsonValue costs = p.get("costs");
        for (JsonValue e = costs == null ? null : costs.child; e != null; e = e.next) {
            cost[c.kinds().id(e.name)] = e.asInt();
        }
        cost[road] = Math.max(1, cost[road]);
        String fromName = p.getString("from", "start");
        GridPoint2 from = g.mark(fromName);
        if (from == null) {
            throw c.fail("no mark \"" + fromName + "\" to start the roads from");
        }
        int[] dist = new int[n];
        int[] parent = new int[n];
        long[] heap = new long[n * 2 + 8];
        for (JsonValue t = p.get("to").child; t != null; t = t.next) {
            GridPoint2 to = g.mark(t.asString());
            if (to == null) {
                throw c.fail("no mark \"" + t.asString() + "\" to lead a road to");
            }
            int goal = to.y * w + to.x;
            int start = from.y * w + from.x;
            Arrays.fill(dist, Integer.MAX_VALUE);
            Arrays.fill(parent, -1);
            dist[start] = 0;
            int size = 0;
            heap[size++] = (long) start;   // cost 0 in the high half
            boolean found = false;
            while (size > 0) {
                long top = heap[0];
                heap[0] = heap[--size];
                down(heap, size, 0);
                int i = (int) (top & 0xFFFFFFFFL);
                int d = (int) (top >>> 32);
                if (d > dist[i]) {
                    continue;
                }
                if (i == goal) {
                    found = true;
                    break;
                }
                int x = i % w;
                int y = i / w;
                for (int k = 0; k < 4; k++) {
                    int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0);
                    int ny = y + (k == 2 ? 1 : k == 3 ? -1 : 0);
                    if (!g.inside(nx, ny)) {
                        continue;
                    }
                    int j = ny * w + nx;
                    int step = cost[g.get(nx, ny)];
                    if (step <= 0) {
                        continue;
                    }
                    int nd = d + step;
                    if (nd < dist[j]) {
                        dist[j] = nd;
                        parent[j] = i;
                        if (size == heap.length) {
                            heap = Arrays.copyOf(heap, heap.length * 2);
                        }
                        heap[size] = ((long) nd << 32) | j;
                        up(heap, size++);
                    }
                }
            }
            if (!found) {
                throw c.fail("no way for a road from \"" + fromName + "\" to \"" + t.asString() + "\"");
            }
            for (int i = goal; i >= 0; i = parent[i]) {
                g.set(i % w, i / w, road);
            }
        }
    }

    private static void up(long[] heap, int i) {
        while (i > 0) {
            int parent = (i - 1) / 2;
            if (heap[parent] <= heap[i]) {
                return;
            }
            long t = heap[parent];
            heap[parent] = heap[i];
            heap[i] = t;
            i = parent;
        }
    }

    private static void down(long[] heap, int size, int i) {
        while (true) {
            int l = 2 * i + 1;
            int r = l + 1;
            int m = i;
            if (l < size && heap[l] < heap[m]) {
                m = l;
            }
            if (r < size && heap[r] < heap[m]) {
                m = r;
            }
            if (m == i) {
                return;
            }
            long t = heap[m];
            heap[m] = heap[i];
            heap[i] = t;
            i = m;
        }
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        JsonValue to = p.get("to");
        if (to == null || !to.isArray() || to.size == 0) {
            problems.add("to: required, a list of marks");
        }
        if (p.getString("kind", null) == null) {
            problems.add("kind: required, the road's cell kind");
        } else {
            kinds.id(p.getString("kind"));
        }
        JsonValue costs = p.get("costs");
        if (costs != null) {
            if (!costs.isObject()) {
                problems.add("costs: {kind: cost} per step");
            } else {
                for (JsonValue e = costs.child; e != null; e = e.next) {
                    if (!kinds.has(e.name)) {
                        problems.add("costs: unknown cell kind \"" + e.name + "\"; kinds: " + kinds.names());
                    } else if (!e.isNumber()) {
                        problems.add("costs." + e.name + ": a number");
                    }
                }
            }
        }
    }
}
