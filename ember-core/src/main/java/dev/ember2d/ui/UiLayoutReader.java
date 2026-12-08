package dev.ember2d.ui;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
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
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import com.badlogic.gdx.utils.Scaling;
import dev.ember2d.i18n.Strings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads {@code *.ui.json} for {@link UiLayouts} (F-062): {@link Check} finds every problem, {@link Build} builds. */
final class UiLayoutReader {

    /** The widget types and the keys each takes besides {@link #COMMON}. */
    static final Map<String, Set<String>> TYPES = new LinkedHashMap<>();
    static final Set<String> COMMON = Set.of("type", "name", "visible", "touchable", "cell");
    static final Set<String> CELL = Set.of("row", "colspan", "expandX", "expandY", "fillX", "fillY", "grow", "align",
            "pad", "padTop", "padLeft", "padBottom", "padRight", "width", "height", "minWidth", "minHeight");
    static final Set<String> MENU_ITEM = Set.of("type", "name", "text", "event", "disabled");
    static final Set<String> LOOK = Set.of("up", "over", "down", "focused", "disabled", "checked");
    static final Map<String, Integer> ALIGN = new LinkedHashMap<>();
    static final Map<String, Scaling> SCALING = new LinkedHashMap<>();
    static final Map<String, Touchable> TOUCHABLE = new LinkedHashMap<>();

    static {
        TYPES.put("Table", Set.of("children", "background", "pad", "align"));
        TYPES.put("Stack", Set.of("children"));
        TYPES.put("Container", Set.of("child", "background", "pad", "align", "fill"));
        TYPES.put("ScrollPane", Set.of("child", "style", "scrollX", "scrollY"));
        TYPES.put("Menu", Set.of("items", "back"));
        TYPES.put("Tabs", Set.of("orientation", "side", "selected", "event", "style", "tabs"));
        TYPES.put("Label", Set.of("style", "text", "wrap", "align", "fontScale"));
        TYPES.put("TextButton", Set.of("style", "text", "event", "disabled", "look"));
        TYPES.put("ImageButton", Set.of("style", "image", "event", "disabled", "look"));
        TYPES.put("Image", Set.of("image", "scaling"));
        TYPES.put("ProgressBar", Set.of("style", "vertical", "min", "max", "step", "value"));
        TYPES.put("Slider", Set.of("style", "vertical", "min", "max", "step", "value", "event"));
        TYPES.put("CheckBox", Set.of("style", "text", "checked", "event", "action"));
        ALIGN.put("center", Align.center);
        ALIGN.put("top", Align.top);
        ALIGN.put("bottom", Align.bottom);
        ALIGN.put("left", Align.left);
        ALIGN.put("right", Align.right);
        ALIGN.put("topLeft", Align.topLeft);
        ALIGN.put("topRight", Align.topRight);
        ALIGN.put("bottomLeft", Align.bottomLeft);
        ALIGN.put("bottomRight", Align.bottomRight);
        SCALING.put("fit", Scaling.fit);
        SCALING.put("fill", Scaling.fill);
        SCALING.put("stretch", Scaling.stretch);
        SCALING.put("none", Scaling.none);
        TOUCHABLE.put("enabled", Touchable.enabled);
        TOUCHABLE.put("disabled", Touchable.disabled);
        TOUCHABLE.put("childrenOnly", Touchable.childrenOnly);
    }

    private UiLayoutReader() {
    }

    static String problem(String layoutId, String path, String message) {
        return "Layout " + layoutId + (path.isEmpty() ? "" : ", " + path) + ": " + message;
    }

    /** The style class a widget type's {@code style} names. */
    static Class<?> styleClass(String type) {
        return switch (type) {
            case "Label" -> Label.LabelStyle.class;
            case "TextButton", "Tabs" -> TextButton.TextButtonStyle.class;
            case "ImageButton" -> ImageButton.ImageButtonStyle.class;
            case "ProgressBar" -> ProgressBar.ProgressBarStyle.class;
            case "Slider" -> Slider.SliderStyle.class;
            case "CheckBox" -> CheckBox.CheckBoxStyle.class;
            case "ScrollPane" -> ScrollPane.ScrollPaneStyle.class;
            default -> null;
        };
    }

    /** The style a widget uses when {@code style} is absent. */
    static String defaultStyle(String type, JsonValue widget) {
        return switch (type) {
            case "ProgressBar", "Slider" -> widget.getBoolean("vertical", false) ? "default-vertical"
                    : "default-horizontal";
            case "Tabs" -> "tab";
            default -> "default";
        };
    }

    // ---------------------------------------------------------------------------------------------------------------

    /** Finds every problem; never builds actors (it may build a pixel skin, which is kept for the build). */
    static final class Check {
        private final UiLayouts owner;
        private final String id;
        private final JsonValue file;
        private final List<String> problems;
        private final Set<String> names = new HashSet<>();
        private Skin skin;

        Check(UiLayouts owner, String id, JsonValue file, List<String> problems) {
            this.owner = owner;
            this.id = id;
            this.file = file;
            this.problems = problems;
        }

        void run() {
            for (JsonValue key = file.child; key != null; key = key.next) {
                if (!Set.of("version", "skin", "root").contains(key.name)) {
                    add(key.name, "unknown key (keys: version, skin, root)");
                }
            }
            skin = skin(file.get("skin"));
            JsonValue root = file.get("root");
            if (root == null) {
                add("root", "missing: the layout's root widget");
            } else {
                widget(root, "root", Parent.OTHER);
            }
        }

        private void add(String path, String message) {
            problems.add(problem(id, path, message));
        }

        private Skin skin(JsonValue value) {
            if (value == null) {
                return owner.ui().skin();
            }
            if (value.isString()) {
                String skinId = value.asString();
                if (!owner.assets().contains(skinId)) {
                    add("skin", "no asset \"" + skinId + "\" in the manifest");
                    return null;
                }
                try {
                    return owner.assets().get(skinId, Skin.class);
                } catch (RuntimeException e) {
                    add("skin", "\"" + skinId + "\" is not a loaded skin: " + e.getMessage());
                    return null;
                }
            }
            if (value.isObject() && value.size == 1 && value.has("pixel") && value.get("pixel").isString()) {
                String font = value.getString("pixel");
                if (!owner.assets().contains(font)) {
                    add("skin/pixel", "no font \"" + font + "\" in the manifest");
                    return null;
                }
                try {
                    owner.assets().get(font, BitmapFont.class);
                } catch (RuntimeException e) {
                    add("skin/pixel", "\"" + font + "\" is not a loaded font: " + e.getMessage());
                    return null;
                }
                return owner.pixelSkin(font);
            }
            add("skin", "must be a skin asset ID or {\"pixel\": \"<font id>\"}");
            return null;
        }

        private enum Parent { TABLE, OTHER }

        private void widget(JsonValue w, String path, Parent parent) {
            if (!w.isObject()) {
                add(path, "must be a JSON object with a \"type\"");
                return;
            }
            String type = w.getString("type", null);
            Set<String> keys = type == null ? null : TYPES.get(type);
            if (keys == null) {
                add(path, type == null ? "missing \"type\" (types: " + String.join(", ", TYPES.keySet()) + ")"
                        : "unknown type \"" + type + "\" (types: " + String.join(", ", TYPES.keySet()) + ")");
                return;
            }
            for (JsonValue k = w.child; k != null; k = k.next) {
                if (!COMMON.contains(k.name) && !keys.contains(k.name)) {
                    add(path + "/" + k.name, "unknown key for " + type + " (keys: " + sorted(keys) + ")");
                }
            }
            name(w, path);
            bool(w, "visible", path);
            choice(w, "touchable", path, TOUCHABLE.keySet());
            JsonValue cell = w.get("cell");
            if (cell != null) {
                if (parent != Parent.TABLE) {
                    add(path + "/cell", "a cell only applies inside a Table");
                } else {
                    cell(cell, path + "/cell");
                }
            }
            style(w, type, path);
            switch (type) {
                case "Table" -> {
                    drawable(w.get("background"), path + "/background", true);
                    number(w, "pad", path, 0f);
                    choice(w, "align", path, ALIGN.keySet());
                    children(w, path, Parent.TABLE);
                }
                case "Stack" -> children(w, path, Parent.OTHER);
                case "Container" -> {
                    drawable(w.get("background"), path + "/background", true);
                    number(w, "pad", path, 0f);
                    choice(w, "align", path, ALIGN.keySet());
                    bool(w, "fill", path);
                    if (w.has("child")) {
                        widget(w.get("child"), path + "/child", Parent.OTHER);
                    }
                }
                case "ScrollPane" -> {
                    bool(w, "scrollX", path);
                    bool(w, "scrollY", path);
                    if (w.has("child")) {
                        widget(w.get("child"), path + "/child", Parent.OTHER);
                    } else {
                        add(path, "a ScrollPane needs a \"child\"");
                    }
                }
                case "Menu" -> menu(w, path);
                case "Tabs" -> tabs(w, path);
                case "Label" -> {
                    text(w.get("text"), path + "/text");
                    bool(w, "wrap", path);
                    choice(w, "align", path, ALIGN.keySet());
                    number(w, "fontScale", path, Float.MIN_VALUE);
                }
                case "TextButton" -> {
                    text(w.get("text"), path + "/text");
                    string(w, "event", path);
                    bool(w, "disabled", path);
                    look(w.get("look"), path + "/look");
                }
                case "ImageButton" -> {
                    drawable(w.get("image"), path + "/image", false);
                    string(w, "event", path);
                    bool(w, "disabled", path);
                    look(w.get("look"), path + "/look");
                }
                case "Image" -> {
                    if (w.has("image")) {
                        drawable(w.get("image"), path + "/image", false);
                    } else {
                        add(path, "an Image needs an \"image\"");
                    }
                    choice(w, "scaling", path, SCALING.keySet());
                }
                case "ProgressBar", "Slider" -> range(w, path);
                case "CheckBox" -> {
                    text(w.get("text"), path + "/text");
                    bool(w, "checked", path);
                    string(w, "event", path);
                    if (w.has("action")) {
                        JsonValue a = w.get("action");
                        if (!a.isString() || owner.toggle(a.asString()) == null) {
                            String shown = a.isString() ? "\"" + a.asString() + "\""
                                    : a.toJson(JsonWriter.OutputType.minimal);
                            add(path + "/action", "unknown action " + shown + " (registered: fullscreen and any added with "
                                    + "addToggle)");
                        }
                    }
                }
                default -> throw new IllegalStateException(type);
            }
        }

        private void name(JsonValue w, String path) {
            JsonValue n = w.get("name");
            if (n == null) {
                return;
            }
            if (!n.isString() || n.asString().isEmpty()) {
                add(path + "/name", "must be a non-empty string");
            } else if (!names.add(n.asString())) {
                add(path + "/name", "\"" + n.asString() + "\" is used twice; names must be unique in a layout");
            }
        }

        private void children(JsonValue w, String path, Parent parent) {
            JsonValue children = w.get("children");
            if (children == null) {
                return;
            }
            if (!children.isArray()) {
                add(path + "/children", "must be an array of widgets");
                return;
            }
            int i = 0;
            for (JsonValue c = children.child; c != null; c = c.next, i++) {
                widget(c, path + "/children/" + i, parent);
            }
        }

        private void menu(JsonValue w, String path) {
            string(w, "back", path);
            if (skin != null && (!skin.has("default", TextButton.TextButtonStyle.class)
                    || !skin.has("focused", TextButton.TextButtonStyle.class))) {
                add(path, "a Menu needs the skin's TextButton styles \"default\" and \"focused\"");
            }
            JsonValue items = w.get("items");
            if (items == null || !items.isArray() || items.size == 0) {
                add(path + "/items", "a Menu needs \"items\": an array of TextButtons");
                return;
            }
            int i = 0;
            for (JsonValue item = items.child; item != null; item = item.next, i++) {
                String p = path + "/items/" + i;
                if (!item.isObject() || !"TextButton".equals(item.getString("type", null))) {
                    add(p, "Menu items must be TextButtons");
                    continue;
                }
                for (JsonValue k = item.child; k != null; k = k.next) {
                    if (!MENU_ITEM.contains(k.name)) {
                        add(p + "/" + k.name, "unknown key for a Menu item (keys: " + sorted(MENU_ITEM) + ")");
                    }
                }
                name(item, p);
                text(item.get("text"), p + "/text");
                string(item, "event", p);
                bool(item, "disabled", p);
            }
        }

        private void tabs(JsonValue w, String path) {
            choice(w, "orientation", path, Set.of("horizontal", "vertical"));
            choice(w, "side", path, Set.of("left", "right"));
            if (w.has("side") && !"vertical".equals(w.getString("orientation", "horizontal"))) {
                add(path + "/side", "only vertical tabs have a side");
            }
            string(w, "event", path);
            JsonValue tabs = w.get("tabs");
            if (tabs == null || !tabs.isArray() || tabs.size == 0) {
                add(path + "/tabs", "Tabs need \"tabs\": an array of {\"title\": ..., \"page\": ...}");
                return;
            }
            JsonValue selected = w.get("selected");
            if (selected != null && (!isWhole(selected) || selected.asInt() < 0 || selected.asInt() >= tabs.size)) {
                add(path + "/selected", "must be a tab index from 0 to " + (tabs.size - 1));
            }
            int i = 0;
            for (JsonValue tab = tabs.child; tab != null; tab = tab.next, i++) {
                String p = path + "/tabs/" + i;
                if (!tab.isObject()) {
                    add(p, "must be {\"title\": ..., \"page\": ...}");
                    continue;
                }
                for (JsonValue k = tab.child; k != null; k = k.next) {
                    if (!k.name.equals("title") && !k.name.equals("page")) {
                        add(p + "/" + k.name, "unknown key for a tab (keys: page, title)");
                    }
                }
                if (tab.has("title")) {
                    text(tab.get("title"), p + "/title");
                } else {
                    add(p, "a tab needs a \"title\"");
                }
                if (tab.has("page")) {
                    widget(tab.get("page"), p + "/page", Parent.OTHER);
                } else {
                    add(p, "a tab needs a \"page\" widget");
                }
            }
        }

        private void range(JsonValue w, String path) {
            bool(w, "vertical", path);
            number(w, "min", path, -Float.MAX_VALUE);
            number(w, "max", path, -Float.MAX_VALUE);
            number(w, "step", path, Float.MIN_VALUE);
            number(w, "value", path, -Float.MAX_VALUE);
            string(w, "event", path);
            float min = w.getFloat("min", 0f);
            float max = w.getFloat("max", 100f);
            if (allNumbers(w, "min", "max") && min >= max) {
                add(path, "min must be less than max (" + min + " >= " + max + ")");
            }
            if (allNumbers(w, "value", "min", "max") && w.has("value")) {
                float v = w.getFloat("value");
                if (v < min || v > max) {
                    add(path + "/value", v + " is outside " + min + ".." + max);
                }
            }
        }

        private boolean allNumbers(JsonValue w, String... keys) {
            for (String k : keys) {
                if (w.has(k) && !w.get(k).isNumber()) {
                    return false;
                }
            }
            return true;
        }

        private void cell(JsonValue cell, String path) {
            if (!cell.isObject()) {
                add(path, "must be an object");
                return;
            }
            for (JsonValue k = cell.child; k != null; k = k.next) {
                if (!CELL.contains(k.name)) {
                    add(path + "/" + k.name, "unknown cell key (keys: " + sorted(CELL) + ")");
                } else if (k.name.equals("align")) {
                    choice(cell, "align", path, ALIGN.keySet());
                } else if (Set.of("row", "expandX", "expandY", "fillX", "fillY", "grow").contains(k.name)) {
                    bool(cell, k.name, path);
                } else if (k.name.equals("colspan")) {
                    if (!isWhole(k) || k.asInt() < 1) {
                        add(path + "/colspan", "must be a whole number of at least 1");
                    }
                } else {
                    number(cell, k.name, path, 0f);
                }
            }
        }

        private void style(JsonValue w, String type, String path) {
            Class<?> styleClass = styleClass(type);
            if (styleClass == null) {
                return;
            }
            JsonValue s = w.get("style");
            if (s != null && !s.isString()) {
                add(path + "/style", "must be a string");
                return;
            }
            if (skin == null) {
                return;
            }
            String name = s != null ? s.asString() : defaultStyle(type, w);
            if (!skin.has(name, styleClass)) {
                String kind = type.equals("Tabs") ? "TextButton" : type;
                add(path + (s != null ? "/style" : ""), kind + " style \"" + name + "\" is not in the skin (styles: "
                        + String.join(", ", styleNames(styleClass)) + ")");
            }
        }

        private List<String> styleNames(Class<?> styleClass) {
            List<String> out = new ArrayList<>();
            var all = skin.getAll(styleClass);
            if (all != null) {
                for (var e : all) {
                    out.add(e.key);
                }
            }
            out.sort(null);
            return out;
        }

        private void look(JsonValue look, String path) {
            if (look == null) {
                return;
            }
            if (!look.isObject()) {
                add(path, "must be an object (keys: " + sorted(LOOK) + ")");
                return;
            }
            for (JsonValue k = look.child; k != null; k = k.next) {
                if (!LOOK.contains(k.name)) {
                    add(path + "/" + k.name, "unknown look key (keys: " + sorted(LOOK) + ")");
                } else {
                    drawable(k, path + "/" + k.name, true);
                }
            }
        }

        /**
         * A drawable: with {@code skinNames}, a string is a skin drawable; otherwise a string is a region ID. Objects:
         * {@code {"region": id}} or {@code {"ninePatch": id, "split": [l, r, t, b]}}.
         */
        private void drawable(JsonValue d, String path, boolean skinNames) {
            if (d == null) {
                return;
            }
            if (d.isString()) {
                if (skinNames) {
                    if (skin != null && skinDrawable(d.asString()) == null) {
                        add(path, "no drawable \"" + d.asString() + "\" in the skin");
                    }
                } else {
                    region(d.asString(), path);
                }
                return;
            }
            if (!d.isObject()) {
                add(path, "must be a name, {\"region\": id} or {\"ninePatch\": id, \"split\": [l, r, t, b]}");
                return;
            }
            if (d.has("region")) {
                if (d.size != 1 || !d.get("region").isString()) {
                    add(path, "{\"region\": id} takes one string");
                } else {
                    region(d.getString("region"), path + "/region");
                }
                return;
            }
            if (!d.has("ninePatch") || !d.get("ninePatch").isString()) {
                add(path, "must be a name, {\"region\": id} or {\"ninePatch\": id, \"split\": [l, r, t, b]}");
                return;
            }
            for (JsonValue k = d.child; k != null; k = k.next) {
                if (!k.name.equals("ninePatch") && !k.name.equals("split")) {
                    add(path + "/" + k.name, "unknown nine-patch key (keys: ninePatch, split)");
                }
            }
            TextureRegion region = region(d.getString("ninePatch"), path + "/ninePatch");
            JsonValue split = d.get("split");
            if (split == null) {
                if (region != null && !(region instanceof TextureAtlas.AtlasRegion atlas
                        && atlas.findValue("split") != null)) {
                    add(path, "needs \"split\": [left, right, top, bottom] in pixels (only an atlas region packed "
                            + "from a .9.png carries its own)");
                }
                return;
            }
            if (!split.isArray() || split.size != 4) {
                add(path + "/split", "must be [left, right, top, bottom] in pixels");
                return;
            }
            int[] s = new int[4];
            int i = 0;
            for (JsonValue v = split.child; v != null; v = v.next, i++) {
                if (!isWhole(v) || v.asInt() < 0) {
                    add(path + "/split", "must be four whole numbers of at least 0");
                    return;
                }
                s[i] = v.asInt();
            }
            if (region != null && (s[0] + s[1] > region.getRegionWidth() || s[2] + s[3] > region.getRegionHeight())) {
                add(path + "/split", "left + right must fit the image's width (" + region.getRegionWidth()
                        + ") and top + bottom its height (" + region.getRegionHeight() + ")");
            }
        }

        private Drawable skinDrawable(String name) {
            try {
                return skin.getDrawable(name);
            } catch (RuntimeException e) {
                return null;
            }
        }

        /** The region, or null after adding a problem. */
        private TextureRegion region(String regionId, String path) {
            int slash = regionId.indexOf('/');
            String assetId = slash < 0 ? regionId : regionId.substring(0, slash);
            if (!owner.assets().contains(assetId)) {
                add(path, "no asset \"" + assetId + "\" in the manifest");
                return null;
            }
            try {
                if (slash < 0) {
                    return new TextureRegion(owner.assets().get(assetId, Texture.class));
                }
                TextureAtlas.AtlasRegion region = owner.assets().get(assetId, TextureAtlas.class)
                        .findRegion(regionId.substring(slash + 1));
                if (region == null) {
                    add(path, "atlas \"" + assetId + "\" has no region \"" + regionId.substring(slash + 1) + "\"");
                }
                return region;
            } catch (RuntimeException e) {
                add(path, "\"" + assetId + "\" is not a loaded " + (slash < 0 ? "texture" : "atlas") + ": "
                        + e.getMessage());
                return null;
            }
        }

        private void text(JsonValue t, String path) {
            if (t == null || t.isString()) {
                return;
            }
            if (!t.isObject() || t.size != 1 || !t.has("key") || !t.get("key").isString()
                    || t.getString("key").isEmpty()) {
                add(path, "must be a string or {\"key\": \"<string key>\"}");
            }
        }

        private void bool(JsonValue w, String key, String path) {
            JsonValue v = w.get(key);
            if (v != null && !v.isBoolean()) {
                add(path + "/" + key, "must be true or false");
            }
        }

        private void string(JsonValue w, String key, String path) {
            JsonValue v = w.get(key);
            if (v != null && !v.isString()) {
                add(path + "/" + key, "must be a string");
            }
        }

        private void number(JsonValue w, String key, String path, float min) {
            JsonValue v = w.get(key);
            if (v != null && (!v.isNumber() || v.asFloat() < min || Float.isInfinite(v.asFloat()))) {
                add(path + "/" + key, min > 0f ? "must be a number above 0" : min == 0f ? "must be a number of at "
                        + "least 0" : "must be a number");
            }
        }

        private void choice(JsonValue w, String key, String path, Set<String> choices) {
            JsonValue v = w.get(key);
            if (v != null && (!v.isString() || !choices.contains(v.asString()))) {
                add(path + "/" + key, "must be one of " + String.join(", ", choices));
            }
        }

        private static boolean isWhole(JsonValue v) {
            return v.isNumber() && v.asDouble() == Math.rint(v.asDouble());
        }

        private static String sorted(Set<String> keys) {
            List<String> list = new ArrayList<>(keys);
            list.sort(null);
            return String.join(", ", list);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------

    /** Builds a layout that {@link Check} passed. */
    static final class Build {
        private final UiLayouts owner;
        private final String id;
        private final JsonValue file;
        private final Strings strings;
        private final Map<String, Actor> named = new HashMap<>();
        private final List<Runnable> keyedText = new ArrayList<>();
        private final List<UiLayout.ToggleBinding> toggles = new ArrayList<>();
        private Skin skin;

        Build(UiLayouts owner, String id, JsonValue file) {
            this.owner = owner;
            this.id = id;
            this.file = file;
            this.strings = owner.strings();
        }

        UiLayout run() {
            JsonValue s = file.get("skin");
            skin = s == null ? owner.ui().skin() : s.isString() ? owner.assets().get(s.asString(), Skin.class)
                    : owner.pixelSkin(s.getString("pixel"));
            Actor root = widget(file.get("root"));
            return new UiLayout(id, root, named, strings, keyedText, toggles);
        }

        /** The actor, or null for a check box whose toggle this platform lacks. */
        private Actor widget(JsonValue w) {
            String type = w.getString("type");
            String name = w.getString("name", null);
            Actor actor = switch (type) {
                case "Table" -> table(w);
                case "Stack" -> {
                    Stack stack = new Stack();
                    for (JsonValue c : children(w)) {
                        Actor a = widget(c);
                        if (a != null) {
                            stack.add(a);
                        }
                    }
                    yield stack;
                }
                case "Container" -> {
                    Container<Actor> c = new Container<>(w.has("child") ? widget(w.get("child")) : null);
                    if (w.has("background")) {
                        c.setBackground(drawable(w.get("background"), true));
                    }
                    if (w.has("pad")) {
                        c.pad(w.getFloat("pad"));
                    }
                    if (w.has("align")) {
                        c.align(ALIGN.get(w.getString("align")));
                    }
                    if (w.getBoolean("fill", false)) {
                        c.fill();
                    }
                    yield c;
                }
                case "ScrollPane" -> {
                    ScrollPane pane = new ScrollPane(widget(w.get("child")), skin, style(w, type));
                    pane.setScrollingDisabled(!w.getBoolean("scrollX", false), !w.getBoolean("scrollY", true));
                    pane.setFadeScrollBars(false);
                    yield pane;
                }
                case "Menu" -> menu(w);
                case "Tabs" -> tabs(w);
                case "Label" -> {
                    Label label = new Label(text(w.get("text")), skin, style(w, type));
                    keyed(w.get("text"), label::setText);
                    label.setWrap(w.getBoolean("wrap", false));
                    if (w.has("align")) {
                        label.setAlignment(ALIGN.get(w.getString("align")));
                    }
                    if (w.has("fontScale")) {
                        label.setFontScale(w.getFloat("fontScale"));
                    }
                    yield label;
                }
                case "TextButton" -> {
                    TextButton.TextButtonStyle st = new TextButton.TextButtonStyle(
                            skin.get(style(w, type), TextButton.TextButtonStyle.class));
                    look(st, w.get("look"));
                    TextButton button = new TextButton(text(w.get("text")), st);
                    keyed(w.get("text"), button::setText);
                    clicks(button, w, name);
                    yield button;
                }
                case "ImageButton" -> {
                    ImageButton.ImageButtonStyle st = new ImageButton.ImageButtonStyle(
                            skin.get(style(w, type), ImageButton.ImageButtonStyle.class));
                    if (w.has("image")) {
                        st.imageUp = drawable(w.get("image"), false);
                    }
                    look(st, w.get("look"));
                    ImageButton button = new ImageButton(st);
                    clicks(button, w, name);
                    yield button;
                }
                case "Image" -> {
                    Image image = new Image(drawable(w.get("image"), false));
                    image.setScaling(SCALING.get(w.getString("scaling", "fit")));
                    yield image;
                }
                case "ProgressBar" -> {
                    ProgressBar bar = new ProgressBar(w.getFloat("min", 0f), w.getFloat("max", 100f),
                            w.getFloat("step", 1f), w.getBoolean("vertical", false), skin, style(w, type));
                    bar.setAnimateDuration(0f);
                    bar.setValue(w.getFloat("value", w.getFloat("min", 0f)));
                    yield bar;
                }
                case "Slider" -> {
                    NavSlider slider = new NavSlider(owner.ui().input(), w.getFloat("min", 0f),
                            w.getFloat("max", 100f), w.getFloat("step", 1f), w.getBoolean("vertical", false), skin,
                            style(w, type));
                    slider.setValue(w.getFloat("value", w.getFloat("min", 0f)));
                    String event = w.getString("event", null);
                    slider.addListener(new ChangeListener() {
                        @Override
                        public void changed(ChangeEvent e, Actor actor) {
                            owner.publish(id, event, name, slider.getValue());
                        }
                    });
                    yield slider;
                }
                case "CheckBox" -> checkBox(w, name);
                default -> throw new IllegalStateException(type);
            };
            if (actor == null) {
                return null;
            }
            if (name != null) {
                actor.setName(name);
                named.put(name, actor);
            }
            actor.setVisible(w.getBoolean("visible", true));
            if (w.has("touchable")) {
                actor.setTouchable(TOUCHABLE.get(w.getString("touchable")));
            }
            return actor;
        }

        private Table table(JsonValue w) {
            Table table = new Table(skin);
            if (w.has("background")) {
                table.setBackground(drawable(w.get("background"), true));
            }
            if (w.has("pad")) {
                table.pad(w.getFloat("pad"));
            }
            if (w.has("align")) {
                table.align(ALIGN.get(w.getString("align")));
            }
            for (JsonValue c : children(w)) {
                Actor a = widget(c);
                JsonValue cellSpec = c.get("cell");
                if (a != null) {
                    Cell<Actor> cell = table.add(a);
                    if (cellSpec != null) {
                        cell(cell, cellSpec);
                    }
                }
                if (cellSpec != null && cellSpec.getBoolean("row", false)) {
                    table.row();
                }
            }
            return table;
        }

        private static void cell(Cell<Actor> cell, JsonValue c) {
            if (c.getBoolean("grow", false)) {
                cell.grow();
            }
            if (c.getBoolean("expandX", false)) {
                cell.expandX();
            }
            if (c.getBoolean("expandY", false)) {
                cell.expandY();
            }
            if (c.getBoolean("fillX", false)) {
                cell.fillX();
            }
            if (c.getBoolean("fillY", false)) {
                cell.fillY();
            }
            if (c.has("align")) {
                cell.align(ALIGN.get(c.getString("align")));
            }
            if (c.has("colspan")) {
                cell.colspan(c.getInt("colspan"));
            }
            if (c.has("pad")) {
                cell.pad(c.getFloat("pad"));
            }
            if (c.has("padTop")) {
                cell.padTop(c.getFloat("padTop"));
            }
            if (c.has("padLeft")) {
                cell.padLeft(c.getFloat("padLeft"));
            }
            if (c.has("padBottom")) {
                cell.padBottom(c.getFloat("padBottom"));
            }
            if (c.has("padRight")) {
                cell.padRight(c.getFloat("padRight"));
            }
            if (c.has("width")) {
                cell.width(c.getFloat("width"));
            }
            if (c.has("height")) {
                cell.height(c.getFloat("height"));
            }
            if (c.has("minWidth")) {
                cell.minWidth(c.getFloat("minWidth"));
            }
            if (c.has("minHeight")) {
                cell.minHeight(c.getFloat("minHeight"));
            }
        }

        private MenuList menu(JsonValue w) {
            MenuList menu = new MenuList(owner.ui(), skin);
            int index = 0;
            for (JsonValue item : children(w.get("items"))) {
                String event = item.getString("event", null);
                String itemName = item.getString("name", null);
                TextButton button = menu.add(text(item.get("text")), () -> owner.publish(id, event, itemName, 0f));
                keyed(item.get("text"), button::setText);
                if (item.getBoolean("disabled", false)) {
                    menu.setDisabled(index, true);
                }
                if (itemName != null) {
                    button.setName(itemName);
                    named.put(itemName, button);
                }
                index++;
            }
            String back = w.getString("back", null);
            if (back != null) {
                menu.onBack(() -> owner.publish(id, back, w.getString("name", null), 0f));
            }
            return menu;
        }

        private TabPane tabs(JsonValue w) {
            boolean vertical = "vertical".equals(w.getString("orientation", "horizontal"));
            TabPane.Orientation orientation = !vertical ? TabPane.Orientation.HORIZONTAL
                    : "right".equals(w.getString("side", "left")) ? TabPane.Orientation.VERTICAL_RIGHT
                    : TabPane.Orientation.VERTICAL_LEFT;
            TabPane pane = new TabPane(owner.ui(), skin, orientation, style(w, "Tabs"));
            for (JsonValue tab : children(w.get("tabs"))) {
                Actor page = widget(tab.get("page"));
                TextButton button = pane.addTab(text(tab.get("title")), page != null ? page : new Table());
                keyed(tab.get("title"), button::setText);
            }
            pane.select(w.getInt("selected", 0));
            String event = w.getString("event", null);
            String name = w.getString("name", null);
            pane.onChange(i -> owner.publish(id, event, name, i));
            return pane;
        }

        private Actor checkBox(JsonValue w, String name) {
            UiToggle toggle = w.has("action") ? owner.toggle(w.getString("action")) : null;
            if (toggle != null && !toggle.supported()) {
                return null;   // for example fullscreen on Android: the check box is left out
            }
            CheckBox box = new CheckBox(text(w.get("text")), skin, style(w, "CheckBox"));
            keyed(w.get("text"), box::setText);
            box.getImageCell().padRight(box.getStyle().font.getSpaceXadvance());   // a space between box and text
            box.setProgrammaticChangeEvents(false);
            box.setChecked(toggle != null ? toggle.get() : w.getBoolean("checked", false));
            box.setProgrammaticChangeEvents(true);
            String event = w.getString("event", null);
            box.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent e, Actor actor) {
                    if (toggle != null) {
                        toggle.set(box.isChecked());
                    }
                    owner.publish(id, event, name, box.isChecked() ? 1f : 0f);
                }
            });
            if (toggle != null) {
                toggles.add(new UiLayout.ToggleBinding(box, toggle));
            }
            return box;
        }

        private void clicks(Button button, JsonValue w, String name) {
            button.setDisabled(w.getBoolean("disabled", false));
            String event = w.getString("event", null);
            button.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent e, Actor actor) {
                    if (!button.isDisabled()) {
                        owner.publish(id, event, name, 0f);
                    }
                }
            });
        }

        private String style(JsonValue w, String type) {
            return w.getString("style", defaultStyle(type, w));
        }

        private void look(Button.ButtonStyle st, JsonValue look) {
            if (look == null) {
                return;
            }
            for (JsonValue k = look.child; k != null; k = k.next) {
                Drawable d = drawable(k, true);
                switch (k.name) {
                    case "up" -> st.up = d;
                    case "over" -> st.over = d;
                    case "down" -> st.down = d;
                    case "focused" -> st.focused = d;
                    case "disabled" -> st.disabled = d;
                    case "checked" -> st.checked = d;
                    default -> throw new IllegalStateException(k.name);
                }
            }
        }

        private Drawable drawable(JsonValue d, boolean skinNames) {
            if (d.isString()) {
                return skinNames ? skin.getDrawable(d.asString())
                        : new TextureRegionDrawable(owner.assets().region(d.asString()));
            }
            if (d.has("region")) {
                return new TextureRegionDrawable(owner.assets().region(d.getString("region")));
            }
            TextureRegion region = owner.assets().region(d.getString("ninePatch"));
            NinePatch patch;
            JsonValue split = d.get("split");
            if (split != null) {
                int[] s = split.asIntArray();
                patch = new NinePatch(region, s[0], s[1], s[2], s[3]);
            } else {
                TextureAtlas.AtlasRegion atlas = (TextureAtlas.AtlasRegion) region;
                int[] s = atlas.findValue("split");
                patch = new NinePatch(region, s[0], s[1], s[2], s[3]);
                int[] pads = atlas.findValue("pad");
                if (pads != null) {
                    patch.setPadding(pads[0], pads[1], pads[2], pads[3]);
                }
            }
            return new NinePatchDrawable(patch);
        }

        private String text(JsonValue t) {
            if (t == null) {
                return "";
            }
            if (t.isString()) {
                return t.asString();
            }
            String key = t.getString("key");
            return strings == null ? key : strings.get(key);
        }

        private void keyed(JsonValue t, java.util.function.Consumer<String> set) {
            if (t != null && t.isObject() && strings != null) {
                String key = t.getString("key");
                keyedText.add(() -> set.accept(strings.get(key)));
            }
        }

        private static List<JsonValue> children(JsonValue w) {
            JsonValue array = w.isArray() ? w : w.get("children");
            List<JsonValue> out = new ArrayList<>();
            if (array != null) {
                for (JsonValue c = array.child; c != null; c = c.next) {
                    out.add(c);
                }
            }
            return out;
        }
    }
}
