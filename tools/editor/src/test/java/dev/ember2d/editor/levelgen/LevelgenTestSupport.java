package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember2d.assets.internal.AssetManifest;
import dev.ember2d.assets.internal.GdxAssets;
import dev.ember2d.editor.project.GameManifest;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Shared setup of the F-075 tests: demo assets copied to a temp folder, a headless Gdx, the game's asset loader. */
final class LevelgenTestSupport {

    /** The manifest types generation reads (fonts, atlases and prefabs are left out of the headless loader). */
    private static final List<String> GEN_TYPES = List.of("json", "map", "text");

    private LevelgenTestSupport() {
    }

    static Path repoRoot() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.isRegularFile(p.resolve("settings.gradle"))) {
            p = p.getParent();
        }
        return p;
    }

    /** Copies a demo's {@code core/assets} into {@code temp/assets}; returns that folder. */
    static Path copyDemo(String demo, Path temp) throws IOException {
        Path source = repoRoot().resolve("demos/" + demo + "/core/assets");
        Path assets = temp.resolve("assets");
        try (Stream<Path> files = Files.walk(source)) {
            for (Path f : files.toList()) {
                Path to = assets.resolve(source.relativize(f).toString());
                if (Files.isDirectory(f)) {
                    Files.createDirectories(to);
                } else {
                    Files.copy(f, to);
                }
            }
        }
        return assets;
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

    /**
     * The game's own asset loader over a copied demo, with the manifest's generation assets (json, maps, text) in one
     * group {@code gen}, loaded. Dispose it after the test.
     */
    static GdxAssets gameAssets(Path assets) throws IOException {
        GameManifest manifest = GameManifest.read(assets.resolve("manifest.json"));
        StringBuilder entries = new StringBuilder();
        for (GameManifest.Entry e : manifest.entries()) {
            if (!GEN_TYPES.contains(e.type()) || e.path().equals("input.json")) {
                continue;
            }
            if (entries.length() > 0) {
                entries.append(",\n");
            }
            entries.append("{\"id\": \"").append(e.id()).append("\", \"path\": \"").append(e.path())
                    .append("\", \"type\": \"").append(e.type()).append("\", \"group\": \"gen\"}");
        }
        GdxAssets game = new GdxAssets(AssetManifest.parse("{ \"version\": 1, \"assets\": [" + entries + "] }",
                "manifest.json"), path -> Gdx.files.absolute(assets.resolve(path).toString()));
        game.loadGroup("gen").finish();
        return game;
    }

    @SuppressWarnings("unchecked")
    static <T> T stub(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, m, args) -> {
            Class<?> r = m.getReturnType();
            if (r == boolean.class) {
                return false;
            }
            if (r == int.class || r == short.class || r == byte.class) {
                return 0;
            }
            if (r == long.class) {
                return 0L;
            }
            if (r == float.class) {
                return 0f;
            }
            if (r == double.class) {
                return 0d;
            }
            if (r == char.class) {
                return '\0';
            }
            return null;
        });
    }
}
