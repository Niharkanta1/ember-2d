package dev.ember2d.editor.play;

import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.project.ProjectInspector;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.EcsSceneDocumentStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Play a built-in demo with its unsaved scene edits (F-047 amendment, 2026-12-08). Demos are never saved, so Play
 * copies the demo's {@code core/assets} to a temporary folder, writes the edited scene into the copy and starts the
 * dev run with a Gradle init script that points {@code ember.assetsDir} at the copy. The demo's own files are not
 * changed. The copy is replaced on the next Play and deleted when the editor exits.
 */
public final class DemoPlayCopy {

    /** The folder under the system temp folder that holds the copies, one sub-folder per game. */
    public static final String TEMP_FOLDER = "ember2d-editor-play";
    static final String INIT_SCRIPT = "play-edits.init.gradle";
    private static final Pattern GAME_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");

    private DemoPlayCopy() {
    }

    /** The copy's assets folder and the init script to pass to Gradle with {@code --init-script}. */
    public record Prepared(Path assetsDir, Path initScript) {
    }

    /** {@code <system temp>/ember2d-editor-play}. */
    public static Path defaultTempRoot() {
        return Path.of(System.getProperty("java.io.tmpdir"), TEMP_FOLDER).toAbsolutePath().normalize();
    }

    /**
     * Replaces {@code <tempRoot>/<game>} with a copy of the game's assets holding {@code edited} at the scene file's
     * place, and writes the init script next to it.
     */
    public static Prepared prepare(Path tempRoot, ProjectInspector.GameProject game, Path sceneFile,
            EcsSceneDocument edited, EcsSceneDocumentStore store) throws IOException {
        Objects.requireNonNull(edited, "edited");
        Objects.requireNonNull(store, "store");
        Path source = GameManifest.assetsDirFor(game).toAbsolutePath().normalize();
        Path scene = Objects.requireNonNull(sceneFile, "sceneFile").toAbsolutePath().normalize();
        if (!scene.startsWith(source)) {
            throw new IOException("The scene file is not in the game's assets folder: " + scene);
        }
        Path gameFolder = gameFolder(tempRoot, game.name());
        deleteTree(gameFolder);
        Path copy = gameFolder.resolve("assets");
        copyTree(source, copy);
        store.save(copy.resolve(source.relativize(scene).toString()), edited);
        Path script = gameFolder.resolve(INIT_SCRIPT);
        Files.writeString(script, initScript(game.name(), copy), StandardCharsets.UTF_8);
        return new Prepared(copy, script);
    }

    /** True when the manifest lists the scene file, so the game will load the edited copy. */
    public static boolean inManifest(GameManifest manifest, Path sceneFile) {
        if (manifest == null || sceneFile == null) {
            return false;
        }
        Path assets = manifest.assetsDir().toAbsolutePath().normalize();
        Path scene = sceneFile.toAbsolutePath().normalize();
        if (!scene.startsWith(assets)) {
            return false;
        }
        String relative = assets.relativize(scene).toString().replace('\\', '/');
        return manifest.entries().stream().anyMatch(e -> relative.equals(e.path()));
    }

    /**
     * A Gradle init script that sets {@code ember.assetsDir} to {@code assetsDir} for the game's desktop {@code run}
     * task only. It runs in {@code doFirst}, after the game's build script has set the property to the demo's own
     * assets.
     */
    static String initScript(String gameName, Path assetsDir) {
        String projectPath = ":demos:" + checkedName(gameName) + ":desktop";
        String dir = assetsDir.toAbsolutePath().normalize().toString().replace('\\', '/')
                .replace("'", "\\'");
        return "// Written by the Ember2D editor (F-047): play a built-in demo with its unsaved scene edits.\n"
                + "// The demo's own files are unchanged; the edited scene is in a temporary copy of its assets.\n"
                + "allprojects { p ->\n"
                + "    if (p.path == '" + projectPath + "') {\n"
                + "        p.tasks.matching { it.name == 'run' }.configureEach { task ->\n"
                + "            task.doFirst {\n"
                + "                task.systemProperty 'ember.assetsDir', '" + dir + "'\n"
                + "            }\n"
                + "        }\n"
                + "    }\n"
                + "}\n";
    }

    /** Deletes {@code <tempRoot>/<game>}; problems are ignored (the copy is in the temp folder). */
    public static void delete(Path tempRoot, String gameName) {
        try {
            deleteTree(gameFolder(tempRoot, gameName));
        } catch (IOException | IllegalArgumentException e) {
            // Left for the next Play or the system's temp cleanup.
        }
    }

    private static Path gameFolder(Path tempRoot, String gameName) {
        Path root = Objects.requireNonNull(tempRoot, "tempRoot").toAbsolutePath().normalize();
        return root.resolve(checkedName(gameName));
    }

    private static String checkedName(String gameName) {
        if (gameName == null || !GAME_NAME.matcher(gameName).matches() || gameName.contains("..")) {
            throw new IllegalArgumentException("Not a game name: " + gameName);
        }
        return gameName;
    }

    private static void copyTree(Path source, Path target) throws IOException {
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(target.resolve(source.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (attrs.isRegularFile()) {   // links are not followed or copied
                    Files.copy(file, target.resolve(source.relativize(file).toString()),
                            StandardCopyOption.REPLACE_EXISTING, LinkOption.NOFOLLOW_LINKS);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void deleteTree(Path folder) throws IOException {
        if (!Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) {
            Files.delete(folder);
            return;
        }
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException e) throws IOException {
                if (e != null) {
                    throw e;
                }
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
