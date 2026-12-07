package dev.ember2d.editor.map;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.resolvers.AbsoluteFileHandleResolver;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TmjMapLoader;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember2d.tilemap.TileMap;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

/**
 * Test support for the F-056 map tests: the repository's maps, and loading a map through the runtime's
 * {@link TileMap} without a window (headless files, do-nothing GL; as ember-core's HeadlessGdx).
 */
final class MapTestSupport {

    private MapTestSupport() {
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

    static Path fixtures() {
        return repoRoot().resolve("ember-core/src/test/resources/assets-test/maps");
    }

    /** Every TMX and TMJ map in the demos' assets and ember-core's test fixtures (no build output). */
    static List<Path> repositoryMaps() throws IOException {
        Path root = repoRoot();
        List<Path> out = new ArrayList<>();
        List<Path> roots = new ArrayList<>();
        try (Stream<Path> demos = Files.list(root.resolve("demos"))) {
            demos.map(d -> d.resolve("core/assets")).filter(Files::isDirectory).forEach(roots::add);
        }
        roots.add(fixtures());
        for (Path r : roots) {
            try (Stream<Path> files = Files.walk(r)) {
                files.filter(f -> {
                    String n = f.getFileName().toString();
                    return n.endsWith(".tmx") || n.endsWith(".tmj");
                }).sorted().forEach(out::add);
            }
        }
        return out;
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

    /** Loads a map file through libGDX's Tiled loader and the runtime's {@link TileMap} (needs {@link #installGdx}). */
    static TileMap runtimeMap(Path file, float pixelsPerUnit) {
        String path = file.toAbsolutePath().toString();
        TiledMap tiled = MapDocument.isJson(file) ? new TmjMapLoader(new AbsoluteFileHandleResolver()).load(path)
                : new TmxMapLoader(new AbsoluteFileHandleResolver()).load(path);
        return TileMap.of(tiled, file.getFileName().toString(), pixelsPerUnit);
    }

    static <T> T stub(Class<T> type) {
        return recorder(type, (name, args) -> { });
    }

    /** An interface implementation whose methods report their calls and return defaults. */
    @SuppressWarnings("unchecked")
    static <T> T recorder(Class<T> type, BiConsumer<String, Object[]> calls) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            calls.accept(method.getName(), args == null ? new Object[0] : args);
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
            }
            return null;
        });
    }

    /** Copies files into a folder, keeping their names. */
    static void copyInto(Path dir, Path... files) throws IOException {
        for (Path f : files) {
            Files.copy(f, dir.resolve(f.getFileName()));
        }
    }
}
