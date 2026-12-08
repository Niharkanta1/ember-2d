package dev.ember2d.editor.uilayout;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ProgressBar;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.Log;
import dev.ember2d.editor.ui.Icons;
import dev.ember2d.editor.ui.Theme;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiFocusedFlags;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A UI Layout tab (F-062): one {@code *.ui.json} file. A palette adds widgets into the selected container (or after
 * the selected widget); the hierarchy selects, drags and drops, moves up and down, duplicates and removes; typed
 * fields edit the selected widget, its table cell and its drawables (with a nine-patch split editor); the preview
 * shows the layout as the game builds it at a screen profile and language. Undo, redo and save work as in the other
 * tabs; built-in demos can be edited but never saved. The file is polled every half second; a change on disk is read
 * again when the tab has no edits.
 */
public final class UiLayoutPanel implements Disposable {

    /** What the tab needs from the editor. */
    public interface Host {
        /** The game's assets folder. */
        Path assetsDir();

        /** The game's root folder (its sources give the UI settings). */
        Path gameRoot();

        /** The layout's manifest ID ({@code ui.<name>}), or null when it is not in the manifest yet. */
        String layoutIdFor(Path file);

        /** The preview settings kept for the game. */
        PreviewSettings settings();

        void settingsChanged(PreviewSettings settings);

        /** The file was saved. */
        void saved(Path file);
    }

    /** The preview's profile, orientation, language and free size, kept per game in the workspace. */
    public record PreviewSettings(String profile, boolean portrait, String language, int freeWidth, int freeHeight) {
        public static final PreviewSettings DEFAULT = new PreviewSettings("desktop", false, "", 1280, 720);
    }

    private static final Log LOG = Log.get("editor.uilayout");
    static final float POLL_SECONDS = 0.5f;

    private final Path file;
    private final String demoReason;
    private final UiLayoutPreview preview = new UiLayoutPreview();
    private UiLayoutHistory history;
    private UiLayoutDocument doc;
    private String loadError;
    private String status;
    private boolean focused;
    private String selected = "root";
    private boolean interact;
    private float pollTimer;
    private long fileStamp = -1;
    private List<UiLayoutValidation.Finding> findings = List.of();
    private String splitFor;   // the property path whose split editor is open
    private int dragLine = -1;
    private Host lastHost;
    private String profileOverride;   // the screenshot run's profile

    private UiLayoutPanel(Path file, String demoReason) {
        this.file = file.toAbsolutePath().normalize();
        this.demoReason = demoReason;
    }

    /**
     * Opens a layout file. {@code demoReason} (a built-in demo) lets it be edited but never saved; a file that is not
     * a JSON object opens with the parser's message and nothing to edit.
     */
    public static UiLayoutPanel open(Path file, String demoReason) {
        UiLayoutPanel panel = new UiLayoutPanel(file, demoReason);
        panel.load();
        return panel;
    }

    private void load() {
        try {
            doc = UiLayoutDocument.load(file);
            String text = doc.toJson();
            if (history == null) {
                history = new UiLayoutHistory(text);
            } else {
                history.reset(text);
            }
            if (!Files.readString(file).equals(text)) {
                LOG.debug("UI layout " + file + " is written in the editor's format when saved");
            }
            loadError = null;
            fileStamp = modified(file);
            if (!doc.exists(selected)) {
                selected = "root";
            }
        } catch (IOException | RuntimeException e) {
            loadError = e.getMessage();
            doc = null;
            history = null;
            LOG.warn("UI layout " + file + " could not be read: " + loadError);
        }
    }

    // ---- state ----

    public Path file() {
        return file;
    }

    public String title() {
        return file.getFileName().toString();
    }

    public boolean dirty() {
        return demoReason == null && edited();
    }

    public boolean edited() {
        return history != null && history.dirty();
    }

    public String saveBlockedReason() {
        return demoReason;
    }

    public boolean readOnly() {
        return loadError != null;
    }

    public boolean focused() {
        return focused;
    }

    public UiLayoutPreview preview() {
        return preview;
    }

    /** The document being edited, or null when the file cannot be read. */
    public UiLayoutDocument document() {
        return doc;
    }

    public String selected() {
        return selected;
    }

    /** The screenshot run's profile (overrides the saved one), or null. */
    public void setProfileOverride(String profileId) {
        this.profileOverride = profileId;
    }

    public boolean canUndo() {
        return history != null && history.canUndo();
    }

    public boolean canRedo() {
        return history != null && history.canRedo();
    }

    public String undoLabel() {
        return history == null ? null : history.undoLabel();
    }

    public String redoLabel() {
        return history == null ? null : history.redoLabel();
    }

    public void undo() {
        if (history != null) {
            history.undo();
            restore();
        }
    }

    public void redo() {
        if (history != null) {
            history.redo();
            restore();
        }
    }

    private void restore() {
        try {
            doc = UiLayoutDocument.parse(history.current());
            if (!doc.exists(selected)) {
                selected = "root";
            }
        } catch (IOException e) {
            LOG.warn("Undo could not read the layout text: " + e.getMessage(), e);
        }
    }

    /** A change shown now; {@link #commit} makes it one undo step (drags and typing). */
    private void change() {
        history.change(doc.toJson());
    }

    private void commit(String label) {
        history.commit(label);
    }

    /** A change that is one undo step at once. */
    private void record(String label) {
        history.record(doc.toJson(), label);
    }

    /** Problems for the Problems panel while the tab is open. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        if (loadError != null) {
            out.add("UI layout " + title() + ": " + loadError);
            return out;
        }
        String id = layoutId();
        for (UiLayoutValidation.Finding f : findings) {
            out.add(f.text(id));
        }
        return out;
    }

    private String layoutId() {
        String id = lastHost == null ? null : lastHost.layoutIdFor(file);
        if (id != null) {
            return id;
        }
        String name = title();
        return "ui." + (name.endsWith(UiLayoutTemplates.SUFFIX) ? name.substring(0, name.length()
                - UiLayoutTemplates.SUFFIX.length()) : name);
    }

    /** Saves the file; returns null on success, otherwise the problem. */
    public String save(Host host) {
        if (readOnly()) {
            return "The layout could not be read; it is not saved";
        }
        if (demoReason != null) {
            return demoReason;
        }
        try {
            history.commit(null);
            doc.save(file);
            history.markSaved();
            fileStamp = modified(file);
            status = "Saved " + file.getFileName();
            LOG.info("Saved UI layout " + file);
            if (host != null) {
                host.saved(file);
            }
            return null;
        } catch (IOException | RuntimeException e) {
            status = "Not saved: " + e.getMessage();
            LOG.warn("UI layout " + file + ": " + status, e);
            return status;
        }
    }

    public void requestSave(Host host) {
        if (dirty()) {
            save(host);
        }
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException | RuntimeException e) {
            return -1L;
        }
    }

    private void poll(float delta) {
        pollTimer += delta;
        if (pollTimer < POLL_SECONDS) {
            return;
        }
        pollTimer = 0f;
        long stamp = modified(file);
        if (stamp != fileStamp && (history == null || !history.dirty())) {
            LOG.info("UI layout changed on disk, reading it again: " + file);
            load();
        }
    }

    // ---- drawing ----

    public void draw(Host host) {
        lastHost = host;
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        poll(Gdx.graphics == null ? 0f : Gdx.graphics.getDeltaTime());
        if (loadError != null) {
            Theme.error("This layout could not be read: " + loadError);
            ImGui.textDisabled("Fix the file (or open it in a text editor) and it is read again.");
            return;
        }
        if (host != null) {
            preview.setGame(host.assetsDir(), UiScreen.fromSources(host.gameRoot()));
        }
        drawToolbar(host);
        if (ImGui.beginTable("##uiLayout", 3, ImGuiTableFlags.Resizable | ImGuiTableFlags.BordersInnerV)) {
            ImGui.tableSetupColumn("Widgets", ImGuiTableColumnFlags.WidthFixed, ImGui.getFontSize() * 16f);
            ImGui.tableSetupColumn("Properties", ImGuiTableColumnFlags.WidthFixed, ImGui.getFontSize() * 20f);
            ImGui.tableSetupColumn("Preview", ImGuiTableColumnFlags.WidthStretch);
            ImGui.tableNextColumn();
            if (ImGui.beginChild("##uiWidgets", 0f, 0f, false)) {
                drawPalette();
                ImGui.separator();
                drawHierarchy();
            }
            ImGui.endChild();
            ImGui.tableNextColumn();
            if (ImGui.beginChild("##uiProperties", 0f, 0f, false)) {
                drawProperties();
            }
            ImGui.endChild();
            ImGui.tableNextColumn();
            drawPreview(host);
            ImGui.endTable();
        }
    }

    private void drawToolbar(Host host) {
        String id = host == null ? null : host.layoutIdFor(file);
        ImGui.textDisabled((id == null ? "(not in the manifest yet)" : id) + "   " + doc.paths().size() + " widgets");
        ImGui.sameLine();
        if (demoReason != null) {
            Theme.warning(demoReason);
        } else {
            ImGui.beginDisabled(!dirty());
            if (ImGui.smallButton(Icons.label(Icons.SAVE, "Save"))) {
                save(host);
            }
            ImGui.endDisabled();
            if (status != null) {
                ImGui.sameLine();
                ImGui.textDisabled(status);
            }
        }
        ImGui.sameLine();
        ImGui.textDisabled("   Skin:");
        ImGui.sameLine();
        drawSkin();
    }

    private void drawSkin() {
        JsonValue skin = doc.skin();
        String shown = skin == null ? "the game's UI skin" : skin.isString() ? skin.asString()
                : "pixel " + skin.getString("pixel", "?");
        ImGui.setNextItemWidth(ImGui.getFontSize() * 12f);
        if (ImGui.beginCombo("##skin", shown)) {
            if (ImGui.selectable("the game's UI skin", skin == null)) {
                doc.setSkin(null);
                record("Skin");
            }
            ImGui.setItemTooltip("No skin key: the layout uses ui.skin() (the scene's)");
            for (String font : assetIds("freetype", "font")) {
                boolean is = skin != null && skin.isObject() && font.equals(skin.getString("pixel", null));
                if (ImGui.selectable("pixel " + font, is)) {
                    doc.setSkin(json("{\"pixel\": " + UiLayoutDocument.quote(font) + "}"));
                    record("Skin");
                }
            }
            for (String s : assetIds("skin")) {
                if (ImGui.selectable(s, skin != null && skin.isString() && s.equals(skin.asString()))) {
                    doc.setSkin(new JsonValue(s));
                    record("Skin");
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("The built-in pixel skin over a font, or a skin asset");
    }

    private List<String> assetIds(String... types) {
        List<String> out = new ArrayList<>();
        Path assets = lastHost == null ? null : lastHost.assetsDir();
        if (assets == null) {
            return out;
        }
        try {
            JsonValue manifest = new com.badlogic.gdx.utils.JsonReader().parse(Files.readString(
                    assets.resolve("manifest.json")));
            for (JsonValue e = manifest.get("assets") == null ? null : manifest.get("assets").child; e != null;
                    e = e.next) {
                if (List.of(types).contains(e.getString("type", ""))) {
                    out.add(e.getString("id", ""));
                }
            }
        } catch (IOException | RuntimeException e) {
            // no manifest: nothing to list
        }
        return out;
    }

    // ---- palette and hierarchy ----

    private void drawPalette() {
        ImGui.text("Add");
        String selectedType = doc.type(selected);
        int column = 0;
        for (String type : UiWidgets.types()) {
            boolean into = selectedType != null && doc.canAccept(selected, type);
            String parent = UiLayoutDocument.parentPath(selected);
            boolean after = !into && parent != null && UiLayoutDocument.indexOf(selected) >= 0
                    && doc.canAccept(parent, type);
            ImGui.beginDisabled(!into && !after);
            if (column % 2 == 1) {
                ImGui.sameLine(ImGui.getFontSize() * 7.5f);
            }
            if (ImGui.smallButton(type)) {
                selected = into ? doc.add(selected, type) : doc.addAfter(selected, type);
                record("Add " + type);
            }
            ImGui.endDisabled();
            ImGui.setItemTooltip(UiWidgets.help(type) + (into ? "\nAdds it into the selected widget"
                    : after ? "\nAdds it after the selected widget" : "\nSelect a container that can hold it"));
            column++;
        }
    }

    private void drawHierarchy() {
        ImGui.text("Widgets");
        String parent = UiLayoutDocument.parentPath(selected);
        boolean inList = parent != null && UiLayoutDocument.indexOf(selected) >= 0;
        ImGui.beginDisabled(!inList);
        if (ImGui.smallButton("Up")) {
            selected = doc.shift(selected, -1);
            record("Move up");
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Down")) {
            selected = doc.shift(selected, 1);
            record("Move down");
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Duplicate")) {
            selected = doc.duplicate(selected);
            record("Duplicate");
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(parent == null);
        if (ImGui.smallButton(Icons.label(Icons.DELETE, "Remove"))) {
            doc.remove(selected);
            selected = parent;
            record("Remove");
        }
        ImGui.endDisabled();
        if (doc.exists("root")) {
            drawNode("root");
        } else {
            Theme.warning("The file has no root widget.");
        }
    }

    private static final String PAYLOAD = "ember-ui-widget";

    private void drawNode(String path) {
        List<String> children = doc.children(path);
        int flags = ImGuiTreeNodeFlags.OpenOnArrow | ImGuiTreeNodeFlags.DefaultOpen
                | ImGuiTreeNodeFlags.SpanAvailWidth | (children.isEmpty() ? ImGuiTreeNodeFlags.Leaf : 0)
                | (path.equals(selected) ? ImGuiTreeNodeFlags.Selected : 0);
        String caption = doc.caption(path);
        String type = doc.type(path);
        boolean problem = hasProblem(path);
        String label = (problem ? Icons.WARNING + " " : "") + type + (caption.isEmpty() ? "" : "  " + caption)
                + "###" + path;
        boolean open = ImGui.treeNodeEx(label, flags);
        if (ImGui.isItemClicked() && !ImGui.isItemToggledOpen()) {
            selected = path;
        }
        if (!path.equals("root") && ImGui.beginDragDropSource()) {
            ImGui.setDragDropPayload(PAYLOAD, path);
            ImGui.text(type + (caption.isEmpty() ? "" : "  " + caption));
            ImGui.endDragDropSource();
        }
        if (ImGui.beginDragDropTarget()) {
            String dragged = ImGui.acceptDragDropPayload(PAYLOAD, String.class);
            if (dragged != null) {
                drop(dragged, path);
            }
            ImGui.endDragDropTarget();
        }
        if (open) {
            for (String c : children) {
                drawNode(c);
            }
            ImGui.treePop();
        }
    }

    /** A drop into a container that takes it (at its end), otherwise after the widget it was dropped on. */
    void drop(String dragged, String target) {
        if (dragged.equals(target) || target.startsWith(dragged + "/")) {
            return;
        }
        String type = doc.type(dragged);
        try {
            if (doc.canAccept(target, type)) {
                selected = doc.move(dragged, target, -1);
            } else {
                String parent = UiLayoutDocument.parentPath(target);
                int index = UiLayoutDocument.indexOf(target);
                if (parent == null || index < 0) {
                    return;
                }
                selected = doc.move(dragged, parent, index + 1);
            }
            record("Move " + type);
        } catch (IllegalArgumentException e) {
            status = e.getMessage();
        }
    }

    private boolean hasProblem(String path) {
        for (UiLayoutValidation.Finding f : findings) {
            if (f.widgetPath(doc).equals(path)) {
                return true;
            }
        }
        return false;
    }

    // ---- properties ----

    private void drawProperties() {
        String type = doc.type(selected);
        if (type == null || !UiWidgets.known(type)) {
            ImGui.textDisabled(type == null ? "Select a widget." : "Unknown type " + type
                    + " (see Problems); it can be removed.");
            return;
        }
        ImGui.text(type);
        ImGui.textDisabled(selected);
        boolean menuItem = selected.matches(".*/items/\\d+");
        if (selected.endsWith("/page")) {
            String tab = selected.substring(0, selected.length() - "/page".length());
            ImGui.separatorText("Tab");
            drawText(tab, "title", "Title");
        }
        ImGui.separatorText("Widget");
        for (UiWidgets.Property p : menuItem ? menuItemProperties() : UiWidgets.all(type)) {
            ImGui.pushID(p.key());
            drawProperty(selected, type, p);
            ImGui.popID();
        }
        String parent = UiLayoutDocument.parentPath(selected);
        if (parent != null && "Table".equals(doc.type(parent))) {
            ImGui.separatorText("Cell (in the table)");
            ImGui.pushID("cell");
            for (UiWidgets.Property p : UiWidgets.cell()) {
                ImGui.pushID(p.key());
                drawCellProperty(p);
                ImGui.popID();
            }
            ImGui.popID();
        }
        List<UiLayoutValidation.Finding> own = new ArrayList<>();
        for (UiLayoutValidation.Finding f : findings) {
            if (f.widgetPath(doc).equals(selected)) {
                own.add(f);
            }
        }
        if (!own.isEmpty()) {
            ImGui.separatorText("Problems");
            for (UiLayoutValidation.Finding f : own) {
                ImGui.pushTextWrapPos(0f);
                if (f.error()) {
                    Theme.error(f.path().substring(Math.min(f.path().length(), selected.length())) + " " + f.message());
                } else {
                    Theme.warning(f.path().substring(Math.min(f.path().length(), selected.length())) + " "
                            + f.message());
                }
                ImGui.popTextWrapPos();
            }
        }
    }

    private static List<UiWidgets.Property> menuItemProperties() {
        List<UiWidgets.Property> out = new ArrayList<>();
        for (UiWidgets.Property p : UiWidgets.all("TextButton")) {
            if (UiWidgets.MENU_ITEM_KEYS.contains(p.key())) {
                out.add(p);
            }
        }
        return out;
    }

    private void drawProperty(String path, String type, UiWidgets.Property p) {
        JsonValue w = doc.node(path);
        JsonValue v = w.get(p.key());
        switch (p.kind()) {
            case STRING -> drawString(path, p.key(), p.label());
            case TEXT -> drawText(path, p.key(), p.label());
            case BOOL -> {
                boolean on = v != null && v.isBoolean() ? v.asBoolean() : Boolean.TRUE.equals(p.defaultValue());
                if (ImGui.checkbox(p.label(), on)) {
                    doc.set(path, p.key(), Boolean.TRUE.equals(p.defaultValue()) == !on ? null : !on);
                    record(p.label());
                }
            }
            case FLOAT, INT -> drawNumber(path, p, v, false);
            case CHOICE -> drawChoice(path, p, v, false);
            case STYLE -> drawStyle(path, type, p, v);
            case DRAWABLE -> drawDrawable(path, p.key(), p.label(), "image".equals(p.key()));
            case LOOK -> drawLook(path);
            case ACTION -> {
                String current = v != null && v.isString() ? v.asString() : "";
                ImGui.setNextItemWidth(ImGui.getFontSize() * 10f);
                if (ImGui.beginCombo(p.label(), current.isEmpty() ? "(none)" : current)) {
                    if (ImGui.selectable("(none)", current.isEmpty())) {
                        doc.clear(path, p.key());
                        record(p.label());
                    }
                    for (String c : p.choices()) {
                        if (ImGui.selectable(c, c.equals(current))) {
                            doc.set(path, p.key(), c);
                            record(p.label());
                        }
                    }
                    ImGui.endCombo();
                }
                ImGui.setItemTooltip("fullscreen: the check box switches fullscreen on desktop (saved with "
                        + "DisplaySettings.attach); it is left out on Android");
            }
        }
    }

    private void drawCellProperty(UiWidgets.Property p) {
        JsonValue cell = doc.node(selected).get("cell");
        JsonValue v = cell == null ? null : cell.get(p.key());
        switch (p.kind()) {
            case BOOL -> {
                boolean on = v != null && v.isBoolean() && v.asBoolean();
                if (ImGui.checkbox(p.label(), on)) {
                    doc.setCell(selected, p.key(), on ? null : Boolean.TRUE);
                    record("Cell " + p.label());
                }
            }
            case FLOAT, INT -> drawNumber(selected, p, v, true);
            case CHOICE -> drawChoice(selected, p, v, true);
            default -> {
            }
        }
    }

    private void drawString(String path, String key, String label) {
        JsonValue v = doc.node(path).get(key);
        ImString text = new ImString(v != null && v.isString() ? v.asString() : "", 256);
        ImGui.setNextItemWidth(ImGui.getFontSize() * 12f);
        if (ImGui.inputText(label, text)) {
            doc.set(path, key, text.get().isEmpty() ? null : text.get());
            change();
        }
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit(label);
        }
    }

    /** A literal text or a string key ({@code {"key": ...}}), with the game's keys to pick from. */
    private void drawText(String path, String key, String label) {
        JsonValue v = doc.node(path).get(key);
        boolean keyed = v != null && v.isObject();
        String value = keyed ? v.getString("key", "") : v != null && v.isString() ? v.asString() : "";
        if (ImGui.checkbox("Key##" + key, keyed)) {
            doc.set(path, key, keyed ? new JsonValue(value) : json("{\"key\": " + UiLayoutDocument.quote(value) + "}"));
            record(label + (keyed ? " as text" : " as key"));
            return;
        }
        ImGui.setItemTooltip("A string key from the game's strings.<language> tables (F-025)");
        ImGui.sameLine();
        ImString text = new ImString(value, 512);
        ImGui.setNextItemWidth(ImGui.getFontSize() * (keyed ? 9f : 12f));
        if (ImGui.inputText(label + "##" + key, text)) {
            doc.set(path, key, keyed ? json("{\"key\": " + UiLayoutDocument.quote(text.get()) + "}") : text.get());
            change();
        }
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit(label);
        }
        if (keyed) {
            Set<String> keys = new LinkedHashSet<>();
            for (Set<String> k : preview.keys().values()) {
                keys.addAll(k);
            }
            ImGui.sameLine();
            if (ImGui.beginCombo("##keys" + key, "", imgui.flag.ImGuiComboFlags.NoPreview)) {
                for (String k : keys) {
                    if (ImGui.selectable(k, k.equals(value))) {
                        doc.set(path, key, json("{\"key\": " + UiLayoutDocument.quote(k) + "}"));
                        record(label);
                    }
                }
                if (keys.isEmpty()) {
                    ImGui.textDisabled("The game has no string tables");
                }
                ImGui.endCombo();
            }
        }
    }

    private void drawNumber(String path, UiWidgets.Property p, JsonValue v, boolean cell) {
        boolean set = v != null && (v.isNumber());
        if (ImGui.checkbox("##on", set)) {
            Object value = set ? null : p.defaultValue() != null ? p.defaultValue() : 0f;
            if (cell) {
                doc.setCell(path, p.key(), value);
            } else {
                doc.set(path, p.key(), value);
            }
            record(p.label());
            return;
        }
        ImGui.setItemTooltip(set ? "Set; untick to leave it out (the default)" : "Not set: the default applies");
        ImGui.sameLine();
        ImGui.beginDisabled(!set);
        ImGui.setNextItemWidth(ImGui.getFontSize() * 9f);
        if (p.kind() == UiWidgets.Kind.INT) {
            int[] value = {set ? v.asInt() : p.defaultValue() instanceof Integer i ? i : 0};
            if (ImGui.dragInt(p.label(), value, 0.1f, 0, 1000)) {
                setNumber(path, p.key(), value[0], cell);
                change();
            }
        } else {
            float[] value = {set ? v.asFloat() : p.defaultValue() instanceof Float f ? f : 0f};
            if (ImGui.dragFloat(p.label(), value, 0.5f, -10000f, 10000f, "%.2f")) {
                setNumber(path, p.key(), value[0], cell);
                change();
            }
        }
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit(p.label());
        }
        ImGui.endDisabled();
    }

    private void setNumber(String path, String key, Number value, boolean cell) {
        if (cell) {
            doc.setCell(path, key, value);
        } else {
            doc.set(path, key, value);
        }
    }

    private void drawChoice(String path, UiWidgets.Property p, JsonValue v, boolean cell) {
        String current = v != null && v.isString() ? v.asString() : null;
        ImGui.setNextItemWidth(ImGui.getFontSize() * 9f);
        if (ImGui.beginCombo(p.label(), current == null ? "(" + p.defaultValue() + ")" : current)) {
            if (ImGui.selectable("(default: " + p.defaultValue() + ")", current == null)) {
                if (cell) {
                    doc.setCell(path, p.key(), null);
                } else {
                    doc.clear(path, p.key());
                }
                record(p.label());
            }
            for (String c : p.choices()) {
                if (ImGui.selectable(c, c.equals(current))) {
                    if (cell) {
                        doc.setCell(path, p.key(), c);
                    } else {
                        doc.set(path, p.key(), c);
                    }
                    record(p.label());
                }
            }
            ImGui.endCombo();
        }
    }

    private static Class<?> styleClass(String type) {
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

    private void drawStyle(String path, String type, UiWidgets.Property p, JsonValue v) {
        String current = v != null && v.isString() ? v.asString() : null;
        Skin skin = preview.skinFor(doc.skin());
        List<String> styles = UiLayoutPreview.styles(skin, styleClass(type));
        String def = p.defaultValue() != null ? (String) p.defaultValue()
                : doc.node(path).getBoolean("vertical", false) ? "default-vertical" : "default-horizontal";
        ImGui.setNextItemWidth(ImGui.getFontSize() * 9f);
        if (ImGui.beginCombo(p.label(), current == null ? "(" + def + ")" : current)) {
            if (ImGui.selectable("(default: " + def + ")", current == null)) {
                doc.clear(path, p.key());
                record(p.label());
            }
            for (String s : styles) {
                if (ImGui.selectable(s, s.equals(current))) {
                    doc.set(path, p.key(), s);
                    record(p.label());
                }
            }
            if (skin == null) {
                ImGui.textDisabled("The skin is not loaded");
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("The skin's " + type + " styles");
    }

    private void drawLook(String path) {
        if (!ImGui.treeNodeEx("Look (overrides the style)", 0)) {
            return;
        }
        for (String key : UiWidgets.LOOK_KEYS) {
            ImGui.pushID(key);
            drawLookEntry(path, key);
            ImGui.popID();
        }
        ImGui.treePop();
    }

    private void drawLookEntry(String path, String key) {
        JsonValue look = doc.node(path).get("look");
        JsonValue v = look == null ? null : look.get(key);
        drawDrawableValue(key, v, false, next -> {
            JsonValue l = doc.node(path).get("look");
            JsonValue copy = l == null ? new JsonValue(JsonValue.ValueType.object) : UiLayoutDocument.copy(l);
            copy.remove(key);
            if (next != null) {
                JsonValue n = UiLayoutDocument.copy(next);
                copy.addChild(key, n);
            }
            doc.set(path, "look", copy.child == null ? null : copy);
        }, path + "/look/" + key);
    }

    private void drawDrawable(String path, String key, String label, boolean image) {
        JsonValue v = doc.node(path).get(key);
        drawDrawableValue(label, v, image, next -> doc.set(path, key, next), path + "/" + key);
    }

    /**
     * A drawable: none, a skin drawable (or for {@code image} a region ID as a plain string), a region, or a
     * nine-patch with its split.
     */
    private void drawDrawableValue(String label, JsonValue v, boolean image, java.util.function.Consumer<JsonValue>
            set, String id) {
        String mode = v == null ? "None" : v.isString() ? (image ? "Region" : "Skin")
                : v.has("ninePatch") ? "Nine-patch" : "Region";
        List<String> modes = image ? List.of("None", "Region", "Nine-patch")
                : List.of("None", "Skin", "Region", "Nine-patch");
        ImGui.setNextItemWidth(ImGui.getFontSize() * 6f);
        if (ImGui.beginCombo(label + "##mode", mode)) {
            for (String m : modes) {
                if (ImGui.selectable(m, m.equals(mode)) && !m.equals(mode)) {
                    String first = firstImage();
                    switch (m) {
                        case "None" -> set.accept(null);
                        case "Skin" -> set.accept(new JsonValue(firstOr(UiLayoutPreview.drawables(
                                preview.skinFor(doc.skin())), "panel")));
                        case "Region" -> set.accept(image ? new JsonValue(first)
                                : json("{\"region\": " + UiLayoutDocument.quote(first) + "}"));
                        default -> set.accept(json("{\"ninePatch\": " + UiLayoutDocument.quote(first) + "}"));
                    }
                    record(label);
                }
            }
            ImGui.endCombo();
        }
        if (v == null) {
            return;
        }
        ImGui.indent();
        switch (mode) {
            case "Skin" -> {
                String current = v.asString();
                ImGui.setNextItemWidth(ImGui.getFontSize() * 10f);
                if (ImGui.beginCombo("Drawable##" + id, current)) {
                    for (String d : UiLayoutPreview.drawables(preview.skinFor(doc.skin()))) {
                        if (ImGui.selectable(d, d.equals(current))) {
                            set.accept(new JsonValue(d));
                            record(label);
                        }
                    }
                    ImGui.endCombo();
                }
            }
            case "Region" -> {
                String current = v.isString() ? v.asString() : v.getString("region", "");
                String picked = imageCombo("Image##" + id, current);
                if (picked != null) {
                    set.accept(image ? new JsonValue(picked) : json("{\"region\": " + UiLayoutDocument.quote(picked)
                            + "}"));
                    record(label);
                }
            }
            default -> drawNinePatch(label, v, set, id);
        }
        ImGui.unindent();
    }

    private String firstImage() {
        List<String> images = preview.images();
        return images.isEmpty() ? "" : images.get(0);
    }

    private static String firstOr(List<String> list, String fallback) {
        return list.isEmpty() ? fallback : list.contains(fallback) ? fallback : list.get(0);
    }

    /** A combo of the game's images; the one picked, or null. */
    private String imageCombo(String label, String current) {
        String picked = null;
        ImGui.setNextItemWidth(ImGui.getFontSize() * 11f);
        if (ImGui.beginCombo(label, current.isEmpty() ? "(pick)" : current)) {
            for (String i : preview.images()) {
                if (ImGui.selectable(i, i.equals(current))) {
                    picked = i;
                }
            }
            ImGui.endCombo();
        }
        return picked;
    }

    private void drawNinePatch(String label, JsonValue v, java.util.function.Consumer<JsonValue> set, String id) {
        String image = v.getString("ninePatch", "");
        String picked = imageCombo("Image##" + id, image);
        if (picked != null) {
            JsonValue next = UiLayoutDocument.copy(v);
            next.get("ninePatch").set(picked);
            set.accept(next);
            record(label);
            return;
        }
        TextureRegion region = preview.region(image);
        int[] atlasSplit = region instanceof TextureAtlas.AtlasRegion a ? a.findValue("split") : null;
        JsonValue split = v.get("split");
        int[] values = split != null && split.isArray() && split.size == 4 ? split.asIntArray()
                : atlasSplit != null ? atlasSplit.clone() : new int[] {0, 0, 0, 0};
        if (split == null && atlasSplit != null) {
            ImGui.textDisabled("Split from the atlas (.9.png): " + atlasSplit[0] + ", " + atlasSplit[1] + ", "
                    + atlasSplit[2] + ", " + atlasSplit[3]);
        }
        ImGui.setNextItemWidth(ImGui.getFontSize() * 12f);
        if (ImGui.dragInt4("Split L R T B##" + id, values, 0.2f, 0, 4096)) {
            setSplit(v, set, values);
            change();
        }
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit(label + " split");
        }
        ImGui.setItemTooltip("Pixels from the left, right, top and bottom edges that do not stretch");
        if (region != null) {
            boolean open = id.equals(splitFor);
            if (ImGui.smallButton((open ? "Hide" : "Edit") + " split##" + id)) {
                splitFor = open ? null : id;
            }
            if (id.equals(splitFor)) {
                drawSplitEditor(region, values, v, set, label);
            }
        }
    }

    private static void setSplit(JsonValue v, java.util.function.Consumer<JsonValue> set, int[] values) {
        JsonValue next = UiLayoutDocument.copy(v);
        next.remove("split");
        next.addChild("split", json("[" + values[0] + ", " + values[1] + ", " + values[2] + ", " + values[3] + "]"));
        set.accept(next);
    }

    /** The image with its four split lines (drag them) and a stretched preview of the nine-patch. */
    private void drawSplitEditor(TextureRegion region, int[] split, JsonValue v,
            java.util.function.Consumer<JsonValue> set, String label) {
        int rw = region.getRegionWidth();
        int rh = region.getRegionHeight();
        float scale = Math.max(1f, Math.min(12f, ImGui.getFontSize() * 10f / Math.max(rw, rh)));
        float w = rw * scale;
        float h = rh * scale;
        float x = ImGui.getCursorScreenPosX();
        float y = ImGui.getCursorScreenPosY();
        int tex = region.getTexture().getTextureObjectHandle();
        ImGui.invisibleButton("##splitImage", w, h);
        boolean hovered = ImGui.isItemHovered();
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.addRectFilled(x, y, x + w, y + h, ImGui.colorConvertFloat4ToU32(0.2f, 0.2f, 0.2f, 1f));
        draw.addImage(tex, x, y, x + w, y + h, region.getU(), region.getV(), region.getU2(), region.getV2());
        float[] lines = {x + split[0] * scale, x + w - split[1] * scale, y + split[2] * scale, y + h - split[3] * scale};
        int color = ImGui.colorConvertFloat4ToU32(0.94f, 0.48f, 0.23f, 1f);
        draw.addLine(lines[0], y, lines[0], y + h, color, 1.5f);
        draw.addLine(lines[1], y, lines[1], y + h, color, 1.5f);
        draw.addLine(x, lines[2], x + w, lines[2], color, 1.5f);
        draw.addLine(x, lines[3], x + w, lines[3], color, 1.5f);
        float mx = ImGui.getMousePosX();
        float my = ImGui.getMousePosY();
        if (hovered && ImGui.isMouseClicked(0)) {
            float best = 6f;
            dragLine = -1;
            for (int i = 0; i < 4; i++) {
                float d = Math.abs((i < 2 ? mx : my) - lines[i]);
                if (d < best) {
                    best = d;
                    dragLine = i;
                }
            }
        }
        if (dragLine >= 0 && ImGui.isMouseDown(0)) {
            int[] next = split.clone();
            switch (dragLine) {
                case 0 -> next[0] = clamp(Math.round((mx - x) / scale), 0, rw - next[1]);
                case 1 -> next[1] = clamp(Math.round((x + w - mx) / scale), 0, rw - next[0]);
                case 2 -> next[2] = clamp(Math.round((my - y) / scale), 0, rh - next[3]);
                default -> next[3] = clamp(Math.round((y + h - my) / scale), 0, rh - next[2]);
            }
            if (!java.util.Arrays.equals(next, split)) {
                setSplit(v, set, next);
                change();
            }
        } else if (dragLine >= 0) {
            dragLine = -1;
            commit(label + " split");
        }
        // the patch stretched to three times its size: the corners keep their size
        float sw = Math.max(w * 2f, ImGui.getFontSize() * 12f);
        float sh = Math.max(h * 1.5f, ImGui.getFontSize() * 5f);
        float px = ImGui.getCursorScreenPosX();
        float py = ImGui.getCursorScreenPosY();
        ImGui.dummy(sw, sh);
        float[] xs = {0f, split[0] * scale, sw - split[1] * scale, sw};
        float[] ys = {0f, split[2] * scale, sh - split[3] * scale, sh};
        float[] us = {region.getU(), u(region, split[0]), u(region, rw - split[1]), region.getU2()};
        float[] vs = {region.getV(), v(region, split[2]), v(region, rh - split[3]), region.getV2()};
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (xs[i + 1] > xs[i] && ys[j + 1] > ys[j]) {
                    draw.addImage(tex, px + xs[i], py + ys[j], px + xs[i + 1], py + ys[j + 1], us[i], vs[j],
                            us[i + 1], vs[j + 1]);
                }
            }
        }
    }

    private static float u(TextureRegion r, int pixel) {
        return r.getU() + (r.getU2() - r.getU()) * pixel / r.getRegionWidth();
    }

    private static float v(TextureRegion r, int pixel) {
        return r.getV() + (r.getV2() - r.getV()) * pixel / r.getRegionHeight();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(Math.max(lo, hi), v));
    }

    static JsonValue json(String text) {
        return new com.badlogic.gdx.utils.JsonReader().parse(text);
    }

    // ---- preview ----

    private PreviewSettings settings(Host host) {
        PreviewSettings s = host == null ? PreviewSettings.DEFAULT : host.settings();
        if (profileOverride != null) {
            s = new PreviewSettings(profileOverride, s.portrait(), s.language(), s.freeWidth(), s.freeHeight());
        }
        return s;
    }

    private void drawPreview(Host host) {
        PreviewSettings s = settings(host);
        UiScreen.Profile profile = UiScreen.profile(s.profile());
        ImGui.setNextItemWidth(ImGui.getFontSize() * 11f);
        if (ImGui.beginCombo("##profile", profile.label())) {
            for (UiScreen.Profile p : UiScreen.PROFILES) {
                if (ImGui.selectable(p.label(), p.id().equals(profile.id())) && host != null) {
                    host.settingsChanged(new PreviewSettings(p.id(), s.portrait(), s.language(), s.freeWidth(),
                            s.freeHeight()));
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("The screen the preview lays the UI out for");
        ImGui.sameLine();
        if (ImGui.checkbox("Portrait", s.portrait()) && host != null) {
            host.settingsChanged(new PreviewSettings(s.profile(), !s.portrait(), s.language(), s.freeWidth(),
                    s.freeHeight()));
        }
        if (profile.id().equals("free")) {
            ImGui.sameLine();
            int[] size = {s.freeWidth(), s.freeHeight()};
            ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
            if (ImGui.inputInt2("##free", size) && host != null) {
                host.settingsChanged(new PreviewSettings(s.profile(), s.portrait(), s.language(),
                        clamp(size[0], 64, 8192), clamp(size[1], 64, 8192)));
            }
        }
        ImGui.sameLine();
        List<String> languages = preview.languages();
        String language = s.language().isEmpty() || !languages.contains(s.language())
                ? languages.isEmpty() ? "" : languages.contains("en") ? "en" : languages.get(0)   // the engine default
                : s.language();
        ImGui.setNextItemWidth(ImGui.getFontSize() * 4f);
        ImGui.beginDisabled(languages.isEmpty());
        if (ImGui.beginCombo("##language", languages.isEmpty() ? "-" : language)) {
            for (String l : languages) {
                if (ImGui.selectable(l, l.equals(language)) && host != null) {
                    host.settingsChanged(new PreviewSettings(s.profile(), s.portrait(), l, s.freeWidth(),
                            s.freeHeight()));
                }
            }
            ImGui.endCombo();
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip(languages.isEmpty() ? "The game has no strings.<language> tables"
                : "The language of keyed text");
        ImGui.sameLine();
        if (ImGui.checkbox("Interact", interact)) {
            interact = !interact;
        }
        ImGui.setItemTooltip("Off: a click selects the widget. On: clicks go to the widgets and their events are "
                + "listed below.");

        int sw;
        int sh;
        if (profile.id().equals("free")) {
            sw = s.freeWidth();
            sh = s.freeHeight();
        } else if (profile.id().equals("fullscreen") && Gdx.graphics != null) {
            com.badlogic.gdx.Graphics.DisplayMode mode = Gdx.graphics.getDisplayMode();
            sw = mode.width;
            sh = mode.height;
        } else {
            sw = profile.width();
            sh = profile.height();
        }
        UiScreen.Profile shown = s.portrait() ? new UiScreen.Profile(profile.id(), profile.label(), sw, sh,
                profile.insetLeft(), profile.insetTop(), profile.insetRight(), profile.insetBottom()).portrait()
                : new UiScreen.Profile(profile.id(), profile.label(), sw, sh, profile.insetLeft(), profile.insetTop(),
                        profile.insetRight(), profile.insetBottom());
        List<String> runtime = preview.show(layoutId(), history.current(), shown, shown.width(), shown.height(),
                language, selected);
        findings = UiLayoutValidation.check(runtime, doc, preview.keys());
        UiScreen.Area area = preview.area();
        if (area != null) {
            ImGui.textDisabled(String.format(Locale.ROOT, "%d x %d px, UI %.0f x %.0f units (x%.2f)%s", shown.width(),
                    shown.height(), area.width(), area.height(), area.scale(), preview.zoom() > 0f ? "" : ", fit"));
        }
        if (preview.assetsProblem() != null) {
            Theme.warning(preview.assetsProblem());
        }
        List<String> events = preview.events();
        int bottomLines = Math.min(6, findings.size()) + (interact ? Math.min(4, events.size()) + 1 : 0);
        float w = Math.max(1f, ImGui.getContentRegionAvailX());
        float h = Math.max(1f, ImGui.getContentRegionAvailY() - bottomLines * ImGui.getTextLineHeightWithSpacing()
                - ImGui.getTextLineHeightWithSpacing());
        String clicked = preview.draw(w, h, selected, interact, Gdx.graphics == null ? 0f
                : Gdx.graphics.getDeltaTime());
        if (clicked != null && doc.exists(clicked)) {
            selected = clicked;
        }
        ImGui.textDisabled(interact ? "Clicks go to the widgets; the fullscreen action switches a stand-in."
                : "Click a widget to select it. Ctrl+wheel zooms, right double-click fits.");
        if (interact) {
            ImGui.text("Events");
            ImGui.sameLine();
            if (ImGui.smallButton("Clear")) {
                preview.clearEvents();
            }
            for (int i = 0; i < Math.min(4, events.size()); i++) {
                ImGui.textDisabled(events.get(i));
            }
        }
        for (int i = 0; i < Math.min(6, findings.size()); i++) {
            UiLayoutValidation.Finding f = findings.get(i);
            String line = (f.path().isEmpty() ? "" : f.path() + ": ") + f.message();
            if (f.error()) {
                Theme.error(line);
            } else {
                Theme.warning(line);
            }
            if (ImGui.isItemClicked()) {
                String w2 = f.widgetPath(doc);
                if (!w2.isEmpty()) {
                    selected = w2;
                }
            }
        }
        if (findings.size() > 6) {
            ImGui.textDisabled("... " + (findings.size() - 6) + " more in Problems");
        }
    }

    /** The findings shown now (tests). */
    List<UiLayoutValidation.Finding> findings() {
        return findings;
    }

    /** Selects a widget (tests and the screenshot run). */
    void select(String path) {
        if (doc != null && doc.exists(path)) {
            selected = path;
        }
    }

    /** The game's string keys per language as the preview read them (tests). */
    Map<String, Set<String>> keys() {
        return preview.keys();
    }

    @Override
    public void dispose() {
        preview.dispose();
    }
}
