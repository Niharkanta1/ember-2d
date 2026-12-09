package dev.ember2d.kit.procgen.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.XmlReader;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.save.SaveData;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Level files and level state (F-073): changes, the save codec, snapshots, restore outcomes, export, entities. */
class LevelStateTest {

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final StepRegistry steps = new StepRegistry();
    final LevelGenerator generator;

    LevelStateTest() {
        ProcgenKit.register(steps);
        steps.step("random", () -> c -> {   // random floor and wall cells from the node's stream
            IntGrid g = c.grid();
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    g.set(x, y, 1 + c.rng().nextInt(2));
                }
            }
            g.mark("start", 0, 0);
        });
        steps.step("paint", () -> c -> {   // gid 1 on floor, 2 on wall, in layer "ground"; 7 in "decor" at 0,0
            IntGrid g = c.grid();
            TileLayers.Layer ground = c.layers().layer("ground");
            ground.properties.put("renderLayer", "floor");
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    ground.set(x, y, g.get(x, y));
                }
            }
            c.layers().layer("decor").set(0, 0, 7);
        });
        steps.step("things", () -> c -> {   // three coins and a chest with properties
            for (int i = 0; i < 3; i++) {
                c.objects().add("pickup/coin", 1.5f + i, 2.5f);
            }
            PlacedObjects.PlacedObject chest = c.objects().add("chest", 5.5f, 5.5f);
            chest.properties.put("Chest.gold", 12);
            chest.properties.put("Chest.open", false);
            chest.properties.put("label", "gold & gems");
            c.objects().add("place", 4.5f, 4.5f).name = "spot";
        });
        steps.step("flaky", () -> c -> {
            if (c.rng().nextInt(3) != 0) {
                throw c.fail("unlucky");
            }
        });
        assets.put("levelgen/g", graphJson("1"));
        generator = new LevelGenerator(assets, steps);
    }

    static String graphJson(String decorGid) {
        return "{\"version\": 1, \"size\": [8, 8], \"tileSize\": 16, \"kinds\": [\"empty\", \"floor\", \"wall\"], "
                + "\"attempts\": 50, \"nodes\": ["
                + "{\"id\": \"cells\", \"type\": \"random\"},"
                + "{\"id\": \"paint\", \"type\": \"paint\", \"in\": \"cells\", \"decor\": " + decorGid + "},"
                + "{\"id\": \"things\", \"type\": \"things\", \"in\": \"paint\"},"
                + "{\"id\": \"luck\", \"type\": \"flaky\", \"in\": \"things\"},"
                + "{\"id\": \"out\", \"type\": \"output\", \"in\": \"luck\"}]}";
    }

    /** A seed whose level needed more than one attempt. */
    long retriedSeed() {
        for (long seed = 0; seed < 100; seed++) {
            if (generator.generate("levelgen/g", seed, null).attempts() > 1) {
                return seed;
            }
        }
        throw new AssertionError("no seed needed a second attempt");
    }

    static void someChanges(LevelChanges c) {
        c.setTile("ground", 1, 1, 2);
        c.setTile("decor", 0, 0, 0);
        c.setTile("ground", 1, 1, 1);        // replaces the first change of that cell
        c.removeObject("things/0");
        c.moveObject("things/1", 6.5f, 1.5f);
        c.setProperty("things/3", "Chest.open", true);
        c.setProperty("things/3", "Chest.gold", 0);
        c.setProperty("things/3", "note", "looted; twice: yes, =");
        c.setProperty("things/2", "Coin.value", 2.5f);
        String bomb = c.addObject("bomb", null, 3.5f, 3.5f);
        c.setProperty(bomb, "Bomb.fuse", 3);
        String gone = c.addObject("dust", "decor", 1.5f, 1.5f);
        c.removeObject(gone);                 // an added object removed again is forgotten
    }

    /** Checksum plus every object's ID, layer and properties (the checksum leaves properties out). */
    static String fingerprint(GeneratedLevel level) {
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
            b.append(' ').append(l.name).append(l.properties.toString());
        }
        return b.toString();
    }

    @Test
    void changesReplaceEarlierOnesAndForgetRemovedAddedObjects() {
        LevelChanges c = new LevelChanges();
        someChanges(c);
        assertThat(c.size()).as("2 cells, things/0..3 and the bomb").isEqualTo(2 + 4 + 1);
        assertThat(c.isRemoved("things/0")).isTrue();
        assertThat(c.added()).containsExactly("+1");
        c.removeObject("things/1");
        assertThat(c.isRemoved("things/1")).isTrue();
        assertThatThrownBy(() -> c.removeObject("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> c.setTile("", 0, 0, 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theCodecWritesAndReadsEverything() {
        GenParams params = new GenParams();
        params.depth = 3;
        params.difficulty = 0.5f;
        params.values.put("rooms", "9");
        GeneratedLevel level = generator.generate("levelgen/g", 42, params);
        LevelState state = LevelState.of(level, params).keepSnapshot(level);
        someChanges(state.changes());
        SaveData save = new SaveData();
        save.put("level", state, LevelState.CODEC);
        String json = save.toJson();
        LevelState back = SaveData.parse(json).get("level", LevelState.CODEC, null);
        assertThat(back.source()).isEqualTo("levelgen/g");
        assertThat(back.seed()).isEqualTo(42L);
        assertThat(back.attemptSeed()).isEqualTo(level.attemptSeed());
        assertThat(back.fingerprint()).isEqualTo(level.checksum());
        assertThat(back.params().depth).isEqualTo(3);
        assertThat(back.params().difficulty).isEqualTo(0.5f);
        assertThat(back.params().values.get("rooms")).isEqualTo("9");
        assertThat(back.hasSnapshot()).isTrue();
        assertThat(back.changes().size()).isEqualTo(state.changes().size());
        SaveData again = new SaveData();
        again.put("level", back, LevelState.CODEC);
        assertThat(again.toJson()).as("written, read and written again").isEqualTo(json);
        // the next added object continues the numbering
        assertThat(back.changes().addObject("x", null, 0, 0)).isEqualTo("+3");
    }

    @Test
    void negativeSeedsSurviveTheSave() {
        assertThat(Hex.parse(Hex.of(-1L), "k")).isEqualTo(-1L);
        assertThat(Hex.parse(Hex.of(Long.MIN_VALUE), "k")).isEqualTo(Long.MIN_VALUE);
        assertThat(Hex.parse(Hex.of(0x7F3A21C9L), "k")).isEqualTo(0x7F3A21C9L);
        assertThat(Hex.parse("ff", "k")).isEqualTo(255L);
        assertThatThrownBy(() -> Hex.parse("xyz", "seed")).hasMessageContaining("seed");
    }

    @Test
    void badSavesNameTheirKey() {
        SaveData d = new SaveData();
        d.set("v", 2);
        assertThatThrownBy(() -> LevelState.CODEC.read(d)).hasMessageContaining("version 2");
        SaveData e = new SaveData();
        e.set("v", 1).set("source", "levelgen/g").set("seed", "0").set("attempt", "0").set("fingerprint", "0")
                .set("tiles", "ground:1,x=3");
        assertThatThrownBy(() -> LevelState.CODEC.read(e)).hasMessageContaining("tiles");
        assertThatThrownBy(() -> LevelSnapshot.unRunLength("3*1,2", 3, "grid")).hasMessageContaining("grid");
    }

    @Test
    void runLengthRoundTrips() {
        int[] cells = {1, 1, 1, 2, 0, 0, 5};
        String text = LevelSnapshot.runLength(cells);
        assertThat(text).isEqualTo("3*1,2,2*0,5");
        assertThat(LevelSnapshot.unRunLength(text, 7, "t")).containsExactly(cells);
        assertThat(LevelSnapshot.runLength(new int[0])).isEmpty();
    }

    @Test
    void restoreRunsOnlyTheSavedAttemptAndAppliesTheChanges() {
        long seed = retriedSeed();
        GeneratedLevel level = generator.generate("levelgen/g", seed, null);
        assertThat(level.attempts()).isGreaterThan(1);
        LevelState state = LevelState.of(level, null);
        someChanges(state.changes());
        GeneratedLevel direct = generator.generate("levelgen/g", seed, null);
        state.changes().applyTo(direct);

        LevelState saved = roundTrip(state);
        LevelRestore r = generator.restore(saved);
        assertThat(r.outcome()).isEqualTo(LevelRestore.Outcome.EXACT);
        assertThat(r.level().attempts()).as("only the attempt that succeeded").isEqualTo(1);
        assertThat(r.level().seed()).isEqualTo(seed);
        assertThat(r.level().attemptSeed()).isEqualTo(level.attemptSeed());
        assertThat(fingerprint(r.level())).isEqualTo(fingerprint(direct));
        assertThat(r.level().objects().count("pickup/coin")).isEqualTo(2);
        assertThat(r.level().objects().count("bomb")).isEqualTo(1);
        assertThat(r.level().layers().find("decor").get(0, 0)).isZero();
        assertThat(r.message()).contains("restored");
    }

    @Test
    void restoreAfterTheDataChangedUsesTheSnapshotOrSaysSo() {
        GeneratedLevel level = generator.generate("levelgen/g", 7, null);
        LevelState withSnapshot = LevelState.of(level, null).keepSnapshot(level);
        LevelState without = LevelState.of(level, null);
        someChanges(withSnapshot.changes());
        someChanges(without.changes());
        GeneratedLevel expected = generator.generate("levelgen/g", 7, null);
        withSnapshot.changes().applyTo(expected);

        // the game's data changes: the paint step now puts gid 9 in the decor layer
        steps.step("paint", () -> c -> c.layers().layer("decor").set(0, 0, 9));
        assets.put("levelgen/g", graphJson("2"));
        assets.generation++;

        LevelRestore snap = generator.restore(roundTrip(withSnapshot));
        assertThat(snap.outcome()).isEqualTo(LevelRestore.Outcome.SNAPSHOT);
        assertThat(fingerprint(snap.level())).isEqualTo(fingerprint(expected));
        assertThat(snap.level().grid().mark("start")).isNotNull();
        assertThat(snap.message()).contains("snapshot");

        LevelRestore changed = generator.restore(roundTrip(without));
        assertThat(changed.outcome()).isEqualTo(LevelRestore.Outcome.DATA_CHANGED);
        assertThat(changed.level().checksum()).as("a fresh level of the new data, no changes")
                .isEqualTo(generator.generate("levelgen/g", 7, null).checksum());
        assertThat(changed.level().objects().count("bomb")).isZero();
        assertThat(changed.message()).contains("not applied");
    }

    @Test
    void keepSnapshotRefusesAChangedLevel() {
        GeneratedLevel level = generator.generate("levelgen/g", 3, null);
        LevelState state = LevelState.of(level, null);
        state.changes().removeObject("things/0");
        state.changes().applyTo(level);
        assertThatThrownBy(() -> state.keepSnapshot(level)).hasMessageContaining("before changes");
    }

    @Test
    void anUnknownSourceIsADataError() {
        GeneratedLevel level = generator.generate("levelgen/g", 3, null);
        LevelState state = LevelState.of(level, null);
        assets.objects.remove("levelgen/g");   // a later version of the game without this graph (a new process)
        LevelGenerator later = new LevelGenerator(assets, steps);
        assertThatThrownBy(() -> later.restore(state))
                .isInstanceOf(dev.ember2d.kit.procgen.ProcgenDataException.class);
    }

    @Test
    void theTmxExportRefersToTheTilesetsAndRecordsTheRecipe() {
        GenParams params = new GenParams();
        params.values.put("rooms", "9");
        GeneratedLevel level = generator.generate("levelgen/g", 5, params);
        List<LevelExport.Tileset> sets = LevelExport.tilesetsOf("<map><tileset firstgid=\"1\" source=\"dungeon.tsx\"/>"
                + "<tileset firstgid=\"73\" source=\"../shared/water.tsx\"/></map>", "maps", "levels");
        assertThat(sets).containsExactly(new LevelExport.Tileset(1, "../maps/dungeon.tsx"),
                new LevelExport.Tileset(73, "../shared/water.tsx"));
        XmlReader.Element map = new XmlReader().parse(LevelExport.tmx(level, sets, params));
        assertThat(map.getIntAttribute("width")).isEqualTo(8);
        assertThat(map.getChildrenByName("tileset").get(1).getAttribute("source")).isEqualTo("../shared/water.tsx");
        XmlReader.Element props = map.getChildByName("properties");
        assertThat(property(props, LevelExport.SOURCE)).isEqualTo("levelgen/g");
        assertThat(property(props, LevelExport.SEED)).isEqualTo("0000000000000005");
        assertThat(property(props, LevelExport.ATTEMPT_SEED)).hasSize(16);
        assertThat(property(props, LevelExport.CHECKSUM)).isEqualTo(dev.ember2d.kit.procgen.build.Checksum
                .hex(level.checksum()));
        assertThat(property(props, LevelExport.PARAM + "rooms")).isEqualTo("9");
        var layers = map.getChildrenByName("layer");
        assertThat(layers.size).isEqualTo(2);
        assertThat(layers.get(0).getAttribute("name")).isEqualTo("ground");
        String[] csv = layers.get(0).getChildByName("data").getText().trim().split(",");
        assertThat(csv).hasSize(64);
        // the bottom-left cell (0,0) is the first of the last row
        assertThat(Integer.parseInt(csv[56].trim())).isEqualTo(level.layers().find("ground").get(0, 0));
        var groups = map.getChildrenByName("objectgroup");
        assertThat(groups.size).isEqualTo(2);
        XmlReader.Element objects = groups.get(0);
        assertThat(objects.getAttribute("name")).isEqualTo("objects");
        XmlReader.Element chest = objects.getChildrenByName("object").get(3);
        assertThat(chest.getAttribute("type")).isEqualTo("chest");
        assertThat(chest.getFloatAttribute("x")).isEqualTo(5.5f * 16);
        assertThat(chest.getFloatAttribute("y")).isEqualTo((8 - 5.5f) * 16);
        assertThat(property(chest.getChildByName("properties"), "genId")).isEqualTo("things/3");
        assertThat(property(chest.getChildByName("properties"), "label")).isEqualTo("gold & gems");
        assertThat(groups.get(1).getAttribute("name")).isEqualTo("markers");
        assertThat(property(groups.get(1).getChildByName("properties"), "spawn")).isEqualTo("false");
    }

    @Test
    void theTmjExportHasTheSameContent() {
        GeneratedLevel level = generator.generate("levelgen/g", 5, null);
        JsonValue map = new JsonReader().parse(LevelExport.tmj(level, List.of(new LevelExport.Tileset(1, "t.tsj")),
                null));
        assertThat(map.getInt("width")).isEqualTo(8);
        assertThat(map.get("tilesets").get(0).getString("source")).isEqualTo("t.tsj");
        assertThat(map.get("layers").size).isEqualTo(4);
        JsonValue ground = map.get("layers").get(0);
        assertThat(ground.get("data").size).isEqualTo(64);
        assertThat(ground.get("data").getInt(56)).isEqualTo(level.layers().find("ground").get(0, 0));
        JsonValue chest = map.get("layers").get(2).get("objects").get(3);
        assertThat(chest.getString("type")).isEqualTo("chest");
        boolean found = false;
        for (JsonValue p = chest.get("properties").child; p != null; p = p.next) {
            if (p.getString("name").equals("Chest.gold")) {
                assertThat(p.getString("type")).isEqualTo("int");
                assertThat(p.getInt("value")).isEqualTo(12);
                found = true;
            }
        }
        assertThat(found).isTrue();
    }

    @Test
    void aTmjExportNeedsJsonTilesets() {
        GeneratedLevel level = generator.generate("levelgen/g", 5, null);
        assertThatThrownBy(() -> LevelExport.tmj(level, List.of(new LevelExport.Tileset(1, "t.tsx")), null))
                .hasMessageContaining("TSJ");
    }

    @Test
    void anEmbeddedTilesetCannotBeReferred() {
        assertThatThrownBy(() -> LevelExport.tilesetsOf("<map><tileset firstgid=\"1\" name=\"inline\"></tileset>"
                + "</map>", "", "")).hasMessageContaining("embedded");
    }

    @Test
    void relativePaths() {
        assertThat(LevelExport.relative("maps/a.tsx", "maps")).isEqualTo("a.tsx");
        assertThat(LevelExport.relative("maps/a.tsx", "")).isEqualTo("maps/a.tsx");
        assertThat(LevelExport.relative("a.tsx", "levels/deep")).isEqualTo("../../a.tsx");
        assertThat(LevelExport.join("maps/sub", "../tiles/./a.tsx")).isEqualTo("maps/tiles/a.tsx");
    }

    @Test
    void entitiesPairWithGeneratedIdsInSpawnOrder() {
        GeneratedLevel level = generator.generate("levelgen/g", 5, null);
        // no tile source map: paint nothing so the map builds without tilesets
        level.layers().all().clear();
        level.finish(16f);
        // MapSpawner spawns the objects layer (the markers layer has spawn = false): coins and the chest
        IntArray spawned = new IntArray(new int[] {10, 11, 12, 13});
        LevelEntities ids = LevelEntities.of(level, spawned);
        assertThat(ids.entity("things/0")).isEqualTo(10);
        assertThat(ids.genId(13)).isEqualTo("things/3");
        assertThat(ids.entity("things/4")).as("the marker is not spawned").isEqualTo(-1);
        ids.forget(13);
        assertThat(ids.entity("things/3")).isEqualTo(-1);
        assertThatThrownBy(() -> LevelEntities.of(level, new IntArray(new int[] {1})))
                .hasMessageContaining("spawnable");
        level.dispose();
    }

    LevelState roundTrip(LevelState s) {
        SaveData save = new SaveData();
        save.put("level", s, LevelState.CODEC);
        return SaveData.parse(save.toJson()).get("level", LevelState.CODEC, null);
    }

    static String property(XmlReader.Element properties, String name) {
        for (XmlReader.Element p : properties.getChildrenByName("property")) {
            if (p.getAttribute("name").equals(name)) {
                return p.getAttribute("value");
            }
        }
        return null;
    }
}
