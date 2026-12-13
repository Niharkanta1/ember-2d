package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.assets.internal.GdxAssets;
import dev.ember2d.editor.map.MapFiles;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.Checksum;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * F-077 (I-1451, acceptance 5): a seamless level of demo-room-terrain, which uses two tilesets, loaded with the game's
 * own asset loader (libGDX's TMX loader, so the room tilesets are compared as a game sees them), has the checksum the
 * demo stores, bakes with both tilesets, passes the Map tab's round-trip gate and equals the stored baked file
 * ({@code demos/demo-room-terrain/core/src/test/resources/seamless_7.tmx}).
 */
class RoomTerrainBakeTest {

    @TempDir
    Path temp;
    private GdxAssets game;

    @BeforeEach
    void setUp() {
        LevelgenTestSupport.installGdx();
    }

    @AfterEach
    void tearDown() {
        if (game != null) {
            game.dispose();
        }
        LevelgenTestSupport.clearGdx();
    }

    @Test
    void aTwoTilesetLevelBakesAndPassesTheRoundTripGate() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-room-terrain", temp);
        game = LevelgenTestSupport.gameAssets(assets);
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        GeneratedLevel level = new LevelGenerator(game, steps).generate("levelgen/seamless", 7L, null);
        Path demo = LevelgenTestSupport.repoRoot().resolve("demos/demo-room-terrain/core/src/test/resources");
        assertThat(Files.readAllLines(demo.resolve("checksums.txt"), StandardCharsets.UTF_8))
                .as("the game's loader gives the demo's stored level")
                .contains("levelgen/seamless 7 " + Checksum.hex(level.checksum()));

        GameManifest manifest = GameManifest.read(assets.resolve("manifest.json"));
        Bake.Plan plan = Bake.planMap(manifest, level, new GenParams(), "seamless_7");
        Bake.write(plan);
        Path file = assets.resolve("maps/seamless_7.tmx");
        assertThat(MapFiles.roundTripProblems(file)).as("the Map tab's round-trip gate").isEmpty();
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(text).contains("<tileset firstgid=\"1\" source=\"terrain.tsx\"/>",
                "<tileset firstgid=\"243\" source=\"water.tsx\"/>");
        assertThat(text).as("regenerate the stored file only after a deliberate change")
                .isEqualTo(Files.readString(demo.resolve("seamless_7.tmx"), StandardCharsets.UTF_8));
    }
}
