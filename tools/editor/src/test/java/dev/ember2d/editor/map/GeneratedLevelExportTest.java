package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.kit.procgen.state.LevelExport;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** F-073: generated levels exported as TMX and TMJ open in the Map tab and pass its round-trip gate. */
class GeneratedLevelExportTest {

    @TempDir
    Path temp;

    @Test
    void exportedLevelsPassTheRoundTripGate() throws IOException {
        Path maps = Files.createDirectories(temp.resolve("maps"));
        Path source = MapTestSupport.repoRoot().resolve("demos/demo-procgen/core/assets/maps");
        Files.copy(source.resolve("dungeon.tsx"), maps.resolve("dungeon.tsx"));
        Files.copy(source.resolve("dungeon.png"), maps.resolve("dungeon.png"));
        Path spike = MapTestSupport.repoRoot().resolve("demos/demo-platformer/core/assets/spike");
        Files.copy(spike.resolve("s02-icons.tsj"), maps.resolve("s02-icons.tsj"));
        Files.copy(spike.resolve("s02-tiles.png"), maps.resolve("s02-tiles.png"));
        List<LevelExport.Tileset> jsonSets = List.of(new LevelExport.Tileset(1, "../maps/s02-icons.tsj"));
        String tilesTmx = Files.readString(source.resolve("tiles_dungeon.tmx"), StandardCharsets.UTF_8);
        List<LevelExport.Tileset> sets = LevelExport.tilesetsOf(tilesTmx, "maps", "levels");
        assertThat(sets).containsExactly(new LevelExport.Tileset(1, "../maps/dungeon.tsx"));

        GenParams params = new GenParams();
        params.values.put("rooms", "4");
        GeneratedLevel level = generator().generate("levelgen/export", 11, params);
        Path levels = Files.createDirectories(temp.resolve("levels"));
        for (String ext : List.of("tmx", "tmj")) {
            Path file = levels.resolve("level." + ext);
            String text = ext.equals("tmx") ? LevelExport.tmx(level, sets, params) : LevelExport.tmj(level, jsonSets, params);
            Files.writeString(file, text, StandardCharsets.UTF_8);
            MapDocument doc = MapDocument.load(file);
            MapDocument.RoundTrip gate = doc.check();
            assertThat(gate.reasons()).as(ext + " gate").isEmpty();
            assertThat(gate.safe()).isTrue();
            assertThat(doc.layers()).extracting(MapDocument.LayerInfo::name)
                    .containsExactly("ground", "decor", "objects", "markers");
        }
    }

    static LevelGenerator generator() {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        steps.step("level", () -> c -> {
            IntGrid g = c.grid();
            TileLayers.Layer ground = c.layers().layer("ground");
            ground.properties.put("renderLayer", "floor");
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    g.set(x, y, 1 + c.rng().nextInt(2));
                    ground.set(x, y, 1 + c.rng().nextInt(4));   // valid in both tilesets
                }
            }
            c.layers().layer("decor").set(2, 3, 3);
            g.mark("start", 1, 1);
            c.objects().add("pickup/coin", 2.5f, 2.5f);
            PlacedObjects.PlacedObject chest = c.objects().add("chest", 5.5f, 4.5f);
            chest.properties.put("Chest.gold", 12);
            chest.properties.put("Chest.open", false);
            chest.properties.put("Chest.weight", 1.5f);
            chest.properties.put("label", "gold & \"gems\"");
            c.objects().add("place", 1.5f, 1.5f).name = "spot";
        });
        Map<String, JsonValue> json = Map.of("levelgen/export", new JsonReader().parse("{\"version\": 1, "
                + "\"size\": [12, 9], \"tileSize\": 16, \"kinds\": [\"empty\", \"floor\", \"wall\"], \"nodes\": ["
                + "{\"id\": \"level\", \"type\": \"level\"}, {\"id\": \"out\", \"type\": \"output\", \"in\": \"level\"}]}"));
        Assets assets = new Assets() {
            @Override
            public <T> T get(String id, Class<T> type) {
                return type.cast(json.get(id));
            }

            @Override
            public TextureRegion region(String id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public AsyncLoad loadGroup(String group) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void unloadGroup(String group) {
            }

            @Override
            public boolean isLoaded(String id) {
                return json.containsKey(id);
            }

            @Override
            public boolean contains(String id) {
                return json.containsKey(id);
            }

            @Override
            public String path(String id) {
                return id + ".json";
            }
        };
        return new LevelGenerator(assets, steps);
    }
}
