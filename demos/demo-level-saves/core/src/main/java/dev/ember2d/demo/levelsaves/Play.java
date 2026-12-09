package dev.ember2d.demo.levelsaves;

import com.badlogic.gdx.math.GridPoint2;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.state.LevelRestore;
import dev.ember2d.kit.procgen.state.LevelState;
import dev.ember2d.save.SaveData;

/**
 * One level in play, without drawing (F-073): the generated level, its {@link LevelState} (recipe and changes), the
 * hero's cell and the gold. The hero walks floor cells; walking onto a coin or heart takes it (the object is removed), bumping
 * into a chest opens it (a property), digging clears a wall tile (two tile changes). The scene draws what changed;
 * the tests drive the same calls.
 */
final class Play {

    static final String FLOOR = "floor";
    static final String WALLS = "walls";
    static final int FLOOR_TILE = 13;
    static final String COIN = "pickup/coin";
    /** The vault room's heart: taken like a coin, worth 5 gold. */
    static final String HEART = "pickup/heart";
    static final String CHEST = "chest";
    static final String OPEN = "Chest.open";
    static final String GOLD = "Chest.gold";

    /** What a step did. */
    enum Step { MOVED, BLOCKED, COIN, CHEST }

    final GeneratedLevel level;
    final LevelState state;
    int heroX;
    int heroY;
    int gold;
    /** How the level came back (null for a new level), and the line to show. */
    final LevelRestore.Outcome outcome;
    final String message;
    /** The object the last step took or opened. */
    String touched;

    private Play(GeneratedLevel level, LevelState state, int heroX, int heroY, int gold, LevelRestore.Outcome outcome,
            String message) {
        this.level = level;
        this.state = state;
        this.heroX = heroX;
        this.heroY = heroY;
        this.gold = gold;
        this.outcome = outcome;
        this.message = message;
    }

    /** A new level; with {@code keepSnapshot} the save also holds the level as generated. */
    static Play start(LevelGenerator generator, long seed, boolean keepSnapshot) {
        GenParams params = new GenParams();
        GeneratedLevel level = generator.generate(Levels.GRAPH, seed, params);
        return fresh(level, params, keepSnapshot, null, "");
    }

    private static Play fresh(GeneratedLevel level, GenParams params, boolean keepSnapshot,
            LevelRestore.Outcome outcome, String message) {
        LevelState state = LevelState.of(level, params);
        if (keepSnapshot) {
            state.keepSnapshot(level);
        }
        GridPoint2 start = level.grid().mark("start");
        return new Play(level, state, start.x, start.y, 0, outcome, message);
    }

    /**
     * The level of a save: the same level with its changes and the hero where they were, or, when the generator data
     * changed and the save has no snapshot, a new level from the same seed (the hero at the start, no gold).
     *
     * @throws IllegalArgumentException if the save holds no level
     */
    static Play restore(LevelGenerator generator, SaveData save) {
        LevelState saved = save.get("level", LevelState.CODEC, null);
        if (saved == null) {
            throw new IllegalArgumentException("the save holds no level");
        }
        LevelRestore r = generator.restore(saved);
        if (r.outcome() == LevelRestore.Outcome.DATA_CHANGED) {
            return fresh(r.level(), saved.params(), saved.hasSnapshot(), r.outcome(),
                    "The dungeon changed since this save: a new level from the same seed");
        }
        String line = r.outcome() == LevelRestore.Outcome.SNAPSHOT
                ? "The dungeon changed since this save: restored from its snapshot" : "Restored";
        return new Play(r.level(), saved, save.getInt("heroX", 0), save.getInt("heroY", 0), save.getInt("gold", 0),
                r.outcome(), line);
    }

    void write(SaveData save) {
        save.put("level", state, LevelState.CODEC);
        save.set("heroX", heroX).set("heroY", heroY).set("gold", gold);
    }

    /** Moves the hero one cell, taking a coin or opening a chest on the way. */
    Step step(int dx, int dy) {
        touched = null;
        int x = heroX + dx;
        int y = heroY + dy;
        PlacedObjects.PlacedObject o = objectAt(x, y);
        if (o != null && CHEST.equals(o.type)) {
            if (Boolean.TRUE.equals(o.properties.get(OPEN))) {
                return Step.BLOCKED;
            }
            openChest(o);
            return Step.CHEST;
        }
        if (!walkable(x, y)) {
            return Step.BLOCKED;
        }
        heroX = x;
        heroY = y;
        if (o != null && isPickup(o)) {
            takeCoin(o);
            return Step.COIN;
        }
        return Step.MOVED;
    }

    /** Clears the wall tile next to the hero; false if there is none or it is on the level's edge. */
    boolean dig(int dx, int dy) {
        return digAt(heroX + dx, heroY + dy);
    }

    boolean digAt(int x, int y) {
        int w = level.grid().width();
        int h = level.grid().height();
        TileLayers.Layer walls = level.layers().find(WALLS);
        if (x < 1 || y < 1 || x >= w - 1 || y >= h - 1 || walls == null || walls.get(x, y) == 0) {
            return false;
        }
        walls.set(x, y, 0);
        level.layers().layer(FLOOR).set(x, y, FLOOR_TILE);
        state.changes().setTile(WALLS, x, y, 0);
        state.changes().setTile(FLOOR, x, y, FLOOR_TILE);
        return true;
    }

    void takeCoin(PlacedObjects.PlacedObject coin) {
        state.changes().removeObject(coin.genId);
        gold += HEART.equals(coin.type) ? 5 : 1;
        touched = coin.genId;
    }

    void openChest(PlacedObjects.PlacedObject chest) {
        chest.properties.put(OPEN, true);
        state.changes().setProperty(chest.genId, OPEN, true);
        Object g = chest.properties.get(GOLD);
        gold += g instanceof Integer i ? i : 10;
        touched = chest.genId;
    }

    boolean walkable(int x, int y) {
        if (!level.grid().inside(x, y)) {
            return false;
        }
        TileLayers.Layer walls = level.layers().find(WALLS);
        TileLayers.Layer floor = level.layers().find(FLOOR);
        return (walls == null || walls.get(x, y) == 0) && floor != null && floor.get(x, y) != 0;
    }

    /** The coin or chest on a cell that is still there, or null. */
    PlacedObjects.PlacedObject objectAt(int x, int y) {
        for (PlacedObjects.PlacedObject o : level.objects().all()) {
            if ((int) o.x == x && (int) o.y == y && o.genId != null && !state.changes().isRemoved(o.genId)
                    && (isPickup(o) || CHEST.equals(o.type))) {
                return o;
            }
        }
        return null;
    }

    static boolean isPickup(PlacedObjects.PlacedObject o) {
        return COIN.equals(o.type) || HEART.equals(o.type);
    }

    /**
     * The scripted play of scripted runs and the stored checksums: takes the first three coins, opens every chest and
     * digs the first three wall tiles next to floor (scanning rows bottom up).
     */
    void script() {
        int coins = 0;
        for (PlacedObjects.PlacedObject o : level.objects().all()) {
            if (COIN.equals(o.type) && coins < 3) {
                takeCoin(o);
                coins++;
            } else if (CHEST.equals(o.type)) {
                openChest(o);
            }
        }
        int dug = 0;
        for (int y = 1; y < level.grid().height() - 1 && dug < 3; y++) {
            for (int x = 1; x < level.grid().width() - 1 && dug < 3; x++) {
                if (nextToFloor(x, y) && digAt(x, y)) {
                    dug++;
                }
            }
        }
    }

    private boolean nextToFloor(int x, int y) {
        return walkable(x + 1, y) || walkable(x - 1, y) || walkable(x, y + 1) || walkable(x, y - 1);
    }
}
