package dev.ember2d.editor.animation;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember2d.editor.project.GameManifest;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Test support for the F-058 tests: the repository's animation files, and textures without a window (headless files,
 * do-nothing GL; as the map tests and ember-core's HeadlessGdx do).
 */
final class AnimationTestSupport {

    private AnimationTestSupport() {
    }

    static Path repoRoot() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.exists(p.resolve("settings.gradle"))) {
            p = p.getParent();
        }
        if (p == null) {
            throw new IllegalStateException("repository root not found");
        }
        return p;
    }

    static Path platformerAssets() {
        return repoRoot().resolve("demos/demo-platformer/core/assets");
    }

    /** ember-core's animation fixtures: sheets, an atlas and Aseprite exports (assets-test/anim). */
    static Path fixtures() {
        return repoRoot().resolve("ember-core/src/test/resources/assets-test");
    }

    /** Every clips and asm file in the demos' assets and ember-core's fixtures (no build output). */
    static List<Path> repositoryFiles() throws IOException {
        Path root = repoRoot();
        List<Path> roots = new ArrayList<>();
        try (Stream<Path> demos = Files.list(root.resolve("demos"))) {
            demos.map(d -> d.resolve("core/assets")).filter(Files::isDirectory).forEach(roots::add);
        }
        roots.add(fixtures());
        List<Path> out = new ArrayList<>();
        for (Path r : roots) {
            try (Stream<Path> files = Files.walk(r)) {
                files.filter(f -> {
                    String n = f.getFileName().toString();
                    return n.endsWith(".clips.json") || n.endsWith(".asm.json");
                }).sorted().forEach(out::add);
            }
        }
        return out;
    }

    /** A manifest for a folder, written into {@code dir/manifest.json} and read as the editor reads it. */
    static GameManifest manifest(Path assetsDir, Path dir, String entriesJson) throws IOException {
        Path file = dir.resolve("manifest.json");
        Files.writeString(file, "{ \"version\": 1, \"assets\": [" + entriesJson + "] }", StandardCharsets.UTF_8);
        GameManifest read = GameManifest.read(file);
        return new GameManifest(assetsDir, read.entries());
    }

    static void installGdx() {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        GL20 gl = stub(GL20.class);
        Gdx.gl = gl;
        Gdx.gl20 = gl;
        Gdx.app = stub(Application.class);
    }

    static void clearGdx() {
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    @SuppressWarnings("unchecked")
    static <T> T stub(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            if (r == boolean.class) {
                return false;
            } else if (r == int.class) {
                return 0;
            } else if (r == long.class) {
                return 0L;
            } else if (r == float.class) {
                return 0f;
            } else if (r == double.class) {
                return 0d;
            } else if (r == String.class) {
                return "";
            } else if (r == Application.ApplicationType.class) {
                return Application.ApplicationType.HeadlessDesktop;
            }
            return null;
        });
    }
}
