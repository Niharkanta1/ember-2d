package dev.ember2d.kit.procgen.gen;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * Rooms and corridors by binary space partitioning (F-040, step {@code bsp}):
 * <pre>{"step": "bsp", "minLeaf": 9, "roomMin": 4, "padding": 1, "corridor": 1, "loops": 0.1, "tag": "room"}</pre>
 * The grid (inside a 1-cell frame) is split at random until leaves are under twice {@code minLeaf}; each leaf gets a
 * room at least {@code roomMin} wide, {@code padding} from the leaf's edge (a region with {@code tag}); sibling
 * subtrees are joined by L-shaped corridors {@code corridor} cells wide; {@code loops} is the chance of an extra
 * corridor per room. Everything else is {@code wall}.
 */
@PublicApi
public final class BspStep implements Step {

    private static final class Leaf {
        final int x;
        final int y;
        final int w;
        final int h;
        Leaf a;
        Leaf b;
        IntGrid.Region room;

        Leaf(int x, int y, int w, int h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }
    }

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        IntGrid g = c.grid();
        int floor = c.kind("floor", "floor");
        int wall = c.kind("wall", "wall");
        RandomXS rng = c.rng();
        int minLeaf = Math.max(4, p.getInt("minLeaf", 9));
        int roomMin = Math.max(2, p.getInt("roomMin", 4));
        int padding = p.getInt("padding", 1);
        int corridor = p.getInt("corridor", 1);
        String tag = p.getString("tag", "room");
        g.fill(wall);
        Leaf root = new Leaf(1, 1, g.width() - 2, g.height() - 2);
        Array<Leaf> open = new Array<>();
        open.add(root);
        while (open.size > 0) {
            Leaf leaf = open.pop();
            boolean canW = leaf.w >= minLeaf * 2;
            boolean canH = leaf.h >= minLeaf * 2;
            if (!canW && !canH) {
                continue;
            }
            boolean vertical = canW && (!canH || (leaf.w > leaf.h * 1.25f || (leaf.h <= leaf.w * 1.25f
                    && rng.nextBoolean())));
            if (vertical) {
                int cut = rng.range(minLeaf, leaf.w - minLeaf);
                leaf.a = new Leaf(leaf.x, leaf.y, cut, leaf.h);
                leaf.b = new Leaf(leaf.x + cut, leaf.y, leaf.w - cut, leaf.h);
            } else {
                int cut = rng.range(minLeaf, leaf.h - minLeaf);
                leaf.a = new Leaf(leaf.x, leaf.y, leaf.w, cut);
                leaf.b = new Leaf(leaf.x, leaf.y + cut, leaf.w, leaf.h - cut);
            }
            open.add(leaf.a);
            open.add(leaf.b);
        }
        Array<IntGrid.Region> rooms = new Array<>();
        rooms(g, root, floor, roomMin, padding, tag, rng, rooms);
        if (rooms.size == 0) {
            throw c.fail("no room fits (grid too small for minLeaf " + minLeaf + ")");
        }
        join(g, root, floor, corridor, rng);
        float loops = p.getFloat("loops", 0.1f);
        for (IntGrid.Region r : rooms) {
            if (rooms.size > 2 && rng.chance(loops)) {
                IntGrid.Region other = rooms.get(rng.nextInt(rooms.size));
                if (other != r) {
                    Carve.corridor(g, r.centerX(), r.centerY(), other.centerX(), other.centerY(), corridor, floor,
                            rng);
                }
            }
        }
    }

    private static void rooms(IntGrid g, Leaf leaf, int floor, int roomMin, int padding, String tag, RandomXS rng,
            Array<IntGrid.Region> out) {
        if (leaf.a != null) {
            rooms(g, leaf.a, floor, roomMin, padding, tag, rng, out);
            rooms(g, leaf.b, floor, roomMin, padding, tag, rng, out);
            return;
        }
        int maxW = leaf.w - padding * 2;
        int maxH = leaf.h - padding * 2;
        if (maxW < roomMin || maxH < roomMin) {
            return;
        }
        int w = rng.range(roomMin, maxW);
        int h = rng.range(roomMin, maxH);
        int x = leaf.x + padding + rng.nextInt(maxW - w + 1);
        int y = leaf.y + padding + rng.nextInt(maxH - h + 1);
        g.fill(x, y, w, h, floor);
        leaf.room = g.region(tag, x, y, w, h);
        out.add(leaf.room);
    }

    /** Joins the two halves of every split through a room of each; returns a room of the subtree. */
    private static IntGrid.Region join(IntGrid g, Leaf leaf, int floor, int corridor, RandomXS rng) {
        if (leaf.a == null) {
            return leaf.room;
        }
        IntGrid.Region a = join(g, leaf.a, floor, corridor, rng);
        IntGrid.Region b = join(g, leaf.b, floor, corridor, rng);
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        Carve.corridor(g, a.centerX(), a.centerY(), b.centerX(), b.centerY(), corridor, floor, rng);
        return rng.nextBoolean() ? a : b;
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        kinds.id(p.getString("floor", "floor"));
        kinds.id(p.getString("wall", "wall"));
        if (p.getInt("roomMin", 4) + p.getInt("padding", 1) * 2 > Math.max(4, p.getInt("minLeaf", 9))) {
            problems.add("roomMin plus twice padding must fit in minLeaf");
        }
    }
}
