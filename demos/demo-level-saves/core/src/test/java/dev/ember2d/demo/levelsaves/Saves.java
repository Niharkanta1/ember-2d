package dev.ember2d.demo.levelsaves;

import dev.ember2d.assets.Assets;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.state.LevelChanges;
import dev.ember2d.save.SaveData;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Shared by the demo's tests and the separate-process main: generators, random changes, a level's full content. */
final class Saves {

    private static Assets assets;

    private Saves() {
    }

    static synchronized Assets assets() {
        if (assets == null) {
            assets = HeadlessAssets.create();
        }
        return assets;
    }

    static LevelGenerator original() {
        return Levels.generator(assets(), false);
    }

    static LevelGenerator changed() {
        return Levels.generator(assets(), true);
    }

    /** A new level played by script (three coins, every chest, three walls dug) and saved; returns the save. */
    static SaveData scriptedSave(LevelGenerator generator, long seed, boolean snapshot) {
        Play play = Play.start(generator, seed, snapshot);
        play.script();
        SaveData save = new SaveData();
        play.write(save);
        return SaveData.parse(save.toJson());   // as written to disk
    }

    /**
     * {@code n} random changes of every kind: tiles of both layers, coins removed, chests opened, objects moved,
     * typed properties, objects added (some removed again).
     */
    static void randomChanges(GeneratedLevel level, LevelChanges changes, Random r, int n) {
        int w = level.grid().width();
        int h = level.grid().height();
        List<String> ids = new ArrayList<>();
        for (PlacedObjects.PlacedObject o : level.objects().all()) {
            ids.add(o.genId);
        }
        List<String> added = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String id = ids.isEmpty() ? null : ids.get(r.nextInt(ids.size()));
            switch (r.nextInt(8)) {
                case 0, 1 -> changes.setTile(r.nextBoolean() ? Play.WALLS : Play.FLOOR, r.nextInt(w), r.nextInt(h),
                        r.nextInt(3) == 0 ? 0 : 1 + r.nextInt(72));
                case 2 -> { if (id != null) { changes.removeObject(id); } }
                case 3 -> { if (id != null) { changes.setProperty(id, Play.OPEN, r.nextBoolean()); } }
                case 4 -> { if (id != null) { changes.moveObject(id, r.nextInt(w) + 0.5f, r.nextInt(h) + 0.5f); } }
                case 5 -> {
                    if (id != null) {
                        switch (r.nextInt(3)) {
                            case 0 -> changes.setProperty(id, "count", r.nextInt(100));
                            case 1 -> changes.setProperty(id, "weight", r.nextInt(1000) / 8f);
                            default -> changes.setProperty(id, "note", "n;o:t,e=" + r.nextInt(9));
                        }
                    }
                }
                case 6 -> added.add(changes.addObject(Play.COIN, null, r.nextInt(w) + 0.5f, r.nextInt(h) + 0.5f));
                default -> {
                    if (!added.isEmpty()) {
                        changes.removeObject(added.remove(r.nextInt(added.size())));
                    }
                }
            }
        }
    }

    /** The checksum plus every object's ID, layer, position and properties, and each layer's properties. */
    static String content(GeneratedLevel level) {
        StringBuilder b = new StringBuilder(Long.toHexString(level.checksum()));
        for (PlacedObjects.PlacedObject o : level.objects().all()) {
            b.append(' ').append(o.genId).append('@').append(o.layer).append(':').append(o.x).append(',').append(o.y);
            List<String> props = new ArrayList<>();
            for (var e : o.properties.entries()) {
                props.add(e.key + "=" + e.value + "(" + e.value.getClass().getSimpleName() + ")");
            }
            props.sort(null);
            b.append(props);
        }
        for (TileLayers.Layer l : level.layers().all()) {
            b.append(' ').append(l.name).append(l.properties);
        }
        return b.toString();
    }

    /** The level a save should restore to: generated again with the save's changes applied directly. */
    static GeneratedLevel expected(LevelGenerator generator, long seed, LevelChanges changes) {
        GeneratedLevel level = generator.generate(Levels.GRAPH, seed, new GenParams());
        changes.applyTo(level);
        return level;
    }
}
