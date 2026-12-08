package dev.ember2d.demo.uilayout;

import static org.assertj.core.api.Assertions.assertThat;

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
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ProgressBar;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.app.EngineConfig;
import dev.ember2d.assets.Assets;
import dev.ember2d.i18n.Strings;
import dev.ember2d.input.Input;
import dev.ember2d.ui.MenuList;
import dev.ember2d.ui.TabPane;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiLayout;
import dev.ember2d.ui.UiLayoutEvent;
import dev.ember2d.ui.UiLayouts;
import dev.ember2d.ui.UiMode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The UI layout sample, headless (F-062): the three layouts build from the demo's manifest, art and string tables
 * in English and German; every string key they use is in both tables; the options tabs change with
 * {@code ui_tab_next}; the HUD's widgets are found and updated by the play scene's code; and the UI scale is a whole
 * number at 720p, 1080p, 1440p and 4K. Drawing is checked by the game and editor screenshot runs.
 */
class UiLayoutSmokeTest {

    static final Path ASSETS = Path.of("assets");

    final Map<String, String> paths = new HashMap<>();
    final Map<String, String> types = new HashMap<>();
    final Map<String, Object> loaded = new HashMap<>();
    final Set<String> pressed = new HashSet<>();
    final List<UiLayoutEvent> events = new ArrayList<>();
    BitmapFont font;
    Ui ui;
    Strings strings;
    UiLayouts layouts;

    @BeforeEach
    void setUp() {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        GL20 gl = stub(GL20.class);
        Gdx.gl = gl;
        Gdx.gl20 = gl;
        Gdx.app = stub(Application.class);
        for (JsonValue e = json("manifest.json").get("assets").child; e != null; e = e.next) {
            paths.put(e.getString("id"), e.getString("path"));
            types.put(e.getString("id"), e.getString("type"));
        }
        font = new BitmapFont();   // stands in for the freetype font, which needs its natives
        Assets assets = assets();
        ui = new Ui(stub(Batch.class), input());
        ui.layout(320f, 180f, 0, 0, 1280, 720);
        strings = new Strings(assets, null, "en", false);
        layouts = new UiLayouts(assets, ui, strings, null);
        layouts.listen(events::add);
    }

    @AfterEach
    void tearDown() {
        ui.dispose();
        font.dispose();
        loaded.values().forEach(v -> {
            if (v instanceof Texture t) {
                t.dispose();
            }
        });
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    Assets assets() {
        return (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> ((Class<?>) args[1]).cast(load((String) args[0]));
                    case "contains", "isLoaded" -> paths.containsKey((String) args[0]);
                    case "region" -> new TextureRegion((Texture) load((String) args[0]));
                    case "ids" -> List.copyOf(paths.keySet());
                    case "path" -> paths.getOrDefault((String) args[0], (String) args[0]);
                    case "generation" -> 0;
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
    }

    Object load(String id) {
        return loaded.computeIfAbsent(id, k -> switch (types.get(k)) {
            case "freetype" -> font;
            case "texture" -> {
                Pixmap pixmap = new Pixmap(Gdx.files.local(ASSETS.resolve(paths.get(k)).toString()));
                Texture texture = new Texture(pixmap);
                pixmap.dispose();
                yield texture;
            }
            default -> json(paths.get(k));
        });
    }

    Input input() {
        return (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
                (proxy, method, args) -> {
                    Class<?> r = method.getReturnType();
                    if (method.getName().equals("hasAction")) {
                        return bound().contains((String) args[0]);
                    }
                    if (method.getName().equals("justPressed")) {
                        return pressed.contains((String) args[0]);
                    }
                    if (r == Vector2.class && args != null && args[args.length - 1] instanceof Vector2 out) {
                        return out.setZero();
                    }
                    return r == boolean.class ? false : r == float.class ? 0f : r == int.class ? 0
                            : r == List.class ? List.of() : r == Map.class ? Map.of() : null;
                });
    }

    /** Every action the demo's {@code input.json} binds, in any context. */
    static Set<String> bound() {
        Set<String> out = new HashSet<>();
        for (JsonValue c = json("input.json").get("contexts").child; c != null; c = c.next) {
            for (JsonValue a = c.get("actions").child; a != null; a = a.next) {
                out.add(a.name);
            }
        }
        return out;
    }

    static JsonValue json(String path) {
        try {
            return new JsonReader().parse(Files.readString(ASSETS.resolve(path)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    UiLayout shown(String layoutId) {
        UiLayout layout = Screens.show(layouts, ui, layoutId);
        frame();
        return layout;
    }

    void frame() {
        ui.act(1f / 60f);
        pressed.clear();
    }

    @Test
    void theThreeLayoutsBuildInBothLanguages() {
        assertThat(types).containsEntry(Screens.TITLE, "ui").containsEntry(Screens.OPTIONS, "ui")
                .containsEntry(Screens.HUD, "ui");
        assertThat(strings.languages()).containsExactlyInAnyOrder("en", "de");
        for (String language : List.of("en", "de")) {
            strings.setLanguage(language);
            for (String id : List.of(Screens.TITLE, Screens.OPTIONS, Screens.HUD)) {
                assertThat(layouts.check(id)).as(id + " in " + language).isEmpty();
            }
        }
    }

    @Test
    void everyKeyTheLayoutsUseIsInBothStringTables() {
        Set<String> keys = new TreeSet<>();
        for (String id : List.of(Screens.TITLE, Screens.OPTIONS, Screens.HUD)) {
            collectKeys(json(paths.get(id)), keys);
        }
        assertThat(keys).contains("title.play", "options.fullscreen", "hud.health");
        for (String language : List.of("en", "de")) {
            Set<String> table = new HashSet<>();
            for (JsonValue s = json("strings/" + language + ".json").get("strings").child; s != null; s = s.next) {
                table.add(s.name);
            }
            assertThat(table).as(language).containsAll(keys);
        }
    }

    static void collectKeys(JsonValue v, Set<String> out) {
        for (JsonValue c = v.child; c != null; c = c.next) {
            if (c.isObject() && c.size == 1 && c.has("key") && c.get("key").isString()) {
                out.add(c.getString("key"));
            } else {
                collectKeys(c, out);
            }
        }
    }

    @Test
    void theTitleMenuFollowsTheLanguageAndPublishesItsEvents() {
        UiLayout title = shown(Screens.TITLE);
        MenuList menu = title.find("main", MenuList.class);
        assertThat(menu.size()).isEqualTo(4);
        assertThat(title.find("heading", Label.class).getText().toString()).isEqualTo("UI Layout");
        strings.setLanguage(Screens.nextLanguage(strings.languages(), strings.language()));
        frame();
        assertThat(strings.language()).isEqualTo("de");
        assertThat(title.find("play", com.badlogic.gdx.scenes.scene2d.ui.TextButton.class).getText().toString())
                .isEqualTo("Spielen");
        assertThat(Screens.nextLanguage(strings.languages(), "de")).isEqualTo("en");
        menu.activate(2);
        assertThat(events).extracting(UiLayoutEvent::event).containsExactly("language");
        assertThat(events.get(0).layout()).isEqualTo(Screens.TITLE);
    }

    @Test
    void theOptionsTabsChangeWithTheTabActionsAndTheWidgetsPublish() {
        UiLayout options = shown(Screens.OPTIONS);
        TabPane tabs = options.find("tabs", TabPane.class);
        assertThat(tabs.orientation()).isEqualTo(TabPane.Orientation.VERTICAL_LEFT);
        assertThat(tabs.selected()).isZero();
        pressed.add(TabPane.NEXT);
        frame();
        assertThat(tabs.selected()).isEqualTo(1);
        pressed.add(TabPane.PREVIOUS);
        frame();
        pressed.add(TabPane.PREVIOUS);
        frame();
        assertThat(tabs.selected()).as("wraps").isEqualTo(2);
        assertThat(options.find("effects", Slider.class).isVertical()).isTrue();
        options.find("volume", Slider.class).setValue(40f);
        options.find("music", CheckBox.class).setChecked(false);
        assertThat(events).extracting(UiLayoutEvent::event).containsExactly("tab", "tab", "tab", "volume", "music");
        assertThat(events.get(3).value()).isEqualTo(40f);
        assertThat(options.has("fullscreen")).as("headless (as on Android) the fullscreen box is left out").isFalse();
        assertThat(options.has("display_hint")).isTrue();
    }

    @Test
    void thePlaySceneUpdatesTheHud() {
        UiLayout hud = shown(Screens.HUD);
        PlayScene play = new PlayScene();
        play.bind(hud);
        play.addCoin();
        play.addCoin();
        assertThat(hud.find("score", Label.class).getText().toString()).isEqualTo("2");
        ProgressBar health = hud.find("health", ProgressBar.class);
        assertThat(health.getValue()).isEqualTo(10f);
        play.drain(2.5f);
        assertThat(health.getValue()).isEqualTo(8f);
        play.drain(7.5f);
        assertThat(health.getValue()).as("empty after 10 s").isEqualTo(0f);
        play.drain(1f);
        assertThat(health.getValue()).as("refilled").isEqualTo(10f);
    }

    @Test
    void theMenuScreensUseTheUiContextAndPlayUsesGameplay() {
        java.util.ArrayDeque<String> stack = new java.util.ArrayDeque<>(List.of("gameplay"));
        Input contexts = (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "topContext" -> stack.peek();
                    case "pushContext" -> {
                        stack.push((String) args[0]);
                        yield null;
                    }
                    case "popContext" -> stack.pop();
                    default -> null;
                });
        Screens.useContext(contexts, "ui");
        Screens.useContext(contexts, "ui");
        assertThat(stack).containsExactly("ui", "gameplay");
        Screens.useContext(contexts, "gameplay");
        assertThat(stack).containsExactly("gameplay");
        assertThat(bound()).contains("ui_back", "ui_confirm", "ui_tab_prev", "ui_tab_next", "quit");
    }

    @Test
    void theUiScaleIsWholeAtCommonScreenHeights() {
        EngineConfig config = DemoUiLayoutGame.config(false);
        assertThat(config.uiMode).isEqualTo(UiMode.SCREEN);
        assertThat(config.uiScale).isZero();
        for (int height : new int[] {720, 1080, 1440, 2160}) {
            float scale = height / config.uiReferenceHeight;
            assertThat(scale).as(height + "p").isEqualTo((float) Math.rint(scale));
        }
        config.validate();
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
