package dev.ember2d.ui;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.PublicApi;
import dev.ember2d.event.EventBus;
import dev.ember2d.i18n.Strings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Builds UI layouts from {@code *.ui.json} data (F-062, ADR-028) for one scene's {@link Ui}. A layout is checked in
 * full first: every problem is reported together in a {@link UiLayoutException}, and nothing is built from a layout
 * with problems. The widget set is fixed (Table, Stack, Container, ScrollPane, Menu, Tabs, Label, TextButton,
 * ImageButton, Image, ProgressBar, Slider, CheckBox); types are mapped by name, with no reflection.
 *
 * <pre>{@code
 * UiLayouts layouts = new UiLayouts(context.assets(), ui(), context.strings(), context.events());
 * UiLayout menu = layouts.load("ui.main_menu");
 * ui().root().add(menu.root()).grow();
 * context.events().on(UiLayoutEvent.class, e -> { if (e.is("ui.main_menu", "play")) start(); });
 * }</pre>
 *
 * <p>Skins: a layout's {@code "skin"} is a manifest {@code skin} ID, {@code {"pixel": "<font id>"}} for
 * {@link UiSkins#pixel} with that font (built once per font and disposed with the UI), or absent for the UI's skin.
 */
@PublicApi
public final class UiLayouts {

    /** The layout format version this build reads. */
    public static final int FORMAT_VERSION = 1;

    private final Assets assets;
    private final Ui ui;
    private final Strings strings;
    private final EventBus events;
    private final Map<Integer, UnaryOperator<JsonValue>> migrations = new HashMap<>();
    private final Map<String, UiToggle> toggles = new HashMap<>();
    private final Map<String, Skin> pixelSkins = new HashMap<>();
    private int version = FORMAT_VERSION;
    private Consumer<UiLayoutEvent> listener;

    /**
     * @param strings resolves {@code {"key": ...}} text; may be null (the key is shown)
     * @param events receives {@link UiLayoutEvent}; may be null (see {@link #listen})
     */
    public UiLayouts(Assets assets, Ui ui, Strings strings, EventBus events) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.ui = Objects.requireNonNull(ui, "ui");
        this.strings = strings;
        this.events = events;
        toggles.put("fullscreen", UiToggle.fullscreen());
    }

    /** The newest layout version the game reads (default {@link #FORMAT_VERSION}); older files are migrated. */
    public void setVersion(int version) {
        if (version < 1) {
            throw new IllegalArgumentException("version must be at least 1: " + version);
        }
        this.version = version;
    }

    /** A step from {@code fromVersion} to {@code fromVersion + 1}, applied to a copy of the file. */
    public void addMigration(int fromVersion, UnaryOperator<JsonValue> migration) {
        migrations.put(fromVersion, Objects.requireNonNull(migration, "migration"));
    }

    /**
     * A setting a {@code CheckBox} drives with {@code "action": name}. {@code fullscreen} is built in (desktop, not
     * saved); {@code DisplaySettings.attach} in {@code ember.app} replaces it with one that is saved.
     */
    public void addToggle(String name, UiToggle toggle) {
        toggles.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(toggle, "toggle"));
    }

    /** Also sends every {@link UiLayoutEvent} to {@code listener} (the editor's preview log; tests). */
    public void listen(Consumer<UiLayoutEvent> listener) {
        this.listener = listener;
    }

    /**
     * Builds the layout with manifest ID {@code layoutId}; each call builds new actors.
     *
     * @throws UiLayoutException listing every problem
     */
    public UiLayout load(String layoutId) {
        return build(layoutId, assets.get(layoutId, JsonValue.class));
    }

    /** Every problem of the layout with manifest ID {@code layoutId}; empty when it builds. */
    public List<String> check(String layoutId) {
        return check(layoutId, assets.get(layoutId, JsonValue.class));
    }

    /**
     * Builds a layout from its parsed file ({@code layoutId} names it in problems and events).
     *
     * @throws UiLayoutException listing every problem
     */
    public UiLayout build(String layoutId, JsonValue file) {
        List<String> problems = new ArrayList<>();
        JsonValue migrated = migrate(layoutId, file, problems);
        if (problems.isEmpty()) {
            new UiLayoutReader.Check(this, layoutId, migrated, problems).run();
        }
        if (!problems.isEmpty()) {
            throw new UiLayoutException(layoutId, problems);
        }
        return new UiLayoutReader.Build(this, layoutId, migrated).run();
    }

    /** Every problem of a parsed layout file; empty when it builds. */
    public List<String> check(String layoutId, JsonValue file) {
        List<String> problems = new ArrayList<>();
        JsonValue migrated = migrate(layoutId, file, problems);
        if (problems.isEmpty()) {
            new UiLayoutReader.Check(this, layoutId, migrated, problems).run();
        }
        return problems;
    }

    // ---- for the reader ----

    Assets assets() {
        return assets;
    }

    Ui ui() {
        return ui;
    }

    Strings strings() {
        return strings;
    }

    UiToggle toggle(String name) {
        return toggles.get(name);
    }

    /** The pixel skin for a font, built once and disposed with the UI. */
    Skin pixelSkin(String fontId) {
        return pixelSkins.computeIfAbsent(fontId, id -> {
            Skin skin = UiSkins.pixel(assets.get(id, BitmapFont.class));
            ui.disposeWithUi(skin);
            return skin;
        });
    }

    void publish(String layoutId, String event, String widget, float value) {
        if (event == null || event.isEmpty()) {
            return;
        }
        UiLayoutEvent e = new UiLayoutEvent(layoutId, event, widget == null ? "" : widget, value);
        if (events != null) {
            events.publish(e);
        }
        if (listener != null) {
            listener.accept(e);
        }
    }

    private JsonValue migrate(String layoutId, JsonValue file, List<String> problems) {
        if (file == null || !file.isObject()) {
            problems.add(UiLayoutReader.problem(layoutId, "", "the file is not a JSON object"));
            return file;
        }
        JsonValue v = file.get("version");
        if (v == null || !v.isNumber() || v.asDouble() != Math.rint(v.asDouble()) || v.asInt() < 1) {
            problems.add(UiLayoutReader.problem(layoutId, "version", "needs a whole number of at least 1"));
            return file;
        }
        int from = v.asInt();
        if (from > version) {
            problems.add(UiLayoutReader.problem(layoutId, "version", "version " + from
                    + " is newer than this game reads (" + version + ")"));
            return file;
        }
        if (from == version) {
            return file;
        }
        JsonValue copy = new JsonReader().parse(file.toJson(JsonWriter.OutputType.json));
        for (int step = from; step < version; step++) {
            UnaryOperator<JsonValue> migration = migrations.get(step);
            if (migration == null) {
                problems.add(UiLayoutReader.problem(layoutId, "version", "no migration from version " + step));
                return file;
            }
            copy = migration.apply(copy);
        }
        return copy;
    }
}
