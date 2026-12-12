package dev.ember2d.editor.levelgen;

import dev.ember2d.kit.procgen.DevLevel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * "Play this seed" (F-075): a Gradle init script that passes a level to the game's dev run as the {@link DevLevel}
 * system properties, on the game's desktop {@code run} task only (release builds never see them).
 */
public final class PlaySeed {

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_./\\-]+");
    private static final Pattern PROJECT = Pattern.compile("[A-Za-z0-9_:\\-]+");
    /** The script's file name in its folder. */
    public static final String SCRIPT = "play-seed.init.gradle";

    private PlaySeed() {
    }

    /**
     * The init script.
     *
     * @param desktopProject the Gradle path of the game's desktop project, for example {@code :demos:demo-x:desktop}
     */
    public static String initScript(String desktopProject, DevLevel level) {
        if (!PROJECT.matcher(desktopProject).matches()) {
            throw new IllegalArgumentException("Not a Gradle project path: " + desktopProject);
        }
        if (!ID.matcher(level.id()).matches()) {
            throw new IllegalArgumentException("Not an asset ID: " + level.id());
        }
        String params = DevLevel.format(level.values());
        return "// Written by the Ember2D editor (F-075): Play this seed - the game's dev run opens this level.\n"
                + "allprojects { p ->\n"
                + "    if (p.path == '" + desktopProject + "') {\n"
                + "        p.tasks.matching { it.name == 'run' }.configureEach { task ->\n"
                + "            task.doFirst {\n"
                + "                task.systemProperty '" + DevLevel.GRAPH + "', '" + level.id() + "'\n"
                + "                task.systemProperty '" + DevLevel.SEED + "', '" + level.seed() + "'\n"
                + "                task.systemProperty '" + DevLevel.PARAMS + "', '" + quote(params) + "'\n"
                + "            }\n"
                + "        }\n"
                + "    }\n"
                + "}\n";
    }

    /** Writes the script as {@code <folder>/play-seed.init.gradle} and returns it. */
    public static Path write(Path folder, String desktopProject, DevLevel level) throws IOException {
        Files.createDirectories(folder);
        Path script = folder.resolve(SCRIPT);
        Files.writeString(script, initScript(desktopProject, level), StandardCharsets.UTF_8);
        return script;
    }

    private static String quote(String s) {
        return s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ").replace("\r", " ");
    }
}
