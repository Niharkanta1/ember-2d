package dev.ember2d.kit.procgen;

import static dev.ember2d.kit.procgen.ParamInfo.Type.BOOL;
import static dev.ember2d.kit.procgen.ParamInfo.Type.FLOAT;
import static dev.ember2d.kit.procgen.ParamInfo.Type.INT;
import static dev.ember2d.kit.procgen.ParamInfo.Type.KIND;
import static dev.ember2d.kit.procgen.ParamInfo.Type.KIND_LIST;
import static dev.ember2d.kit.procgen.ParamInfo.Type.LIST;
import static dev.ember2d.kit.procgen.ParamInfo.Type.OBJECT;
import static dev.ember2d.kit.procgen.ParamInfo.Type.ROOM_SET;
import static dev.ember2d.kit.procgen.ParamInfo.Type.STRING;
import static dev.ember2d.kit.procgen.ParamInfo.Type.TABLE;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The {@link StepInfo} of every built-in step (F-075), attached by {@link ProcgenKit#register}. */
final class BuiltInStepInfo {

    private BuiltInStepInfo() {
    }

    private static ParamInfo p(String name, ParamInfo.Type type, String def, String help) {
        return ParamInfo.of(name, type, def, help);
    }

    private static ParamInfo n(String name, ParamInfo.Type type, String def, float min, float max, String help) {
        return ParamInfo.number(name, type, def, min, max, help);
    }

    private static ParamInfo properties() {
        return p("properties", OBJECT, null, "Tiled properties of the layer (for example renderLayer)");
    }

    private static List<ParamInfo> roomTiles() {
        return List.of(
                n("wallTile", INT, "0", 0, 100000, "global tile id for walls the step adds (0: none)"),
                p("wallLayer", STRING, null, "layer of wallTile (default: the first layer)"),
                n("floorTile", INT, "0", 0, 100000, "global tile id for corridor floor (0: none)"),
                p("floorLayer", STRING, null, "layer of floorTile (default: the first layer)"));
    }

    private static List<ParamInfo> concat(List<ParamInfo> a, List<ParamInfo> b) {
        List<ParamInfo> out = new java.util.ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    static Map<String, StepInfo> all() {
        Map<String, StepInfo> m = new LinkedHashMap<>();
        // Shape
        m.put("fill", new StepInfo(StepInfo.SHAPE, "fills the grid with one kind",
                List.of(p("kind", KIND, "empty", "the kind"))));
        m.put("border", new StepInfo(StepInfo.SHAPE, "a frame round the grid",
                List.of(p("kind", KIND, "wall", "the frame's kind"),
                        n("width", INT, "1", 1, 64, "cells wide"))));
        m.put("rect", new StepInfo(StepInfo.SHAPE, "a rectangle of one kind",
                List.of(n("x", INT, null, 0, 4096, "left cell (required)"),
                        n("y", INT, null, 0, 4096, "top cell (required)"),
                        n("w", INT, null, 1, 4096, "width in cells (required)"),
                        n("h", INT, null, 1, 4096, "height in cells (required)"),
                        p("kind", KIND, "floor", "the kind"))));
        m.put("cave", new StepInfo(StepInfo.SHAPE, "cellular caves",
                List.of(n("fill", FLOAT, "0.47", 0, 1, "share of random walls before smoothing"),
                        n("smooth", INT, "5", 0, 20, "smoothing passes"),
                        n("minRegion", INT, "40", 0, 10000, "floor pockets smaller than this are filled"),
                        p("connect", BOOL, "true", "join caves by tunnels (off: keep only the biggest)"),
                        n("tunnel", INT, "2", 1, 8, "tunnel width"),
                        p("floor", KIND, "floor", "kind of open cells"),
                        p("wall", KIND, "wall", "kind of closed cells"))));
        m.put("bsp", new StepInfo(StepInfo.SHAPE, "rooms and corridors by binary space partitioning",
                List.of(n("minLeaf", INT, "9", 3, 256, "smallest partition"),
                        n("roomMin", INT, "4", 1, 256, "smallest room side"),
                        n("padding", INT, "1", 0, 32, "space between a room and its partition's edge"),
                        n("corridor", INT, "1", 1, 8, "corridor width"),
                        n("loops", FLOAT, "0.1", 0, 1, "chance of an extra corridor per room"),
                        p("tag", STRING, "room", "region tag of each room"),
                        p("floor", KIND, "floor", "kind of rooms and corridors"),
                        p("wall", KIND, "wall", "kind of everything else"))));
        m.put("walk", new StepInfo(StepInfo.SHAPE, "drunkard walk",
                List.of(n("walkers", INT, "1", 1, 64, "walkers at the start"),
                        n("fill", FLOAT, "0.35", 0, 1, "share of inner cells to carve"),
                        n("turn", FLOAT, "0.3", 0, 1, "chance to turn per step"),
                        n("branch", FLOAT, "0.02", 0, 1, "chance to split per step"),
                        n("maxWalkers", INT, "8", 1, 256, "most walkers at once"),
                        n("width", INT, "1", 1, 8, "carve width"),
                        p("floor", KIND, "floor", "kind carved"),
                        p("wall", KIND, "wall", "kind of the rest"))));
        m.put("noise", new StepInfo(StepInfo.SHAPE, "noise terrain: side-on height or overworld bands",
                List.of(p("mode", STRING, "height", "height (side-on surface) or map (bands)"),
                        n("base", FLOAT, "0.35", 0, 1, "height: ground level as a share of the grid"),
                        n("amplitude", FLOAT, "0.25", 0, 1, "height: noise strength as a share of the grid"),
                        n("scale", FLOAT, "12", 0.5f, 256, "noise feature size in cells"),
                        n("octaves", INT, "3", 1, 8, "noise layers"),
                        p("ground", KIND, "wall", "height: kind below the surface"),
                        p("air", KIND, "empty", "height: kind above the surface"),
                        p("bands", LIST, null, "map: [{\"below\": 0.35, \"kind\": \"water\"}, ...]"))));
        m.put("wfc", new StepInfo(StepInfo.SHAPE, "wave function collapse from a sample",
                List.of(p("sample", STRING, null, "a map asset ID or an inline {rows, tiles, kinds} (required)"),
                        p("layer", STRING, "ground", "the sample map's tile layer"),
                        p("out", STRING, "ground", "the output layer (empty: kinds only)"),
                        n("backtracks", INT, "200", 0, 100000, "backtracks before the attempt fails"),
                        p("context", BOOL, "false", "learn which neighbours are the same tile"),
                        properties())));
        m.put("connect", new StepInfo(StepInfo.SHAPE, "joins every region of a kind to the biggest",
                List.of(p("kind", KIND, "floor", "the kind to join"),
                        n("width", INT, "1", 1, 8, "tunnel width"))));
        // Rooms
        m.put("rooms_graph", new StepInfo(StepInfo.ROOMS, "top-down rooms from a room set joined by corridors",
                concat(List.of(p("rooms", ROOM_SET, null, "the room set (required)"),
                        n("count", INT, "8", 2, 200, "rooms on the main path"),
                        n("branches", INT, "2", 0, 200, "side rooms"),
                        p("special", LIST, null, "room tags placed first as side rooms: [\"treasure\"]"),
                        p("corridor", LIST, "[1, 4]", "corridor length [min, max]"),
                        n("loops", FLOAT, "0", 0, 1, "chance to join facing free connectors"),
                        p("floor", KIND, "floor", "kind of room and corridor floor"),
                        p("wall", KIND, "wall", "kind of walls"),
                        p("terrain", OBJECT, null, "seamless rooms: {\"layer\": \"terrain\", \"table\": ...} or "
                                + "{\"layer\": ..., \"tileset\": ..., \"wangSet\": ...}")), roomTiles())));
        m.put("rooms_grid", new StepInfo(StepInfo.ROOMS, "equal rooms in slots with a top-to-bottom path",
                concat(List.of(p("rooms", ROOM_SET, null, "the room set (required)"),
                        p("slots", LIST, "[4, 4]", "slots [columns, rows]"),
                        p("floor", KIND, "floor", "kind of open cells"),
                        p("wall", KIND, "wall", "kind of walls"),
                        p("terrain", OBJECT, null, "seamless rooms: {\"layer\": \"terrain\", \"table\": ...} or "
                                + "{\"layer\": ..., \"tileset\": ..., \"wangSet\": ...}")), roomTiles())));
        m.put("connectors", new StepInfo(StepInfo.ROOMS, "makes the level a room: connectors at the edge openings",
                List.of(p("floor", KIND, "floor", "the kind of the openings"),
                        p("width", LIST, null, "[min, max] cells per opening (or one number)"),
                        p("sides", LIST, null, "the edges, e.g. [\"left\", \"right\"] (default all four)"))));
        m.put("rooms_chain", new StepInfo(StepInfo.ROOMS, "segments left to right",
                concat(List.of(p("rooms", ROOM_SET, null, "the room set (required)"),
                        n("count", INT, "6", 2, 200, "segments"),
                        p("floor", KIND, "floor", "kind of open cells"),
                        p("wall", KIND, "wall", "kind of walls"),
                        p("terrain", OBJECT, null, "seamless rooms: {\"layer\": \"terrain\", \"table\": ...} or "
                                + "{\"layer\": ..., \"tileset\": ..., \"wangSet\": ...}")), roomTiles())));
        // Paint
        m.put("tiles", new StepInfo(StepInfo.PAINT, "one tile per kind (or a random one of a list)",
                List.of(p("layer", STRING, null, "the layer (required)"),
                        p("tiles", OBJECT, null, "{\"wall\": [43, 44]}: kind to global tile ids"),
                        properties())));
        m.put("paint", new StepInfo(StepInfo.PAINT, "terrain painting with a Wang set",
                List.of(p("tileset", STRING, null, "the TSX text asset (required)"),
                        p("wangSet", STRING, null, "the Wang set's name (required)"),
                        n("firstgid", INT, "1", 1, 100000, "the tileset's first global id in the tile source map"),
                        p("layer", STRING, null, "the layer (required)"),
                        p("terrains", OBJECT, null, "{\"floor\": \"dirt\"}: kind to the set's colour"),
                        properties())));
        m.put("autotile", new StepInfo(StepInfo.PAINT, "bitmask autotiling with a table",
                List.of(p("table", TABLE, null, "the autotile table asset (required)"),
                        p("kinds", KIND_LIST, null, "kinds that are the table's terrain"),
                        n("firstgid", INT, "1", 1, 100000, "the tileset's first global id in the tile source map"),
                        p("layer", STRING, null, "the layer (required)"),
                        properties())));
        m.put("decorate", new StepInfo(StepInfo.PAINT, "scatters tiles where a layer is still empty",
                List.of(p("layer", STRING, null, "the layer (required)"),
                        p("tiles", LIST, null, "global tile ids to pick from"),
                        p("on", KIND, "floor", "cells of this kind"),
                        p("nextTo", KIND, null, "only next to this kind"),
                        n("chance", FLOAT, "0.1", 0, 1, "chance per cell"),
                        properties())));
        // Place
        m.put("mark", new StepInfo(StepInfo.PLACE, "a mark at a cell",
                List.of(p("name", STRING, null, "the mark (required)"),
                        n("x", INT, null, 0, 4096, "cell x (required)"),
                        n("y", INT, null, 0, 4096, "cell y (required)"))));
        m.put("marks", new StepInfo(StepInfo.PLACE,
                "marks by rule: each other field names a mark (leftmost, rightmost, top, bottom, center, random, "
                        + "farthest)",
                List.of(p("on", KIND, "floor", "cells of this kind"),
                        p("ground", BOOL, "false", "only cells with a solid kind below"),
                        p("solid", KIND_LIST, "[\"wall\"]", "kinds that are solid"),
                        p("reach", STRING, "walk", "reachability for farthest"),
                        p("force", BOOL, "false", "replace marks already set")),
                true));
        m.put("regions", new StepInfo(StepInfo.PLACE, "tagged rectangles for subgraphs (towns, forests)",
                List.of(p("tag", STRING, null, "the regions' tag (required)"),
                        p("size", LIST, null, "[w, h] in cells (required)"),
                        p("count", LIST, null, "n or [min, max] (default 1)"),
                        p("on", KIND_LIST, null, "kinds most of the rectangle must have (default: any)"),
                        n("coverage", FLOAT, "0.8", 0, 1, "share of cells that must be of the on kinds"),
                        n("gap", INT, "2", 0, 256, "free cells between regions"),
                        n("margin", INT, "1", 0, 256, "free cells at the level's edges"))));
        m.put("road", new StepInfo(StepInfo.SHAPE, "cheapest roads from a mark to other marks",
                List.of(p("from", STRING, "start", "the mark the roads start at"),
                        p("to", LIST, null, "the marks to lead roads to (required)"),
                        p("kind", KIND, null, "the road's kind (required)"),
                        p("costs", OBJECT, null, "{\"forest\": 4, \"water\": 10}: cost per step (default 1; 0: never)"))));
        m.put("place", new StepInfo(StepInfo.PLACE, "objects by rules (prefab, count or density, where)",
                List.of(p("rules", LIST, null, "[{\"prefab\": \"bat\", \"density\": 0.6, \"on\": \"floor\"}, ...]"),
                        p("reach", STRING, "walk", "reachability for distances and paths"),
                        p("solid", KIND_LIST, "[\"wall\"]", "kinds that are solid"))));
        // Check
        m.put("check", new StepInfo(StepInfo.CHECK, "rejects levels that are not playable",
                List.of(p("reach", STRING, "walk", "the reachability"),
                        n("minPath", INT, "0", 0, 100000, "least moves from start to exit"),
                        p("marks", LIST, null, "marks that must be reachable: [\"exit\", \"key\"]"),
                        p("rooms", LIST, null, "region tags that must be reachable: [\"treasure\"]"),
                        p("objects", BOOL, "false", "every object on a reachable cell"),
                        p("solid", KIND_LIST, null, "kinds objects must not stand in"))));
        // Flow
        m.put("subgraph", new StepInfo(StepInfo.FLOW, "runs a level graph inside regions and merges each result",
                List.of(p("graph", STRING, null, "the level graph's asset ID (required)"),
                        p("region", STRING, null, "every region with this tag (or rect)"),
                        p("rect", LIST, null, "[x, y, w, h] in cells (or region)"),
                        p("params", OBJECT, null, "{\"houses\": 4} or {\"houses\": {\"$\": \"houses\"}}"),
                        p("tiles", STRING, "b", "b or keep"),
                        p("objects", STRING, "split", "split, a, b or both"))));
        m.put("merge", new StepInfo(StepInfo.FLOW, "takes input b into input a in chosen cells",
                List.of(p("mode", STRING, "over", "over, kinds, rect or region"),
                        p("skip", KIND, null, "over: b's kind that is not taken (default: the first kind)"),
                        p("kinds", KIND_LIST, null, "kinds: b's kinds that are taken"),
                        p("rect", LIST, null, "rect: [x, y, w, h]"),
                        p("region", STRING, null, "region: a's region tag"),
                        p("where", KIND_LIST, null, "only where a's kind is in this list"),
                        p("as", KIND, null, "picked cells take this kind (default: b's)"),
                        p("tiles", STRING, "b", "b or keep"),
                        p("objects", STRING, "split", "split, a, b or both"))));
        m.put("output", new StepInfo(StepInfo.FLOW, "the level the graph produces", List.of()));
        return m;
    }
}
