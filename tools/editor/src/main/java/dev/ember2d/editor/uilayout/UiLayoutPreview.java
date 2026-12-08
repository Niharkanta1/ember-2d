package dev.ember2d.editor.uilayout;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.assets.FolderAssets;
import dev.ember2d.core.Log;
import dev.ember2d.i18n.Strings;
import dev.ember2d.input.Input;
import dev.ember2d.ui.Insets;
import dev.ember2d.ui.TabPane;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiLayout;
import dev.ember2d.ui.UiLayoutEvent;
import dev.ember2d.ui.UiLayouts;
import dev.ember2d.ui.UiSkins;
import dev.ember2d.ui.UiToggle;
import imgui.ImDrawList;
import imgui.ImGui;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The UI Layout tab's preview (F-062): the layout built by the runtime's own {@link UiLayouts} on a real {@link Ui},
 * with the game's assets ({@link FolderAssets}) and strings, laid out for a screen profile as the engine lays out the
 * game's UI ({@link UiScreen#area}), and drawn into a FrameBuffer of the profile's pixel size. Clicking selects a
 * widget; with Interact on, clicks go to the widgets and their events are listed instead. A layout with problems
 * keeps showing its last good build. The {@code fullscreen} action switches a stand-in, never the editor's window.
 */
public final class UiLayoutPreview implements Disposable {

    private static final Log LOG = Log.get("editor.uilayout");
    /** The prefix of the names the preview gives every widget, so a click maps back to its JSON path. */
    static final String PATH_NAME = "#";
    private static final int EVENT_LOG = 12;

    private Path assetsDir;
    private UiScreen.Game game = UiScreen.Game.DEFAULT;
    private FolderAssets assets;
    private long manifestStamp = -1;
    private String assetsProblem;
    private final Set<String> loadedGroups = new LinkedHashSet<>();
    private final Map<String, Skin> pixelSkins = new HashMap<>();

    private SpriteBatch batch;
    private FrameBuffer buffer;
    private Ui ui;
    private Strings strings;
    private UiLayout layout;
    private final Map<Actor, String> paths = new IdentityHashMap<>();
    private final Map<String, String> realNames = new HashMap<>();
    private List<String> problems = List.of();
    private String shownKey;
    private UiScreen.Area area;
    private int screenWidth = 1;
    private int screenHeight = 1;
    private final Deque<String> events = new ArrayDeque<>();
    private boolean fullscreenStandIn;
    private float zoom;   // 0 = fit
    private float lastScale = 1f;

    /** The game's assets folder and UI settings; a change rebuilds everything. */
    public void setGame(Path assetsDir, UiScreen.Game game) {
        if (!java.util.Objects.equals(assetsDir, this.assetsDir) || !game.equals(this.game)) {
            this.assetsDir = assetsDir;
            this.game = game;
            closeAssets();
        }
    }

    /** The game's files changed (saved, imported, manifest updated): assets are read again on the next show. */
    public void reloadAssets() {
        closeAssets();
    }

    private void closeAssets() {
        disposeUi();
        for (Skin s : pixelSkins.values()) {
            s.dispose();
        }
        pixelSkins.clear();
        if (assets != null) {
            assets.dispose();
            assets = null;
        }
        loadedGroups.clear();
        shownKey = null;
    }

    private void disposeUi() {
        if (ui != null) {
            ui.dispose();
            ui = null;
        }
        layout = null;
        paths.clear();
        realNames.clear();
    }

    private FolderAssets assets() {
        long stamp = modified(assetsDir == null ? null : assetsDir.resolve(FolderAssets.MANIFEST));
        if (assets != null && stamp != manifestStamp) {
            LOG.info("UI layout preview: the manifest changed, reading the assets again");
            closeAssets();
        }
        if (assets == null && assetsDir != null) {
            try {
                assets = FolderAssets.open(assetsDir.toString());
                assetsProblem = null;
                manifestStamp = stamp;
            } catch (RuntimeException e) {
                assetsProblem = "Assets: " + e.getMessage();
            }
        }
        return assets;
    }

    private static long modified(Path p) {
        try {
            return p == null ? -1L : Files.getLastModifiedTime(p).toMillis();
        } catch (IOException | RuntimeException e) {
            return -1L;
        }
    }

    /** Loads the groups of every asset the layout names, and of the string tables. */
    private void loadFor(JsonValue file) {
        FolderAssets a = assets();
        if (a == null) {
            return;
        }
        Set<String> ids = new LinkedHashSet<>();
        collectIds(file, a, ids);
        for (String id : a.ids()) {
            if (id.startsWith("strings.")) {
                ids.add(id);
            }
        }
        for (String id : ids) {
            List<String> groups = a.groupsOf(id);
            if (groups.isEmpty() || a.isLoaded(id) || loadedGroups.contains(groups.get(0))) {
                continue;
            }
            String group = groups.get(0);
            loadedGroups.add(group);
            try {
                a.loadGroup(group).finish();
            } catch (RuntimeException e) {
                assetsProblem = "Asset group " + group + " did not load: " + e.getMessage();
                LOG.warn("UI layout preview: " + assetsProblem);
            }
        }
    }

    private static void collectIds(JsonValue v, FolderAssets a, Set<String> out) {
        if (v == null) {
            return;
        }
        if (v.isString()) {
            String s = v.asString();
            int slash = s.indexOf('/');
            String id = slash < 0 ? s : s.substring(0, slash);
            if (a.contains(id)) {
                out.add(id);
            }
            return;
        }
        for (JsonValue c = v.child; c != null; c = c.next) {
            collectIds(c, a, out);
        }
    }

    // ---- what the panel asks ----

    /** The game's languages ({@code strings.<code>} in the manifest). */
    public List<String> languages() {
        FolderAssets a = assets();
        List<String> out = new ArrayList<>();
        if (a != null) {
            for (String id : a.ids()) {
                if (id.startsWith("strings.")) {
                    out.add(id.substring("strings.".length()));
                }
            }
        }
        return out;
    }

    /** Each language's string keys (loaded tables only). */
    Map<String, Set<String>> keys() {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        FolderAssets a = assets();
        if (a == null) {
            return out;
        }
        for (String lang : languages()) {
            String id = "strings." + lang;
            if (!a.isLoaded(id)) {
                continue;
            }
            Set<String> keys = new TreeSet<>();
            try {
                JsonValue table = a.get(id, JsonValue.class).get("strings");
                for (JsonValue k = table == null ? null : table.child; k != null; k = k.next) {
                    keys.add(k.name);
                }
            } catch (RuntimeException e) {
                continue;
            }
            out.put(lang, keys);
        }
        return out;
    }

    /** The runtime's problems with the file last shown. */
    public List<String> problems() {
        return problems;
    }

    /** Why the assets could not be read or loaded, or null. */
    public String assetsProblem() {
        return assetsProblem;
    }

    /** The skin a layout's {@code skin} value names (null: the UI's), or null when it cannot be had. */
    Skin skinFor(JsonValue spec) {
        FolderAssets a = assets();
        try {
            if (spec == null) {
                return ui == null ? null : ui.skin();
            }
            if (spec.isString()) {
                return a != null && a.isLoaded(spec.asString()) ? a.get(spec.asString(), Skin.class) : null;
            }
            String font = spec.getString("pixel", null);
            if (font == null || a == null || !a.isLoaded(font)) {
                return null;
            }
            return pixelSkins.computeIfAbsent(font, f -> UiSkins.pixel(a.get(f, BitmapFont.class)));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The style names of {@code styleClass} in the skin. */
    static List<String> styles(Skin skin, Class<?> styleClass) {
        List<String> out = new ArrayList<>();
        if (skin != null && styleClass != null) {
            ObjectMap<String, ?> all = skin.getAll(styleClass);
            if (all != null) {
                for (ObjectMap.Entry<String, ?> e : all) {
                    out.add(e.key);
                }
            }
        }
        out.sort(String::compareTo);
        return out;
    }

    /** The skin's drawables, regions and nine-patches by name. */
    static List<String> drawables(Skin skin) {
        Set<String> out = new TreeSet<>();
        if (skin != null) {
            for (Class<?> c : List.of(Drawable.class, TextureRegion.class, NinePatch.class)) {
                ObjectMap<String, ?> all = skin.getAll(c);
                if (all != null) {
                    for (ObjectMap.Entry<String, ?> e : all) {
                        out.add(e.key);
                    }
                }
            }
        }
        return new ArrayList<>(out);
    }

    /** The image IDs the game has: textures and {@code atlas/region} of loaded atlases. */
    List<String> images() {
        List<String> out = new ArrayList<>();
        FolderAssets a = assets();
        if (a == null) {
            return out;
        }
        for (String id : a.ids()) {
            String type = a.typeOf(id);
            if ("texture".equals(type)) {
                out.add(id);
            } else if ("atlas".equals(type) && a.isLoaded(id)) {
                try {
                    for (TextureAtlas.AtlasRegion r : a.get(id, TextureAtlas.class).getRegions()) {
                        String rid = id + "/" + r.name;
                        if (!out.contains(rid)) {
                            out.add(rid);
                        }
                    }
                } catch (RuntimeException e) {
                    // an atlas that failed to load lists nothing
                }
            }
        }
        return out;
    }

    /** The size of an image ID's region in pixels, or null. */
    int[] imageSize(String id) {
        FolderAssets a = assets();
        try {
            TextureRegion r = a == null ? null : a.region(id);
            return r == null ? null : new int[] {r.getRegionWidth(), r.getRegionHeight()};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The region of an image ID (for the split editor), or null. */
    TextureRegion region(String id) {
        FolderAssets a = assets();
        try {
            return a == null ? null : a.region(id);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The newest events first ("event (widget) value"). */
    public List<String> events() {
        return List.copyOf(events);
    }

    public void clearEvents() {
        events.clear();
    }

    /** The UI area of the shown profile. */
    UiScreen.Area area() {
        return area;
    }

    /** The preview's zoom (screen pixels per profile pixel; 0 = fit). */
    public float zoom() {
        return zoom;
    }

    // ---- building ----

    /**
     * Shows a layout: rebuilds when the file, profile, screen size or language changed. Returns the runtime's
     * problems with the file (an empty list when it built).
     */
    public List<String> show(String layoutId, String fileText, UiScreen.Profile profile, int screenWidth,
            int screenHeight, String language, String selected) {
        String key = layoutId + "\n" + profile + "\n" + screenWidth + "x" + screenHeight + "\n" + language + "\n"
                + fileText;
        if (key.equals(shownKey)) {
            reveal(selected);
            return problems;
        }
        shownKey = key;
        JsonValue file;
        try {
            file = UiLayoutDocument.parse(fileText).json();
        } catch (IOException e) {
            problems = List.of("Layout " + layoutId + ": " + e.getMessage());
            return problems;
        }
        loadFor(file);
        FolderAssets a = assets();
        if (a == null) {
            problems = List.of("Layout " + layoutId + ": " + (assetsProblem == null ? "no assets folder"
                    : assetsProblem));
            return problems;
        }
        if (batch == null) {
            batch = new SpriteBatch();
        }
        Ui next = new Ui(batch, quietInput());
        strings = new Strings(a, null, language == null || language.isEmpty() ? "en" : language, false);
        if (language != null && strings.languages().contains(language)) {
            strings.setLanguage(language);
        }
        UiLayouts layouts = new UiLayouts(a, next, strings, null);
        layouts.addToggle("fullscreen", standIn());
        layouts.listen(this::logEvent);
        this.screenWidth = Math.max(1, screenWidth);
        this.screenHeight = Math.max(1, screenHeight);
        area = UiScreen.area(game, screenWidth, screenHeight, profile.insetLeft(), profile.insetTop(),
                profile.insetRight(), profile.insetBottom());
        next.layout(area.width(), area.height(), area.x(), area.y(), area.screenWidth(), area.screenHeight());
        next.setScreenMetrics(new Insets(area.insetLeft(), area.insetTop(), area.insetRight(), area.insetBottom()),
                1f, area.scale());
        List<String> found;
        try {
            found = layouts.check(layoutId, file);
        } catch (RuntimeException e) {
            found = List.of("Layout " + layoutId + ": " + e);
        }
        problems = found;
        if (!found.isEmpty()) {
            next.dispose();   // keep the last good build
            return problems;
        }
        try {
            Map<String, String> names = new HashMap<>();
            JsonValue named = UiLayoutDocument.parse(fileText).json();
            renameForPaths(named.get("root"), "root", names);
            UiLayout built = layouts.build(layoutId, named);
            next.root().add(built.root()).grow();
            disposeUi();
            ui = next;
            layout = built;
            realNames.putAll(names);
            for (String n : built.names()) {
                if (n.startsWith(PATH_NAME)) {
                    paths.put(built.find(n, Actor.class), n.substring(PATH_NAME.length()));
                }
            }
            ui.act(0f);
            reveal(selected);
        } catch (RuntimeException | IOException e) {
            next.dispose();
            problems = List.of("Layout " + layoutId + ": the preview could not build it: " + e.getMessage());
            LOG.warn("UI layout preview: " + e.getMessage(), e);
        }
        return problems;
    }

    /** Names every widget {@code #<path>} (menu items and tab pages too), remembering the real names. */
    static void renameForPaths(JsonValue w, String path, Map<String, String> realNames) {
        if (w == null || !w.isObject()) {
            return;
        }
        String real = w.getString("name", null);
        realNames.put(path, real);
        w.remove("name");
        JsonValue name = new JsonValue(PATH_NAME + path);
        w.addChild("name", name);
        for (String list : List.of("children", "items")) {
            JsonValue l = w.get(list);
            for (int i = 0; l != null && l.isArray() && i < l.size; i++) {
                renameForPaths(l.get(i), path + "/" + list + "/" + i, realNames);
            }
        }
        JsonValue tabs = w.get("tabs");
        for (int i = 0; tabs != null && tabs.isArray() && i < tabs.size; i++) {
            renameForPaths(tabs.get(i).get("page"), path + "/tabs/" + i + "/page", realNames);
        }
        renameForPaths(w.get("child"), path + "/child", realNames);
    }

    /** Shows the tab pages that hold the selected widget. */
    private void reveal(String selected) {
        if (layout == null || selected == null) {
            return;
        }
        int at = selected.indexOf("/tabs/");
        while (at >= 0) {
            String tabsPath = selected.substring(0, at);
            String rest = selected.substring(at + "/tabs/".length());
            int slash = rest.indexOf('/');
            try {
                int index = Integer.parseInt(slash < 0 ? rest : rest.substring(0, slash));
                if (layout.has(PATH_NAME + tabsPath)) {
                    TabPane pane = layout.find(PATH_NAME + tabsPath, TabPane.class);
                    if (index < pane.size() && pane.selected() != index) {
                        pane.select(index);
                    }
                }
            } catch (IllegalArgumentException e) {   // not a number, or a name that was not built
                return;
            }
            at = selected.indexOf("/tabs/", at + 1);
        }
    }

    private void logEvent(UiLayoutEvent e) {
        String widget = e.widget();
        if (widget != null && widget.startsWith(PATH_NAME)) {
            String path = widget.substring(PATH_NAME.length());
            String real = realNames.get(path);
            widget = real != null ? real : path;
        }
        events.addFirst(e.event() + "  (" + widget + ")  " + UiLayoutDocument.number(e.value()));
        while (events.size() > EVENT_LOG) {
            events.removeLast();
        }
    }

    private UiToggle standIn() {
        return new UiToggle() {
            @Override
            public boolean supported() {
                return true;
            }

            @Override
            public boolean get() {
                return fullscreenStandIn;
            }

            @Override
            public void set(boolean on) {
                fullscreenStandIn = on;
            }
        };
    }

    /** Menus, tabs and sliders read no keys in the preview. */
    static Input quietInput() {
        return (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
                (proxy, method, args) -> {
                    Class<?> r = method.getReturnType();
                    if (r == boolean.class) {
                        return false;
                    }
                    if (r == float.class) {
                        return 0f;
                    }
                    if (r == int.class) {
                        return 0;
                    }
                    if (r == Vector2.class && args != null && args.length > 0 && args[args.length - 1]
                            instanceof Vector2 out) {
                        return out.setZero();
                    }
                    if (r == List.class) {
                        return List.of();
                    }
                    if (r == Map.class) {
                        return Map.of();
                    }
                    if (method.getName().equals("toString")) {
                        return "preview input";
                    }
                    return null;
                });
    }

    // ---- drawing ----

    /**
     * Draws the preview into the space left; returns the widget path clicked (select mode), or null. With
     * {@code interact}, the mouse goes to the widgets.
     */
    public String draw(float width, float height, String selected, boolean interact, float delta) {
        if (ui == null || area == null) {
            ImGui.textDisabled(problems.isEmpty() ? "Nothing to show yet." : "The layout has problems; fix them "
                    + "to see it.");
            return null;
        }
        int sw = screenWidth;
        int sh = screenHeight;
        ui.act(Math.min(0.1f, delta));
        if (buffer == null || buffer.getWidth() != sw || buffer.getHeight() != sh) {
            if (buffer != null) {
                buffer.dispose();
            }
            buffer = new FrameBuffer(Pixmap.Format.RGBA8888, sw, sh, false);
        }
        buffer.begin();
        Gdx.gl.glClearColor(0f, 0f, 0f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        Gdx.gl.glViewport(area.x(), area.y(), area.screenWidth(), area.screenHeight());
        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
        Gdx.gl.glScissor(area.x(), area.y(), area.screenWidth(), area.screenHeight());
        Gdx.gl.glClearColor(0.16f, 0.17f, 0.2f, 1f);   // the game's area (black bars stay black)
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        ui.stage().getViewport().getCamera().update();
        ui.stage().draw();
        buffer.end();

        float fit = Math.min(width / sw, height / sh);
        float scale = zoom > 0f ? zoom : fit;
        lastScale = scale;
        float w = sw * scale;
        float h = sh * scale;
        float left = ImGui.getCursorScreenPosX() + Math.max(0f, (width - w) / 2f);
        float top = ImGui.getCursorScreenPosY();
        ImGui.setCursorScreenPos(left, top);
        ImGui.image(buffer.getColorBufferTexture().getTextureObjectHandle(), w, h, 0f, 1f, 1f, 0f);
        boolean hovered = ImGui.isItemHovered();
        ImDrawList draw = ImGui.getWindowDrawList();
        overlay(draw, left, top, scale, sh, selected);
        if (hovered && ImGui.getIO().getMouseWheel() != 0f && ImGui.getIO().getKeyCtrl()) {
            zoom = Math.max(0.1f, Math.min(4f, scale * (ImGui.getIO().getMouseWheel() > 0f ? 1.25f : 0.8f)));
        }
        if (hovered && ImGui.isMouseDoubleClicked(1)) {
            zoom = 0f;
        }
        float px = (ImGui.getMousePosX() - left) / scale;
        float yUp = sh - (ImGui.getMousePosY() - top) / scale;
        if (interact) {
            forward(hovered, px, yUp);
            return null;
        }
        if (hovered && ImGui.isMouseClicked(0)) {
            return hit(px, yUp);
        }
        return null;
    }

    /** The widget path under a point in buffer pixels (y up), or null. */
    String hit(float px, float yUp) {
        Vector2 stage = toStage(px, yUp);
        Actor a = ui.stage().hit(stage.x, stage.y, false);
        while (a != null && !paths.containsKey(a)) {
            a = a.getParent();
        }
        return a == null ? null : paths.get(a);
    }

    private Vector2 toStage(float px, float yUp) {
        float unitsPerPixel = area.width() / area.screenWidth();
        return new Vector2((px - area.x()) * unitsPerPixel, (yUp - area.y()) * unitsPerPixel);
    }

    private boolean pressed;

    /** Interact: the mouse as the stage's pointer 0 (screen y given so the stage's unproject lands on {@code yUp}). */
    private void forward(boolean hovered, float px, float yUp) {
        int screenX = Math.round(px);
        int screenY = Math.round(Gdx.graphics.getHeight() - yUp);
        if (hovered && ImGui.isMouseClicked(0)) {
            pressed = true;
            ui.stage().touchDown(screenX, screenY, 0, 0);
        } else if (pressed && ImGui.isMouseDown(0)) {
            ui.stage().touchDragged(screenX, screenY, 0);
        } else if (pressed) {
            pressed = false;
            ui.stage().touchUp(screenX, screenY, 0, 0);
        } else if (hovered) {
            ui.stage().mouseMoved(screenX, screenY);
        }
    }

    private void overlay(ImDrawList draw, float left, float top, float scale, int sh, String selected) {
        int insetColor = ImGui.colorConvertFloat4ToU32(1f, 0.35f, 0.35f, 0.5f);
        float units = area.screenWidth() / area.width();   // buffer pixels per UI unit
        float ax = left + area.x() * scale;
        float ay = top + (sh - area.y() - area.screenHeight()) * scale;
        float aw = area.screenWidth() * scale;
        float ah = area.screenHeight() * scale;
        // the safe area, inside the UI area
        float l = Math.max(0f, area.insetLeft()) * units * scale;
        float t = Math.max(0f, area.insetTop()) * units * scale;
        float r = Math.max(0f, area.insetRight()) * units * scale;
        float b = Math.max(0f, area.insetBottom()) * units * scale;
        if (l + t + r + b > 0f) {
            draw.addRect(ax + l, ay + t, ax + aw - r, ay + ah - b, insetColor, 0f, 0, 1f);
        }
        if (selected == null || layout == null) {
            return;
        }
        for (Map.Entry<Actor, String> e : paths.entrySet()) {
            if (!e.getValue().equals(selected) || e.getKey().getStage() == null) {
                continue;
            }
            Actor a = e.getKey();
            Vector2 lo = a.localToStageCoordinates(new Vector2(0f, 0f));
            Vector2 hi = a.localToStageCoordinates(new Vector2(a.getWidth(), a.getHeight()));
            float x0 = ax + lo.x * units * scale;
            float x1 = ax + hi.x * units * scale;
            float y0 = ay + ah - hi.y * units * scale;
            float y1 = ay + ah - lo.y * units * scale;
            int color = ImGui.colorConvertFloat4ToU32(0.94f, 0.48f, 0.23f, 1f);
            draw.addRect(x0 - 1f, y0 - 1f, x1 + 1f, y1 + 1f, color, 0f, 0, 2f);
        }
    }

    /** The scale the preview was last drawn at. */
    float lastScale() {
        return lastScale;
    }

    /** The real name of the widget at {@code path} in the last build (tests). */
    String realName(String path) {
        return realNames.get(path);
    }

    @Override
    public void dispose() {
        closeAssets();
        if (buffer != null) {
            buffer.dispose();
            buffer = null;
        }
        if (batch != null) {
            batch.dispose();
            batch = null;
        }
    }
}
