package dev.ember2d.demo.levelsaves;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.state.LevelEntities;
import dev.ember2d.kit.procgen.state.LevelExport;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * F-073 criteria 1 and 6: the exported TMX (the file Export TMX writes, stored in assets/levels/ so the editor's
 * round-trip test checks it) reads back with the built map's tiles and objects; restored levels spawn without the
 * taken coins and with the opened chests' state in their components.
 */
class ExportAndSpawnTest {

    static final Path EXPORTED = HeadlessAssets.ASSETS.resolve("levels/dungeon_7F3A21C9.tmx");

    static String export(GeneratedLevel level) throws Exception {
        String tiles = Files.readString(HeadlessAssets.ASSETS.resolve("maps/tiles_dungeon.tmx"), StandardCharsets.UTF_8);
        return LevelExport.tmx(level, LevelExport.tilesetsOf(tiles, "maps", "levels"), new GenParams());
    }

    @Test
    void theExportedLevelIsStoredAndReadsBackLikeTheBuiltMap() throws Exception {
        LevelGenerator generator = Saves.original();
        GeneratedLevel level = generator.generate(Levels.GRAPH, Levels.FIRST_SEED, new GenParams());
        String text = export(level);
        if (Boolean.getBoolean("demo.levelsaves.writeExport")) {
            Files.createDirectories(EXPORTED.getParent());
            Files.writeString(EXPORTED, text, StandardCharsets.UTF_8);
        }
        assertThat(text).as("assets/levels/ holds the current export (-PwriteExport=true)")
                .isEqualTo(Files.readString(EXPORTED, StandardCharsets.UTF_8));
        assertThat(text).contains("source=\"../maps/dungeon.tsx\"").contains(Checksum.hex(level.checksum()))
                .contains("\"" + LevelExport.SOURCE + "\" value=\"" + Levels.GRAPH + "\"");

        TiledMap read = HeadlessAssets.map("levels/dungeon_7F3A21C9.tmx");
        level.finish(16f);
        TiledMap built = level.map().tiled();
        for (String name : List.of(Play.FLOOR, Play.WALLS)) {
            TiledMapTileLayer a = (TiledMapTileLayer) built.getLayers().get(name);
            TiledMapTileLayer b = (TiledMapTileLayer) read.getLayers().get(name);
            for (int y = 0; y < a.getHeight(); y++) {
                for (int x = 0; x < a.getWidth(); x++) {
                    assertThat(id(b.getCell(x, y))).as("%s %d,%d", name, x, y).isEqualTo(id(a.getCell(x, y)));
                }
            }
        }
        assertThat(objects(read)).isEqualTo(objects(built));
        level.dispose();
    }

    @Test
    void restoredLevelsSpawnWithoutTakenCoinsAndWithOpenedChests() {
        LevelGenerator generator = Saves.original();
        Play play = Play.restore(generator, Saves.scriptedSave(generator, Levels.FIRST_SEED, false));
        play.level.finish(16f);
        ComponentRegistry registry = new ComponentRegistry();
        new DemoLevelSavesComponents().register(registry);
        PrefabLibrary prefabs = new PrefabLibrary(registry, Saves.assets(), new DefaultEventBus(false));
        World world = new World(false);
        IntArray spawned = new MapSpawner(prefabs).spawn(world, play.level.map());
        LevelEntities ids = LevelEntities.of(play.level, spawned);
        assertThat(ids.size()).isEqualTo(spawned.size);
        int chests = 0;
        int coins = 0;
        for (var o : play.level.objects().all()) {
            int e = ids.entity(o.genId);
            if (Play.CHEST.equals(o.type)) {
                assertThat(e).isNotNegative();
                assertThat(world.get(e, Chest.class).open).as("the saved property reached the component").isTrue();
                assertThat(world.get(e, Chest.class).gold).isEqualTo(10);
                chests++;
            } else if (Play.isPickup(o)) {
                assertThat(ids.genId(e)).isEqualTo(o.genId);
                assertThat(play.state.changes().isRemoved(o.genId)).isFalse();
                coins++;
            }
        }
        assertThat(chests).isBetween(2, 3);
        GeneratedLevel fresh = generator.generate(Levels.GRAPH, Levels.FIRST_SEED, new GenParams());
        assertThat(coins).as("three coins taken").isEqualTo(fresh.objects().count(Play.COIN)
                + fresh.objects().count(Play.HEART) - 3);
        play.level.dispose();
    }

    private static String id(TiledMapTileLayer.Cell cell) {
        return cell == null || cell.getTile() == null ? "0" : Integer.toString(cell.getTile().getId());
    }

    private static List<String> objects(TiledMap map) {
        List<String> out = new ArrayList<>();
        for (MapLayer layer : map.getLayers()) {
            for (MapObject o : layer.getObjects()) {
                var p = o.getProperties();
                out.add(String.format(Locale.ROOT, "%s %s %s %.1f,%.1f %s %s %s", layer.getName(), o.getName(),
                        p.get("type"), ((Number) p.get("x")).floatValue(), ((Number) p.get("y")).floatValue(),
                        p.get("genId"), p.get("Chest.gold"), p.get("spawn")));
            }
        }
        out.sort(null);
        return out;
    }
}
