package dev.ember2d.editor.particles;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.GradientColorValue;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.IndependentScaledNumericValue;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.ParticleValue;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.RangedNumericValue;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.ScaledNumericValue;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.SpawnShapeValue;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.Log;
import dev.ember2d.editor.ui.Icons;
import dev.ember2d.editor.ui.Theme;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiFocusedFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A Particle tab (F-061): one libGDX {@code .p} file. An emitter list (add, duplicate, rename, remove, reorder, hide
 * or solo in the preview), every stored value grouped as the file groups them, with curve and tint gradient editors,
 * the emitter's images, a live preview at the game's scale, the tab's checks, and undo, redo and save as the other
 * tabs. Built-in demos can be edited but never saved. The file is polled every half second; a change on disk is
 * read again when the tab has no edits.
 */
public final class ParticlePanel implements Disposable {

    /** What the tab needs from the editor. */
    public interface Host {
        /** The game's assets folder (for Copy image here…). */
        Path assetsDir();

        /** The effect's manifest ID ({@code fx.<name>}). */
        String effectIdFor(Path file);

        /** The game's pixels per world unit. */
        float pixelsPerUnit();

        /** The game's view size in world units. */
        float viewWidth();

        float viewHeight();

        /** The file was saved (the Scene View and the Asset Preview read it again). */
        void saved(Path file);
    }

    private static final Log LOG = Log.get("editor.particles");
    static final float POLL_SECONDS = 0.5f;
    private static final String[] SHAPES = {"point", "line", "square", "ellipse"};
    private static final String[] SIDES = {"both", "top", "bottom"};
    private static final String[] SPRITE_MODES = {"single", "random", "animated"};

    private final Path file;
    private final String demoReason;
    private final ParticlePreview preview = new ParticlePreview();
    private ParticleHistory history;
    private ParticleDocument doc;
    private String loadError;
    private String status;
    private boolean focused;
    private int selected;
    private final Set<Integer> hidden = new HashSet<>();
    private int solo = -1;
    private final ImString renameInput = new ImString(64);
    private int renameIndex = -1;   // the emitter whose name is in the field
    private String copyFilter = "";
    private int dragPoint = -1;
    private String dragKey;
    private int gradientStop;
    private float pollTimer;
    private long fileStamp = -1;
    private long imageStamp = -1;
    private List<ParticleValidation.Finding> findings = List.of();
    private String findingsFor;

    private ParticlePanel(Path file, String demoReason) {
        this.file = file.toAbsolutePath().normalize();
        this.demoReason = demoReason;
    }

    /**
     * Opens a {@code .p} file. {@code demoReason} (a built-in demo) lets values move but never saves; a file libGDX
     * cannot read opens with the reason and nothing to edit.
     */
    public static ParticlePanel open(Path file, String demoReason) {
        ParticlePanel panel = new ParticlePanel(file, demoReason);
        panel.load();
        return panel;
    }

    private void load() {
        try {
            doc = ParticleDocument.load(file);
            String text = doc.saveText();
            if (history == null) {
                history = new ParticleHistory(text);
            } else {
                history.reset(text);
            }
            loadError = null;
            fileStamp = modified(file);
            imageStamp = imagesStamp();   // the preview loads these images; only later changes reload them
            selected = Math.min(selected, Math.max(0, doc.size() - 1));
            hidden.clear();
            solo = -1;
        } catch (IOException | RuntimeException e) {
            loadError = e.getMessage();
            doc = null;
            history = null;
            LOG.warn("Particle effect " + file + " could not be read: " + loadError);
        }
    }

    // ---- state ----

    public Path file() {
        return file;
    }

    public String title() {
        return file.getFileName().toString();
    }

    /** Whether there are edits that can be saved (never for a built-in demo). */
    public boolean dirty() {
        return demoReason == null && edited();
    }

    /** Whether the values differ from the file, saved or not. */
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

    /** The document being edited, or null when the file cannot be read. */
    public ParticleDocument document() {
        return doc;
    }

    public ParticlePreview preview() {
        return preview;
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
            doc = ParticleDocument.parse(history.current(), title());
            selected = Math.min(selected, Math.max(0, doc.size() - 1));
            renameIndex = -1;
        } catch (IOException e) {
            LOG.warn("Undo could not read the effect text: " + e.getMessage(), e);
        }
    }

    /** A change shown now; {@link #commit} makes it one undo step. */
    void change() {
        history.change(doc.saveText());
    }

    void commit(String label) {
        history.commit(label);
    }

    /** A change that is one undo step at once (buttons, check boxes, combos). */
    void record(String label) {
        history.record(doc.saveText(), label);
    }

    /** Problems for the Problems panel while the tab is open. */
    public List<String> problems() {
        String name = title();
        List<String> out = new ArrayList<>();
        if (loadError != null) {
            out.add("Particle effect " + name + ": " + loadError);
            return out;
        }
        for (ParticleValidation.Finding f : findings()) {
            out.add(f.text(name));
        }
        return out;
    }

    /** The checks, run again when the text changes. */
    List<ParticleValidation.Finding> findings() {
        if (doc == null) {
            return List.of();
        }
        String text = history.current();
        if (!text.equals(findingsFor)) {
            float heightPixels = lastHost == null ? 0f : lastHost.viewHeight() * lastHost.pixelsPerUnit();
            findings = ParticleValidation.check(doc, file.getParent(), heightPixels);
            findingsFor = text;
        }
        return findings;
    }

    private Host lastHost;

    /** Saves the file; returns null on success, otherwise the problem. */
    public String save(Host host) {
        if (readOnly()) {
            return "The effect could not be read; it is not saved";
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
            LOG.info("Saved particle effect " + file);
            if (host != null) {
                host.saved(file);
            }
            return null;
        } catch (IOException | RuntimeException e) {
            status = "Not saved: " + e.getMessage();
            LOG.warn("Particle effect " + file + ": " + status, e);
            return status;
        }
    }

    /** Ctrl+S and the Save button. */
    public void requestSave(Host host) {
        if (dirty()) {
            save(host);
        }
    }

    // ---- file watching ----

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException | RuntimeException e) {
            return -1L;
        }
    }

    private long imagesStamp() {
        long sum = 0L;
        if (doc != null) {
            for (String image : doc.imageNames()) {
                sum = sum * 31 + modified(file.getParent().resolve(image));
            }
        }
        return sum;
    }

    /** Reads the file again when it changed on disk and the tab has no edits; reloads changed images. */
    void poll(float delta) {
        pollTimer += delta;
        if (pollTimer < POLL_SECONDS) {
            return;
        }
        pollTimer = 0f;
        long stamp = modified(file);
        if (stamp != fileStamp && (history == null || !history.dirty())) {
            LOG.info("Particle effect changed on disk, reading it again: " + file);
            load();
        }
        long images = imagesStamp();
        if (images != imageStamp) {
            imageStamp = images;
            preview.reloadImages();
        }
    }

    // ---- drawing ----

    public void draw(Host host) {
        lastHost = host;
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        poll(Gdx.graphics == null ? 0f : Gdx.graphics.getDeltaTime());
        if (loadError != null) {
            Theme.error("This effect could not be read: " + loadError);
            ImGui.textDisabled("Fix the file (or open it in a text editor) and it is read again.");
            return;
        }
        drawToolbar(host);
        if (ImGui.beginTable("##particleLayout", 2, ImGuiTableFlags.Resizable | ImGuiTableFlags.BordersInnerV)) {
            ImGui.tableSetupColumn("Values", imgui.flag.ImGuiTableColumnFlags.WidthFixed,
                    ImGui.getFontSize() * 26f);
            ImGui.tableSetupColumn("Preview", imgui.flag.ImGuiTableColumnFlags.WidthStretch);
            ImGui.tableNextColumn();
            if (ImGui.beginChild("##particleValues", 0f, 0f, false)) {
                drawEmitterList();
                if (doc.size() > 0) {
                    ImGui.separator();
                    drawEmitter(doc.emitter(selected));
                }
            }
            ImGui.endChild();
            ImGui.tableNextColumn();
            drawPreview(host);
            ImGui.endTable();
        }
    }

    private void drawToolbar(Host host) {
        String id = host == null ? null : host.effectIdFor(file);
        ImGui.textDisabled((id == null ? "" : id + "   ") + doc.size() + (doc.size() == 1 ? " emitter" : " emitters"));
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
    }

    // ---- emitter list ----

    private void drawEmitterList() {
        ImGui.text("Emitters");
        for (int i = 0; i < doc.size(); i++) {
            ImGui.pushID(i);
            boolean shown = solo < 0 ? !hidden.contains(i) : solo == i;
            if (ImGui.checkbox("##shown", shown)) {
                if (solo >= 0) {
                    solo = -1;
                }
                if (shown) {
                    hidden.add(i);
                } else {
                    hidden.remove(i);
                }
            }
            ImGui.setItemTooltip("Shown in the preview (not saved)");
            ImGui.sameLine();
            if (ImGui.selectable(doc.emitter(i).getName(), i == selected)) {
                selected = i;
            }
            if (ImGui.beginPopupContextItem("##emitterMenu")) {
                if (ImGui.menuItem(solo == i ? "Show All" : "Solo")) {
                    solo = solo == i ? -1 : i;
                }
                ImGui.endPopup();
            }
            ImGui.popID();
        }
        if (doc.size() == 0) {
            ImGui.textDisabled("No emitters. Add one.");
        }
        if (ImGui.smallButton(Icons.label(Icons.ADD, "Add"))) {
            String image = doc.imageNames().isEmpty() ? firstImageInFolder() : doc.imageNames().get(0);
            selected = doc.addEmitter("emitter", image);
            structureChanged("Add emitter");
        }
        ImGui.sameLine();
        ImGui.beginDisabled(doc.size() == 0);
        if (ImGui.smallButton("Duplicate")) {
            selected = doc.duplicate(selected);
            structureChanged("Duplicate emitter");
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Up") && selected > 0) {
            doc.move(selected, selected - 1);
            selected--;
            structureChanged("Move emitter");
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Down") && selected < doc.size() - 1) {
            doc.move(selected, selected + 1);
            selected++;
            structureChanged("Move emitter");
        }
        ImGui.sameLine();
        if (ImGui.smallButton(Icons.label(Icons.DELETE, "Remove"))) {
            doc.remove(selected);
            selected = Math.max(0, Math.min(selected, doc.size() - 1));
            structureChanged("Remove emitter");
        }
        ImGui.endDisabled();
    }

    private void structureChanged(String label) {
        hidden.clear();
        solo = -1;
        renameIndex = -1;
        record(label);
    }

    private String firstImageInFolder() {
        List<String> images = imagesInFolder();
        return images.isEmpty() ? null : images.get(0);
    }

    /** PNG files in the {@code .p} file's folder, where the runtime loads images (decision 7A). */
    List<String> imagesInFolder() {
        try (Stream<Path> list = Files.list(file.getParent())) {
            return list.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .map(p -> p.getFileName().toString())
                    .filter(n -> n.toLowerCase(Locale.ROOT).endsWith(".png")).sorted().toList();
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    // ---- one emitter ----

    private void drawEmitter(ParticleEmitter e) {
        if (renameIndex != selected) {
            renameInput.set(e.getName());
            renameIndex = selected;
        }
        ImGui.setNextItemWidth(ImGui.getFontSize() * 12f);
        ImGui.inputText("Name", renameInput);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            doc.rename(selected, renameInput.get());
            renameInput.set(doc.emitter(selected).getName());
            record("Rename emitter");
        }
        for (String group : ParticleValues.GROUPS) {
            if (!ImGui.collapsingHeader(group + "###group" + group, group.equals(ParticleValues.EMISSION)
                    ? imgui.flag.ImGuiTreeNodeFlags.DefaultOpen : 0)) {
                continue;
            }
            if (group.equals(ParticleValues.EMISSION)) {
                drawCount(e);
            }
            for (ParticleValues.Row row : ParticleValues.rows()) {
                if (row.group().equals(group)) {
                    ImGui.pushID(row.label());
                    drawRow(row, e);
                    ImGui.popID();
                }
            }
        }
        if (ImGui.collapsingHeader("Options###groupOptions")) {
            for (ParticleValues.Option option : ParticleValues.options()) {
                boolean on = option.get().test(e);
                if (ImGui.checkbox(option.label(), on)) {
                    option.set().accept(e, !on);
                    record(option.label());
                }
                ImGui.setItemTooltip(option.tooltip());
            }
            ImInt mode = new ImInt(e.getSpriteMode().ordinal());
            ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
            if (ImGui.combo("Sprite Mode", mode, SPRITE_MODES)) {
                e.setSpriteMode(ParticleEmitter.SpriteMode.values()[mode.get()]);
                record("Sprite Mode");
            }
            ImGui.setItemTooltip("With several images: one per effect (single), one per particle (random), "
                    + "or played over the particle's life (animated)");
        }
        if (ImGui.collapsingHeader("Images###groupImages", imgui.flag.ImGuiTreeNodeFlags.DefaultOpen)) {
            drawImages(e);
        }
    }

    private void drawCount(ParticleEmitter e) {
        int[] count = {e.getMinParticleCount(), e.getMaxParticleCount()};
        ImGui.setNextItemWidth(ImGui.getFontSize() * 10f);
        if (ImGui.dragInt2("Count min/max", count, 1f, 0, 100000)) {
            e.setMinParticleCount(Math.max(0, Math.min(count[0], count[1])));
            e.setMaxParticleCount(Math.max(0, count[1]));
            change();
        }
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit("Count");
        }
        ImGui.setItemTooltip("Particles started at once, and the most alive at a time");
    }

    private void drawRow(ParticleValues.Row row, ParticleEmitter e) {
        ParticleValue value = row.value().apply(e);
        String unit = row.unit().isEmpty() ? "" : " (" + row.unit() + ")";
        if (!value.isAlwaysActive()) {
            if (ImGui.checkbox("##active", value.isActive())) {
                value.setActive(!value.isActive());
                record(row.label() + " on/off");
            }
            ImGui.setItemTooltip("Whether the effect uses this value");
            ImGui.sameLine();
        }
        ImGui.text(row.label() + unit);
        if (!value.isActive()) {
            return;
        }
        ImGui.indent();
        switch (row.kind()) {
            case RANGED -> drawRanged(row.label(), (RangedNumericValue) value);
            case SCALED, INDEPENDENT_SCALED -> drawScaled(row.label(), (ScaledNumericValue) value);
            case GRADIENT -> drawGradient((GradientColorValue) value);
            case SPAWN_SHAPE -> drawShape((SpawnShapeValue) value);
        }
        ImGui.unindent();
    }

    private void drawRanged(String label, RangedNumericValue v) {
        float[] low = {v.getLowMin(), v.getLowMax()};
        ImGui.setNextItemWidth(ImGui.getFontSize() * 12f);
        if (ImGui.dragFloat2("min / max##low", low, 1f)) {
            v.setLow(low[0], low[1]);
            change();
        }
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit(label);
        }
    }

    private void drawScaled(String label, ScaledNumericValue v) {
        float[] high = {v.getHighMin(), v.getHighMax()};
        ImGui.setNextItemWidth(ImGui.getFontSize() * 12f);
        if (ImGui.dragFloat2("High min / max##high", high, 1f)) {
            v.setHigh(high[0], high[1]);
            change();
        }
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit(label);
        }
        float[] low = {v.getLowMin(), v.getLowMax()};
        ImGui.setNextItemWidth(ImGui.getFontSize() * 12f);
        if (ImGui.dragFloat2("Low min / max##low", low, 1f)) {
            v.setLow(low[0], low[1]);
            change();
        }
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit(label);
        }
        if (ImGui.checkbox("Relative", v.isRelative())) {
            v.setRelative(!v.isRelative());
            record(label + " relative");
        }
        ImGui.setItemTooltip("Off: the curve goes from Low to High. On: Low plus High times the curve.");
        if (v instanceof IndependentScaledNumericValue i) {
            ImGui.sameLine();
            if (ImGui.checkbox("Independent", i.isIndependent())) {
                i.setIndependent(!i.isIndependent());
                record(label + " independent");
            }
            ImGui.setItemTooltip("Each particle picks its own value");
        }
        drawCurve(label, v);
    }

    /** The curve over the particle's life (or the emitter's duration): drag points, double-click to add, right-click
     * to remove. */
    private void drawCurve(String label, ScaledNumericValue v) {
        CurveEdit.Curve curve = new CurveEdit.Curve(v.getTimeline(), v.getScaling());
        float w = Math.max(80f, ImGui.getContentRegionAvailX() - 4f);
        float h = ImGui.getFontSize() * 4f;
        float left = ImGui.getCursorScreenPosX();
        float top = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##curve", w, h);
        boolean hovered = ImGui.isItemHovered();
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.addRectFilled(left, top, left + w, top + h, ImGui.colorConvertFloat4ToU32(0f, 0f, 0f, 0.25f));
        int line = Theme.u32(Theme.palette().accent(), 1f);
        float mx = ImGui.getMousePosX();
        float my = ImGui.getMousePosY();
        int near = -1;
        for (int i = 0; i < curve.size(); i++) {
            float px = left + curve.timeline()[i] * w;
            float py = top + (1f - curve.values()[i]) * h;
            if (Math.abs(mx - px) < 6f && Math.abs(my - py) < 6f) {
                near = i;
            }
            if (i + 1 < curve.size()) {
                draw.addLine(px, py, left + curve.timeline()[i + 1] * w, top + (1f - curve.values()[i + 1]) * h,
                        line, 1.5f);
            } else {
                draw.addLine(px, py, left + w, py, line, 1.5f);
            }
            draw.addCircleFilled(px, py, 4f, i == near ? ImGui.colorConvertFloat4ToU32(1f, 1f, 1f, 1f) : line);
        }
        String key = label + "@" + System.identityHashCode(v);
        float t = CurveEdit.clamp((mx - left) / w);
        float value = CurveEdit.clamp(1f - (my - top) / h);
        if (hovered && ImGui.isMouseClicked(0) && near >= 0) {
            dragKey = key;
            dragPoint = near;
        }
        if (key.equals(dragKey) && dragPoint >= 0) {
            if (ImGui.isMouseDown(0)) {
                apply(v, CurveEdit.move(curve, dragPoint, t, value));
                change();
            } else {
                dragKey = null;
                dragPoint = -1;
                commit(label + " curve");
            }
        } else if (hovered && ImGui.isMouseDoubleClicked(0) && near < 0) {
            apply(v, CurveEdit.add(curve, t, value));
            record(label + " curve point");
        } else if (hovered && ImGui.isMouseClicked(1) && near > 0) {
            apply(v, CurveEdit.remove(curve, near));
            record(label + " curve point");
        }
        if (hovered) {
            ImGui.setTooltip(String.format(Locale.ROOT, "%.0f%% of life: %.2f   (double-click adds a point, "
                    + "right-click removes one)", t * 100f, CurveEdit.valueAt(curve, t)));
        }
    }

    private static void apply(ScaledNumericValue v, CurveEdit.Curve c) {
        v.setTimeline(c.timeline());
        v.setScaling(c.values());
    }

    /** The tint gradient: stops on a bar; drag to move, double-click to add, right-click to remove. */
    private void drawGradient(GradientColorValue v) {
        GradientEdit.Gradient g = new GradientEdit.Gradient(v.getTimeline(), v.getColors());
        float w = Math.max(80f, ImGui.getContentRegionAvailX() - 4f);
        float h = ImGui.getFontSize() * 1.4f;
        float left = ImGui.getCursorScreenPosX();
        float top = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##gradient", w, h + 8f);
        boolean hovered = ImGui.isItemHovered();
        ImDrawList draw = ImGui.getWindowDrawList();
        int steps = 32;
        for (int s = 0; s < steps; s++) {
            float t0 = s / (float) steps;
            float t1 = (s + 1) / (float) steps;
            float[] c0 = GradientEdit.colorAt(g, t0);
            float[] c1 = GradientEdit.colorAt(g, t1);
            int a = ImGui.colorConvertFloat4ToU32(c0[0], c0[1], c0[2], 1f);
            int b = ImGui.colorConvertFloat4ToU32(c1[0], c1[1], c1[2], 1f);
            draw.addRectFilledMultiColor(left + t0 * w, top, left + t1 * w, top + h, a, b, b, a);
        }
        gradientStop = Math.min(gradientStop, g.size() - 1);
        float mx = ImGui.getMousePosX();
        int near = -1;
        for (int i = 0; i < g.size(); i++) {
            float px = left + g.timeline()[i] * w;
            if (Math.abs(mx - px) < 6f) {
                near = i;
            }
            int edge = i == gradientStop ? ImGui.colorConvertFloat4ToU32(1f, 1f, 1f, 1f)
                    : ImGui.colorConvertFloat4ToU32(0.5f, 0.5f, 0.5f, 1f);
            draw.addTriangleFilled(px, top + h, px - 5f, top + h + 8f, px + 5f, top + h + 8f, edge);
        }
        String key = "tint@" + System.identityHashCode(v);
        float t = CurveEdit.clamp((mx - left) / w);
        if (hovered && ImGui.isMouseClicked(0) && near >= 0) {
            gradientStop = near;
            dragKey = key;
            dragPoint = near;
        }
        if (key.equals(dragKey) && dragPoint >= 0) {
            if (ImGui.isMouseDown(0)) {
                GradientEdit.Gradient moved = GradientEdit.move(g, dragPoint, t);
                v.setTimeline(moved.timeline());
                change();
            } else {
                dragKey = null;
                dragPoint = -1;
                commit("Tint stop");
            }
        } else if (hovered && ImGui.isMouseDoubleClicked(0) && near < 0) {
            GradientEdit.Gradient added = GradientEdit.add(g, t);
            v.setTimeline(added.timeline());
            v.setColors(added.rgb());
            record("Tint stop");
        } else if (hovered && ImGui.isMouseClicked(1) && near > 0) {
            GradientEdit.Gradient removed = GradientEdit.remove(g, near);
            v.setTimeline(removed.timeline());
            v.setColors(removed.rgb());
            gradientStop = Math.min(gradientStop, removed.size() - 1);
            record("Tint stop");
        }
        g = new GradientEdit.Gradient(v.getTimeline(), v.getColors());
        float[] color = g.color(gradientStop);
        ImGui.setNextItemWidth(ImGui.getFontSize() * 12f);
        if (ImGui.colorEdit3("Stop " + (gradientStop + 1) + " of " + g.size(), color)) {
            GradientEdit.Gradient re = GradientEdit.recolor(g, gradientStop, color[0], color[1], color[2]);
            v.setColors(re.rgb());
            change();
        }
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit("Tint colour");
        }
        if (hovered) {
            ImGui.setTooltip("Click a stop to pick it; drag to move; double-click adds one; right-click removes one");
        }
    }

    private void drawShape(SpawnShapeValue v) {
        ImInt shape = new ImInt(v.getShape().ordinal());
        ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
        if (ImGui.combo("Shape", shape, SHAPES)) {
            v.setShape(ParticleEmitter.SpawnShape.values()[shape.get()]);
            record("Spawn Shape");
        }
        if (v.getShape() == ParticleEmitter.SpawnShape.ellipse) {
            if (ImGui.checkbox("Edges only", v.isEdges())) {
                v.setEdges(!v.isEdges());
                record("Spawn edges");
            }
            ImInt side = new ImInt(v.getSide().ordinal());
            ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
            if (ImGui.combo("Side", side, SIDES)) {
                v.setSide(ParticleEmitter.SpawnEllipseSide.values()[side.get()]);
                record("Spawn side");
            }
        }
    }

    private void drawImages(ParticleEmitter e) {
        Array<String> paths = e.getImagePaths();
        for (int i = 0; i < paths.size; i++) {
            ImGui.pushID("image" + i);
            String name = ParticleDocument.imageName(paths.get(i));
            boolean missing = !Files.isRegularFile(file.getParent().resolve(name), LinkOption.NOFOLLOW_LINKS);
            if (ImGui.smallButton(Icons.label(Icons.DELETE, ""))) {
                Array<String> next = new Array<>(paths);
                next.removeIndex(i);
                e.setImagePaths(next);
                record("Remove image");
                ImGui.popID();
                return;
            }
            ImGui.sameLine();
            if (missing) {
                Theme.error(name + " (missing)");
            } else {
                ImGui.text(name);
            }
            ImGui.popID();
        }
        if (ImGui.beginCombo("##addImage", "Add image", 0)) {
            for (String image : imagesInFolder()) {
                if (ImGui.selectable(image)) {
                    Array<String> next = new Array<>(paths);
                    next.add(image);
                    e.setImagePaths(next);
                    record("Add image");
                }
            }
            if (imagesInFolder().isEmpty()) {
                ImGui.textDisabled("No PNG files beside the effect.");
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("Images in " + file.getParent().getFileName() + "/, where the game loads them");
        ImGui.sameLine();
        ImGui.beginDisabled(demoReason != null);
        if (ImGui.smallButton("Copy image here...")) {
            ImGui.openPopup("##copyImage");
            copyFilter = "";
        }
        ImGui.endDisabled();
        if (demoReason != null) {
            ImGui.setItemTooltip("Built-in demos are never changed.");
        }
        if (ImGui.beginPopup("##copyImage")) {
            drawCopyImage(e);
            ImGui.endPopup();
        }
    }

    private void drawCopyImage(ParticleEmitter e) {
        Path assets = lastHost == null ? null : lastHost.assetsDir();
        if (assets == null) {
            ImGui.textDisabled("No game open.");
            return;
        }
        ImString filter = new ImString(copyFilter, 64);
        ImGui.setNextItemWidth(ImGui.getFontSize() * 14f);
        if (ImGui.inputTextWithHint("##filter", "filter", filter)) {
            copyFilter = filter.get();
        }
        List<Path> pngs = pngsIn(assets);
        int shown = 0;
        for (Path png : pngs) {
            String rel = assets.relativize(png).toString().replace('\\', '/');
            if (png.getParent().equals(file.getParent()) || !rel.toLowerCase(Locale.ROOT)
                    .contains(copyFilter.toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (++shown > 200) {
                break;
            }
            if (ImGui.selectable(rel)) {
                String problem = copyImage(png);
                if (problem == null) {
                    Array<String> next = new Array<>(e.getImagePaths());
                    next.add(png.getFileName().toString());
                    e.setImagePaths(next);
                    record("Copy image");
                    status = "Copied " + rel + " beside the effect";
                } else {
                    status = problem;
                }
                ImGui.closeCurrentPopup();
            }
        }
        if (shown == 0) {
            ImGui.textDisabled("No other PNG files in the game's assets.");
        }
    }

    /** Copies a PNG into the effect's folder; an identical file there is kept. Returns the problem, or null. */
    String copyImage(Path png) {
        if (demoReason != null) {
            return demoReason;
        }
        Path target = file.getParent().resolve(png.getFileName().toString());
        try {
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                if (java.util.Arrays.equals(Files.readAllBytes(target), Files.readAllBytes(png))) {
                    return null;
                }
                return target.getFileName() + " already exists beside the effect and is a different image.";
            }
            Files.copy(png, target);
            LOG.info("Copied particle image " + png + " to " + target);
            return null;
        } catch (IOException | RuntimeException ex) {
            return "Not copied: " + ex.getMessage();
        }
    }

    private static List<Path> pngsIn(Path assets) {
        try (Stream<Path> walk = Files.walk(assets, 6)) {
            return walk.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png"))
                    .sorted().toList();
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    // ---- preview ----

    private void drawPreview(Host host) {
        if (host != null) {
            preview.setGame(host.pixelsPerUnit(), host.viewWidth(), host.viewHeight());
        }
        if (ImGui.smallButton("Restart")) {
            preview.restart();
        }
        ImGui.sameLine();
        if (ImGui.checkbox("Pause", preview.paused)) {
            preview.paused = !preview.paused;
        }
        ImGui.sameLine();
        if (ImGui.checkbox("Moving", preview.moving)) {
            preview.moving = !preview.moving;
        }
        ImGui.setItemTooltip("Sweeps the emitter on a circle, to show trails");
        ImGui.sameLine();
        if (ImGui.checkbox("Grid", preview.grid)) {
            preview.grid = !preview.grid;
        }
        ImGui.sameLine();
        float[] speed = {preview.speed};
        ImGui.setNextItemWidth(ImGui.getFontSize() * 6f);
        if (ImGui.sliderFloat("Speed", speed, 0.25f, 4f, "%.2fx")) {
            preview.speed = speed[0];
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
        ImGui.colorEdit3("##background", preview.background, imgui.flag.ImGuiColorEditFlags.NoInputs);
        ImGui.setItemTooltip("Background");
        Set<Integer> hide = new HashSet<>(hidden);
        if (solo >= 0) {
            hide.clear();
            for (int i = 0; i < doc.size(); i++) {
                if (i != solo) {
                    hide.add(i);
                }
            }
        }
        preview.show(history.current(), file.getParent(), hide);
        drawCounts();
        List<ParticleValidation.Finding> found = findings();
        float problemsHeight = found.isEmpty() ? 0f : Math.min(5, found.size()) * ImGui.getTextLineHeightWithSpacing()
                + 4f;
        float w = Math.max(1f, ImGui.getContentRegionAvailX());
        float h = Math.max(1f, ImGui.getContentRegionAvailY() - problemsHeight - ImGui.getTextLineHeightWithSpacing());
        preview.draw(w, h, Gdx.graphics == null ? 0f : Gdx.graphics.getDeltaTime());
        ImGui.textDisabled(String.format(Locale.ROOT, "1 square = 1 world unit = %.0f px; the orange frame is the "
                + "game's view. Drag to move the emitter, wheel to zoom.", host == null ? 16f : host.pixelsPerUnit()));
        for (ParticleValidation.Finding f : found) {
            Theme.warning((f.emitter() == null ? "" : f.emitter() + ": ") + f.message());
        }
    }

    private void drawCounts() {
        List<int[]> counts = preview.counts();
        List<String> names = preview.shownNames();
        StringBuilder line = new StringBuilder();
        boolean full = false;
        for (int i = 0; i < counts.size(); i++) {
            int[] c = counts.get(i);
            line.append(i == 0 ? "" : "   ").append(names.get(i)).append(": ").append(c[0]).append('/').append(c[1]);
            full |= c[1] > 0 && c[0] >= c[1];
        }
        if (line.length() > 0) {
            ImGui.textDisabled(line.toString());
        }
        if (full) {
            ImGui.sameLine();
            Theme.warning("an emitter is at its Count max");
        }
        if (preview.capped()) {
            Theme.warning("Count max above " + ParticlePreview.PREVIEW_MAX + " is capped in the preview only.");
        }
    }

    @Override
    public void dispose() {
        preview.dispose();
    }

    @Override
    public String toString() {
        return "ParticlePanel[" + file + "]";
    }
}
