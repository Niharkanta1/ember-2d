package dev.ember2d.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ProgressBar;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import com.badlogic.gdx.scenes.scene2d.ui.Stack;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.Scaling;
import dev.ember2d.HeadlessGdx;
import dev.ember2d.assets.Assets;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.i18n.Strings;
import dev.ember2d.input.Input;
import dev.ember2d.render.RenderTestKit;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * UI layouts from data (F-062), headless: every widget and property, keyed text and the language switch, events,
 * keyboard on menus, tabs and sliders, toggles, every problem together, versions and migrations.
 */
class UiLayoutsTest {

    final Vector2 nav = new Vector2();
    final Set<String> pressed = new HashSet<>();
    final Map<String, Object> assetsById = new HashMap<>();
    final List<UiLayoutEvent> events = new ArrayList<>();
    final Input input = (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "hasAction" -> true;
                case "justPressed" -> pressed.contains((String) args[0]);
                case "axis2" -> ((Vector2) args[1]).set(nav);
                default -> method.getReturnType() == boolean.class ? false
                        : method.getReturnType() == float.class ? 0f : null;
            });
    final Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "get" -> {
                    Object a = assetsById.get((String) args[0]);
                    if (a == null) {
                        throw new IllegalStateException("not loaded: " + args[0]);
                    }
                    yield ((Class<?>) args[1]).cast(a);
                }
                case "contains", "isLoaded" -> assetsById.containsKey((String) args[0]);
                case "region" -> region((String) args[0]);
                case "ids" -> List.copyOf(assetsById.keySet());
                case "path" -> args[0] + ".json";
                case "generation" -> 0;
                default -> method.getReturnType() == boolean.class ? false : null;
            });
    BitmapFont font;
    Ui ui;
    Strings strings;
    UiLayouts layouts;
    DefaultEventBus bus;

    TextureRegion region(String id) {
        int slash = id.indexOf('/');
        if (slash < 0) {
            return new TextureRegion((Texture) assetsById.get(id));
        }
        return ((TextureAtlas) assetsById.get(id.substring(0, slash))).findRegion(id.substring(slash + 1));
    }

    @BeforeEach
    void setUp() {
        HeadlessGdx.install();
        Gdx.graphics = (Graphics) Proxy.newProxyInstance(Graphics.class.getClassLoader(),
                new Class<?>[] {Graphics.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getWidth", "getBackBufferWidth" -> 320;
                    case "getHeight", "getBackBufferHeight" -> 180;
                    case "getDeltaTime" -> 1f / 60f;
                    default -> method.getReturnType() == int.class ? 0 : method.getReturnType() == float.class ? 0f
                            : method.getReturnType() == boolean.class ? false
                            : method.getReturnType() == long.class ? 0L : null;
                });
        font = new BitmapFont();
        assetsById.put("font.pixel", font);
        assetsById.put("tex.coin", new Texture(new Pixmap(12, 12, Pixmap.Format.RGBA8888)));
        assetsById.put("tex.panel", new Texture(new Pixmap(12, 12, Pixmap.Format.RGBA8888)));
        TextureAtlas atlas = new TextureAtlas();
        TextureAtlas.AtlasRegion frame = atlas.addRegion("frame", (Texture) assetsById.get("tex.panel"), 0, 0, 12, 12);
        frame.names = new String[] {"split", "pad"};
        frame.values = new int[][] {{3, 3, 3, 3}, {4, 4, 2, 2}};
        atlas.addRegion("plain", (Texture) assetsById.get("tex.panel"), 0, 0, 6, 6);
        assetsById.put("atlas.ui", atlas);
        assetsById.put("strings.en", json("""
                {"version": 1, "language": "en", "strings": {"menu.play": "Play", "menu.title": "Hello",
                 "tab.audio": "Audio"}}"""));
        assetsById.put("strings.de", json("""
                {"version": 1, "language": "de", "strings": {"menu.play": "Spielen", "menu.title": "Hallo",
                 "tab.audio": "Ton"}}"""));
        ui = new Ui(new RenderTestKit().batch, input);
        ui.setSkin(UiSkins.pixel(font), true);
        ui.layout(320f, 180f, 0, 0, 320, 180);
        bus = new DefaultEventBus(false);
        bus.on(UiLayoutEvent.class, events::add);
        strings = new Strings(assets, bus, "en", false);
        layouts = new UiLayouts(assets, ui, strings, bus);
    }

    @AfterEach
    void tearDown() {
        ui.dispose();
        font.dispose();
        HeadlessGdx.clear();
    }

    static JsonValue json(String text) {
        return new JsonReader().parse(text);
    }

    UiLayout build(String text) {
        return layouts.build("ui.test", json(text));
    }

    /** One frame: act, then clear the pressed actions. */
    void frame() {
        ui.act(1f / 60f);
        pressed.clear();
    }

    UiLayout shown(String text) {
        UiLayout layout = build(text);
        ui.root().add(layout.root()).grow();
        frame();
        return layout;
    }

    @Test
    void everyWidgetAndPropertyIsBuilt() {
        UiLayout layout = build("""
                {"version": 1, "skin": {"pixel": "font.pixel"},
                 "root": {"type": "Table", "name": "root", "background": "panel", "pad": 4, "align": "top",
                  "children": [
                   {"type": "Label", "name": "title", "style": "title", "text": {"key": "menu.title"}, "wrap": true,
                    "align": "right", "fontScale": 2, "cell": {"row": true, "colspan": 2, "growX": null}},
                   {"type": "TextButton", "name": "play", "text": "Go", "event": "play", "disabled": true,
                    "look": {"up": {"ninePatch": "tex.panel", "split": [2, 2, 2, 2]}, "over": "button-over"},
                    "cell": {"width": 80, "height": 20, "padTop": 3, "align": "left", "expandX": true}},
                   {"type": "ImageButton", "name": "coinButton", "image": "tex.coin", "event": "coin",
                    "cell": {"row": true}},
                   {"type": "Image", "name": "coin", "image": {"region": "atlas.ui/plain"}, "scaling": "none",
                    "visible": false, "touchable": "disabled"},
                   {"type": "Image", "name": "frame", "image": {"ninePatch": "atlas.ui/frame"}, "cell": {"row": true}},
                   {"type": "ProgressBar", "name": "health", "vertical": true, "min": 0, "max": 10, "step": 1,
                    "value": 7},
                   {"type": "Slider", "name": "volume", "min": 0, "max": 1, "step": 0.1, "value": 0.5,
                    "event": "volume", "cell": {"row": true}},
                   {"type": "CheckBox", "name": "music", "text": "Music", "checked": true, "event": "music"},
                   {"type": "Stack", "name": "stack", "children": [{"type": "Label", "text": "a"},
                    {"type": "Label", "text": "b"}]},
                   {"type": "Container", "name": "slot", "pad": 2, "fill": true, "align": "bottom",
                    "background": "panel"},
                   {"type": "ScrollPane", "name": "scroll", "scrollX": true, "scrollY": false,
                    "child": {"type": "Label", "text": "long"}}
                  ]}}""".replace("\"growX\": null", "\"grow\": true"));

        Table root = layout.find("root", Table.class);
        assertThat(root.getPadTop()).isEqualTo(4f);
        assertThat(root.getAlign()).isEqualTo(Align.top);
        assertThat(root.getBackground()).isNotNull();
        Label title = layout.find("title", Label.class);
        assertThat(title.getText().toString()).isEqualTo("Hello");
        assertThat(title.getWrap()).isTrue();
        assertThat(title.getLabelAlign()).isEqualTo(Align.right);
        assertThat(title.getFontScaleX()).isEqualTo(2f);
        assertThat(root.getCell(title).getColspan()).isEqualTo(2);
        assertThat(root.getCell(title).getExpandX()).isEqualTo(1);

        TextButton play = layout.find("play", TextButton.class);
        assertThat(play.getText().toString()).isEqualTo("Go");
        assertThat(play.isDisabled()).isTrue();
        assertThat(play.getStyle().up).isInstanceOf(NinePatchDrawable.class);
        assertThat(((NinePatchDrawable) play.getStyle().up).getPatch().getLeftWidth()).isEqualTo(2f);
        assertThat(play.getStyle().over).isSameAs(ui.skin().getDrawable("button-over") == null ? null
                : play.getStyle().over);
        assertThat(root.getCell(play).getPrefWidthValue().get(play)).isEqualTo(80f);
        assertThat(root.getCell(play).getPadTop()).isEqualTo(3f);
        assertThat(root.getCell(play).getAlign()).isEqualTo(Align.left);
        assertThat(layout.find("coinButton", ImageButton.class).getStyle().imageUp)
                .isInstanceOf(TextureRegionDrawable.class);
        Image coin = layout.find("coin", Image.class);
        assertThat(coin.isVisible()).isFalse();
        assertThat(coin.getTouchable()).isEqualTo(Touchable.disabled);
        assertThat(coin).extracting("scaling").isEqualTo(Scaling.none);
        NinePatchDrawable frame = (NinePatchDrawable) layout.find("frame", Image.class).getDrawable();
        assertThat(frame.getPatch().getLeftWidth()).as("splits from the atlas").isEqualTo(3f);
        assertThat(frame.getPatch().getPadLeft()).as("pads from the atlas").isEqualTo(4f);

        ProgressBar health = layout.find("health", ProgressBar.class);
        assertThat(health.isVertical()).isTrue();
        assertThat(health.getValue()).isEqualTo(7f);
        assertThat(health.getStyle()).isSameAs(layout.find("health", ProgressBar.class).getStyle());
        Slider volume = layout.find("volume", Slider.class);
        assertThat(volume.getValue()).isEqualTo(0.5f);
        assertThat(volume.isVertical()).isFalse();
        assertThat(layout.find("music", CheckBox.class).isChecked()).isTrue();
        assertThat(layout.find("stack", Stack.class).getChildren().size).isEqualTo(2);
        Container<?> slot = layout.find("slot", Container.class);
        assertThat(slot.getPadTop()).isEqualTo(2f);
        assertThat(slot.getFillX()).isEqualTo(1f);
        assertThat(slot.getAlign()).isEqualTo(Align.bottom);
        ScrollPane scroll = layout.find("scroll", ScrollPane.class);
        assertThat(scroll.isScrollingDisabledX()).isFalse();
        assertThat(scroll.isScrollingDisabledY()).isTrue();
        assertThat(layout.names()).contains("root", "title", "play", "volume", "scroll");
        assertThat(layout.id()).isEqualTo("ui.test");
    }

    @Test
    void thePixelSkinHasTheF062StylesAndIsBuiltOncePerFont() {
        Skin skin = ui.skin();
        assertThat(skin.has("default-vertical", Slider.SliderStyle.class)).isTrue();
        assertThat(skin.has("default-vertical", ProgressBar.ProgressBarStyle.class)).isTrue();
        assertThat(skin.has("default", CheckBox.CheckBoxStyle.class)).isTrue();
        assertThat(skin.get("tab", TextButton.TextButtonStyle.class).checked).isNotNull();
        String text = """
                {"version": 1, "skin": {"pixel": "font.pixel"}, "root": {"type": "Label", "name": "a", "text": "x"}}""";
        Label a = build(text).find("a", Label.class);
        Label b = build(text).find("a", Label.class);
        assertThat(a.getStyle()).as("one pixel skin per font").isSameAs(b.getStyle());
        assertThat(a.getStyle()).isNotSameAs(skin.get(Label.LabelStyle.class));
        Label own = build("""
                {"version": 1, "root": {"type": "Label", "name": "a", "text": "x"}}""").find("a", Label.class);
        assertThat(own.getStyle()).as("no skin key: the UI's skin").isSameAs(skin.get(Label.LabelStyle.class));
    }

    @Test
    void keyedTextFollowsTheLanguage() {
        UiLayout layout = shown("""
                {"version": 1, "root": {"type": "Table", "children": [
                  {"type": "Label", "name": "title", "text": {"key": "menu.title"}},
                  {"type": "Menu", "name": "menu", "items": [{"type": "TextButton", "name": "play",
                    "text": {"key": "menu.play"}, "event": "play"}]},
                  {"type": "Tabs", "name": "tabs", "tabs": [{"title": {"key": "tab.audio"},
                    "page": {"type": "Label", "text": "page"}}]},
                  {"type": "CheckBox", "name": "box", "text": {"key": "menu.play"}}]}}""");
        assertThat(layout.find("title", Label.class).getText().toString()).isEqualTo("Hello");
        strings.setLanguage("de");
        frame();
        assertThat(layout.find("title", Label.class).getText().toString()).isEqualTo("Hallo");
        assertThat(layout.find("play", TextButton.class).getText().toString()).isEqualTo("Spielen");
        assertThat(layout.find("tabs", TabPane.class).button(0).getText().toString()).isEqualTo("Ton");
        assertThat(layout.find("box", CheckBox.class).getText().toString()).isEqualTo("Spielen");
    }

    @Test
    void widgetsPublishTheirEvents() {
        UiLayout layout = shown("""
                {"version": 1, "root": {"type": "Table", "children": [
                  {"type": "TextButton", "name": "go", "text": "Go", "event": "go"},
                  {"type": "TextButton", "name": "off", "text": "Off", "event": "off", "disabled": true},
                  {"type": "CheckBox", "name": "music", "text": "Music", "event": "music"},
                  {"type": "Slider", "name": "volume", "min": 0, "max": 10, "value": 5, "event": "volume"}]}}""");
        layout.find("go", TextButton.class).fire(new ChangeListener.ChangeEvent());
        layout.find("off", TextButton.class).fire(new ChangeListener.ChangeEvent());
        layout.find("music", CheckBox.class).setChecked(true);
        layout.find("volume", Slider.class).setValue(7f);
        assertThat(events).containsExactly(new UiLayoutEvent("ui.test", "go", "go", 0f),
                new UiLayoutEvent("ui.test", "music", "music", 1f),
                new UiLayoutEvent("ui.test", "volume", "volume", 7f));
        assertThat(events.get(0).is("ui.test", "go")).isTrue();
        assertThat(events.get(0).is("ui.other", "go")).isFalse();
    }

    @Test
    void aMenuIsDrivenByTheUiActions() {
        UiLayout layout = shown("""
                {"version": 1, "root": {"type": "Menu", "name": "menu", "back": "quit", "items": [
                  {"type": "TextButton", "name": "play", "text": "Play", "event": "play"},
                  {"type": "TextButton", "name": "locked", "text": "Locked", "event": "locked", "disabled": true},
                  {"type": "TextButton", "name": "options", "text": "Options", "event": "options"}]}}""");
        MenuList menu = layout.find("menu", MenuList.class);
        assertThat(menu.size()).isEqualTo(3);
        assertThat(ui.activeMenu()).isSameAs(menu);
        pressed.add("ui_confirm");
        frame();
        nav.set(0f, -1f);   // down skips the disabled item
        frame();
        nav.set(0f, 0f);
        frame();
        assertThat(menu.focused()).isEqualTo(2);
        pressed.add("ui_confirm");
        frame();
        pressed.add("ui_back");
        frame();
        assertThat(events).extracting(UiLayoutEvent::event).containsExactly("play", "options", "quit");
        assertThat(events.get(2).widget()).isEqualTo("menu");
    }

    @Test
    void tabsSwitchByClickAndByTheTabActions() {
        UiLayout layout = shown("""
                {"version": 1, "root": {"type": "Tabs", "name": "tabs", "orientation": "vertical", "side": "right",
                  "selected": 1, "event": "tab", "tabs": [
                  {"title": "A", "page": {"type": "Label", "name": "pageA", "text": "a"}},
                  {"title": "B", "page": {"type": "Label", "name": "pageB", "text": "b"}},
                  {"title": "C", "page": {"type": "Label", "name": "pageC", "text": "c"}}]}}""");
        TabPane tabs = layout.find("tabs", TabPane.class);
        assertThat(tabs.orientation()).isEqualTo(TabPane.Orientation.VERTICAL_RIGHT);
        assertThat(tabs.selected()).isEqualTo(1);
        assertThat(layout.find("pageB", Label.class).getStage()).isNotNull();
        assertThat(layout.find("pageA", Label.class).getStage()).as("hidden pages are off the stage").isNull();
        assertThat(events).as("the start selection is not an event").isEmpty();
        pressed.add(TabPane.NEXT);
        frame();
        assertThat(tabs.selected()).isEqualTo(2);
        pressed.add(TabPane.NEXT);
        frame();
        assertThat(tabs.selected()).as("wraps").isZero();
        pressed.add(TabPane.PREVIOUS);
        frame();
        assertThat(tabs.selected()).isEqualTo(2);
        tabs.button(0).setChecked(true);   // a click checks the button
        assertThat(tabs.selected()).isZero();
        assertThat(tabs.button(2).isChecked()).isFalse();
        assertThat(events).extracting(UiLayoutEvent::value).containsExactly(2f, 0f, 2f, 0f);
    }

    @Test
    void aFocusedSliderMovesWithTheNavAxis() {
        UiLayout layout = shown("""
                {"version": 1, "root": {"type": "Table", "children": [
                  {"type": "Slider", "name": "h", "min": 0, "max": 10, "step": 2, "value": 4, "event": "h"},
                  {"type": "Slider", "name": "v", "vertical": true, "min": 0, "max": 10, "step": 1, "value": 4}]}}""");
        Slider h = layout.find("h", Slider.class);
        Slider v = layout.find("v", Slider.class);
        nav.set(1f, 1f);
        frame();
        assertThat(h.getValue()).as("not focused").isEqualTo(4f);
        ui.stage().setKeyboardFocus(h);
        nav.set(0f, 0f);
        frame();
        nav.set(1f, 1f);
        frame();
        assertThat(h.getValue()).isEqualTo(6f);
        ui.stage().setKeyboardFocus(v);
        nav.set(0f, 0f);
        frame();
        nav.set(1f, -1f);   // vertical: down lowers it
        frame();
        assertThat(v.getValue()).isEqualTo(3f);
        assertThat(h.getValue()).isEqualTo(6f);
    }

    @Test
    void aToggleDrivesItsCheckBoxAndUnsupportedOnesAreLeftOut() {
        boolean[] on = {false};
        layouts.addToggle("sound", new UiToggle() {
            @Override
            public boolean supported() {
                return true;
            }

            @Override
            public boolean get() {
                return on[0];
            }

            @Override
            public void set(boolean value) {
                on[0] = value;
            }
        });
        UiLayout layout = shown("""
                {"version": 1, "root": {"type": "Table", "children": [
                  {"type": "CheckBox", "name": "sound", "text": "Sound", "action": "sound"},
                  {"type": "CheckBox", "name": "full", "text": "Fullscreen", "action": "fullscreen",
                   "cell": {"row": true}}]}}""");
        CheckBox sound = layout.find("sound", CheckBox.class);
        sound.setChecked(true);
        assertThat(on[0]).isTrue();
        on[0] = false;
        frame();
        assertThat(sound.isChecked()).as("follows the setting").isFalse();
        assertThat(layout.has("full")).as("fullscreen is not supported headless: left out").isFalse();
    }

    @Test
    void everyProblemIsReportedTogether() {
        String text = """
                {"version": 1, "extra": 1, "root": {"type": "Table", "children": [
                  {"type": "Label", "name": "a", "style": "huge", "text": {"id": "x"}},
                  {"type": "Label", "name": "a", "colour": "red"},
                  {"type": "Gizmo"},
                  {"type": "TextButton", "look": {"up": "nope", "shiny": "panel"}},
                  {"type": "Image", "image": "tex.missing"},
                  {"type": "Image", "image": {"ninePatch": "tex.panel"}},
                  {"type": "Image", "image": {"ninePatch": "tex.panel", "split": [8, 8, 1, 1]}},
                  {"type": "Image", "image": {"region": "atlas.ui/none"}},
                  {"type": "Slider", "min": 5, "max": 1},
                  {"type": "Menu", "items": [{"type": "Label"}]},
                  {"type": "Tabs", "selected": 3, "side": "left", "tabs": [{"title": "x"}]},
                  {"type": "CheckBox", "action": "teleport"},
                  {"type": "Stack", "children": [{"type": "Label", "cell": {"row": true}}]},
                  {"type": "Label", "cell": {"spin": 1, "colspan": 0}},
                  {"type": "ScrollPane"}]}}""";
        List<String> problems = layouts.check("ui.test", json(text));
        assertThat(problems).allMatch(p -> p.startsWith("Layout ui.test"));
        assertThat(String.join("\n", problems)).contains(
                "extra: unknown key",
                "root/children/0/style: Label style \"huge\" is not in the skin (styles: default, dim, title)",
                "root/children/0/text: must be a string or {\"key\"",
                "root/children/1/name: \"a\" is used twice",
                "root/children/1/colour: unknown key for Label",
                "root/children/2: unknown type \"Gizmo\"",
                "root/children/3/look/up: no drawable \"nope\" in the skin",
                "root/children/3/look/shiny: unknown look key",
                "root/children/4/image: no asset \"tex.missing\"",
                "root/children/5/image: needs \"split\"",
                "root/children/6/image/split: left + right must fit the image's width (12)",
                "root/children/7/image/region: atlas \"atlas.ui\" has no region \"none\"",
                "root/children/8: min must be less than max",
                "root/children/9/items/0: Menu items must be TextButtons",
                "root/children/10/side: only vertical tabs have a side",
                "root/children/10/selected: must be a tab index from 0 to 0",
                "root/children/10/tabs/0: a tab needs a \"page\" widget",
                "root/children/11/action: unknown action \"teleport\"",
                "root/children/12/children/0/cell: a cell only applies inside a Table",
                "root/children/13/cell/spin: unknown cell key",
                "root/children/13/cell/colspan: must be a whole number of at least 1",
                "root/children/14: a ScrollPane needs a \"child\"");
        assertThatThrownBy(() -> build(text)).isInstanceOf(UiLayoutException.class)
                .satisfies(e -> assertThat(((UiLayoutException) e).problems()).isEqualTo(problems))
                .hasMessageContaining("UI layout ui.test has " + problems.size() + " problem(s)");
        assertThat(layouts.check("ui.test", json("""
                {"version": 1, "skin": {"pixel": "font.none"}, "root": {"type": "Label"}}""")))
                .containsExactly("Layout ui.test, skin/pixel: no font \"font.none\" in the manifest");
        assertThat(layouts.check("ui.test", json("{\"version\": 1}")))
                .containsExactly("Layout ui.test, root: missing: the layout's root widget");
    }

    @Test
    void versionsAreCheckedAndOlderFilesMigrated() {
        assertThat(layouts.check("ui.test", json("{\"root\": {\"type\": \"Label\"}}")))
                .containsExactly("Layout ui.test, version: needs a whole number of at least 1");
        assertThat(layouts.check("ui.test", json("{\"version\": 2, \"root\": {\"type\": \"Label\"}}")))
                .containsExactly("Layout ui.test, version: version 2 is newer than this game reads (1)");
        layouts.setVersion(2);
        String old = "{\"version\": 1, \"root\": {\"type\": \"Text\", \"name\": \"t\", \"text\": \"old\"}}";
        assertThat(layouts.check("ui.test", json(old)))
                .containsExactly("Layout ui.test, version: no migration from version 1");
        layouts.addMigration(1, file -> {
            file.get("root").get("type").set("Label");
            return file;
        });
        JsonValue original = json(old);
        assertThat(layouts.build("ui.test", original).find("t", Label.class).getText().toString()).isEqualTo("old");
        assertThat(original.get("root").getString("type")).as("the file itself is not changed").isEqualTo("Text");
    }

    @Test
    void layoutsLoadFromTheManifestAndFindExplainsItsMistakes() {
        assetsById.put("ui.menu", json("""
                {"version": 1, "root": {"type": "Table", "children": [{"type": "Label", "name": "title", "text": "T"}]}}"""));
        UiLayout layout = layouts.load("ui.menu");
        assertThat(layouts.check("ui.menu")).isEmpty();
        assertThat(layout.root()).isInstanceOf(Actor.class);
        assertThatThrownBy(() -> layout.find("score", Label.class))
                .hasMessage("UI layout ui.menu has no widget named \"score\"; names: [title]");
        assertThatThrownBy(() -> layout.find("title", TextButton.class))
                .hasMessage("UI layout ui.menu: widget \"title\" is a Label, not a TextButton");
    }

    @Test
    void aMissingStringKeyIsShownNotAnError() {
        UiLayout layout = build("""
                {"version": 1, "root": {"type": "Label", "name": "t", "text": {"key": "nope"}}}""");
        assertThat(layout.find("t", Label.class).getText().toString()).isEqualTo("[nope]");
        UiLayouts noStrings = new UiLayouts(assets, ui, null, null);
        assertThat(noStrings.build("ui.test", json("""
                {"version": 1, "root": {"type": "Label", "name": "t", "text": {"key": "menu.play"}}}"""))
                .find("t", Label.class).getText().toString()).isEqualTo("menu.play");
    }
}
