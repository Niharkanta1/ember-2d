package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Finding the Tiled executable for "Open in Tiled" (F-056): the workspace setting first, then the PATH. */
class TiledLauncherTest {

    @TempDir
    Path temp;

    @Test
    void theConfiguredPathWinsWhenItIsAFile() throws IOException {
        Path exe = Files.writeString(temp.resolve("my-tiled.exe"), "");
        assertThat(TiledLauncher.find(exe.toString(), null, true)).isEqualTo(exe);
        assertThat(TiledLauncher.find(temp.resolve("missing.exe").toString(), temp.toString(), true))
                .as("a wrong setting is not silently replaced by the PATH").isNull();
    }

    @Test
    void searchesThePathForTiled() throws IOException {
        Path empty = Files.createDirectories(temp.resolve("empty"));
        Path bin = Files.createDirectories(temp.resolve("bin"));
        Path windowsExe = Files.writeString(bin.resolve("tiled.exe"), "");
        Path unixExe = Files.writeString(bin.resolve("tiled"), "");
        String path = empty + File.pathSeparator + File.pathSeparator + bin;

        assertThat(TiledLauncher.find(null, path, true)).isEqualTo(windowsExe);
        assertThat(TiledLauncher.find("  ", path, false)).isEqualTo(unixExe);
        assertThat(TiledLauncher.find(null, empty.toString(), true)).isNull();
        assertThat(TiledLauncher.find(null, null, true)).isNull();
    }

    @Test
    void reportsAMissingExecutable() {
        assertThat(TiledLauncher.open(temp.resolve("m.tmx"), temp.resolve("nope.exe").toString()))
                .startsWith("Tiled was not found at");
    }
}
