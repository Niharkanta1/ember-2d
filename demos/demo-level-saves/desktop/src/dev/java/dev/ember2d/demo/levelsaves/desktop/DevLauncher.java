package dev.ember2d.demo.levelsaves.desktop;

import dev.ember2d.devtools.DevTools;
import dev.ember2d.devtools.DirectoryWatcher;
import dev.ember2d.demo.levelsaves.DemoLevelSavesGame;
import dev.ember2d.demo.levelsaves.LevelFiles;
import dev.ember2d.kit.procgen.state.LevelExport;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Dev launcher ({@code gradlew run}): the desktop launcher plus hot reload (I-150) and the in-game dev tools (I-160,
 * F1). Reads the assets from the folder in the {@code ember.assetsDir} system property (the demo's source assets, set
 * by the Gradle {@code run} task) and watches it, so saved maps, JSON, images and fonts show up in the running game.
 * Not part of release builds.
 */
public final class DevLauncher {

    private DevLauncher() {
    }

    public static void main(String[] args) {
        DesktopLauncher.launch(args, config -> {
            String dir = System.getProperty("ember.assetsDir");
            if (dir != null && !dir.isBlank()) {
                config.assetsDir = dir;
                config.assetWatcher = DevTools.watch(new DirectoryWatcher(Path.of(dir)));
                DemoLevelSavesGame.setLevelFiles(exporter(Path.of(dir)));
            }
        }, DevTools::wrap);
    }

    /** Export TMX (F-073): the level into levels/ next to the demo's maps, referring to maps/dungeon.tsx. */
    static LevelFiles exporter(Path assets) {
        return (level, params) -> {
            String tiles = Files.readString(assets.resolve("maps/tiles_dungeon.tmx"), StandardCharsets.UTF_8);
            List<LevelExport.Tileset> sets = LevelExport.tilesetsOf(tiles, "maps", "levels");
            Path file = assets.resolve("levels/dungeon_" + Long.toHexString(level.seed()).toUpperCase(Locale.ROOT)
                    + ".tmx");
            Files.createDirectories(file.getParent());
            Files.writeString(file, LevelExport.tmx(level, sets, params), StandardCharsets.UTF_8);
            return assets.relativize(file).toString().replace(java.io.File.separatorChar, '/');
        };
    }
}
