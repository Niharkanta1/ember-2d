package dev.ember2d.editor.uilayout;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiLayouts;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Headless libGDX (a do-nothing GL) and a game's assets in memory, for the runtime's {@link UiLayouts}. */
final class UiLayoutTestSupport implements AutoCloseable {

    final Map<String, Object> assets = new HashMap<>();
    final BitmapFont font;
    final Ui ui;
    final UiLayouts layouts;

    UiLayoutTestSupport() {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        GL20 gl = stub(GL20.class);
        Gdx.gl = gl;
        Gdx.gl20 = gl;
        Gdx.app = stub(Application.class);
        font = new BitmapFont();
        assets.put("font.pixel", font);
        assets.put("tex.coin", new Texture(new Pixmap(12, 12, Pixmap.Format.RGBA8888)));
        assets.put("strings.en", new JsonReader().parse("""
                {"version": 1, "language": "en", "strings": {"menu.title": "Title", "menu.play": "Play"}}"""));
        assets.put("strings.de", new JsonReader().parse("""
                {"version": 1, "language": "de", "strings": {"menu.title": "Titel"}}"""));
        ui = new Ui(stub(Batch.class), UiLayoutPreview.quietInput());
        layouts = new UiLayouts(assets(), ui, null, null);
    }

    Assets assets() {
        return (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> ((Class<?>) args[1]).cast(assets.get((String) args[0]));
                    case "contains", "isLoaded" -> assets.containsKey((String) args[0]);
                    case "region" -> new TextureRegion((Texture) assets.get((String) args[0]));
                    case "ids" -> List.copyOf(assets.keySet());
                    case "path" -> args[0] + ".json";
                    case "generation" -> 0;
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
    }

    List<String> check(UiLayoutDocument doc) {
        return layouts.check("ui.test", doc.json());
    }

    @Override
    public void close() {
        ui.dispose();
        font.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    static JsonValue json(String text) {
        return new JsonReader().parse(text);
    }

    static Path repoRoot() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.exists(p.resolve("settings.gradle"))) {
            p = p.getParent();
        }
        return p;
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
