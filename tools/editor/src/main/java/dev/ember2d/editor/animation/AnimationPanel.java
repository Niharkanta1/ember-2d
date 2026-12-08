package dev.ember2d.editor.animation;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.animation.Clip;
import dev.ember2d.animation.ClipSet;
import dev.ember2d.core.Log;
import dev.ember2d.editor.animation.AsmDocument.StateFields;
import dev.ember2d.editor.animation.AsmDocument.TransitionFields;
import dev.ember2d.editor.animation.ClipsDocument.ClipFields;
import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.flag.ImGuiFocusedFlags;
import imgui.flag.ImGuiTableBgTarget;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * An Animation tab (F-058) for one {@code *.clips.json} or {@code *.asm.json} file. A clip set shows its clips (add,
 * duplicate, rename, delete, reorder), the selected clip's typed fields and a live preview. A state machine shows
 * tables of parameters, states and transitions, a graph view, and a simulator: the runtime's own systems running the
 * edited file, with parameter widgets, a preview of the frame the game would draw, and a log. Problems are the
 * runtime's messages, shown beside their fields. Built-in demos open read-only; the simulator and preview still work.
 */
public final class AnimationPanel implements Disposable {

    private static final Log LOG = Log.get("editor.animation");

    /** What the tab asks of the editor. */
    public interface Host {
        /** The game's assets folder. */
        Path assetsDir();

        /** The game's runtime view, shared by its Animation tabs. */
        AnimationAssets assets();

        /** Graph box positions remembered for this file (empty when none). */
        Map<String, float[]> graphPositions(Path file);

        /** A box was moved; the editor saves the positions in the workspace file. */
        void graphMoved(Path file, Map<String, float[]> positions);

        /** Opens the Make Clips dialog. */
        void makeClips();
    }

    private static final float[] SPEEDS = {0.25f, 0.5f, 1f, 2f, 4f};
    private static final String CLIP_SOURCE_HINT = "Exactly one frame source: a sprite sheet, an atlas sequence or an"
            + " Aseprite export";

    private final Path file;
    private final boolean clipsFile;
    /** Set for built-in demos: everything can be edited, nothing is saved. */
    private final String demoReason;
    private String loadError;
    private AnimationHistory<ClipsDocument> clipsHistory;
    private AnimationHistory<AsmDocument> asmHistory;
    private String diskText;
    private String id;
    private final ClipPreview preview = new ClipPreview();
    private final AsmGraph graph = new AsmGraph();
    private final Map<String, ImString> texts = new HashMap<>();
    private String activeField;
    private boolean focused;
    private boolean wasFocused;
    private String status;
    private boolean refusePopupRequested;
    private boolean diskPopupRequested;
    private boolean graphLaidOut;
    // validation cache
    private AnimationDocument validatedDoc;
    private int validatedGeneration = -1;
    private List<AnimationValidator.Problem> problems = List.of();
    private ClipSet clipSet;
    // selection
    private String selectedClip;
    private String selectedState;
    private int selectedTransition = -1;
    private boolean scrollToSelection;
    private String renaming;
    private final ImString renameInput = new ImString(64);
    private boolean renameFocus;
    // simulator
    private AsmSimulator sim;
    private String simFor;
    private boolean playing = true;
    private int speedIndex = 2;
    private int pinnedFrame = -1;
    private String lastSeenTransition;
    private int logSize;

    private AnimationPanel(Path file, String demoReason) {
        this.file = file;
        this.clipsFile = AnimationFiles.isClips(file);
        this.demoReason = demoReason;
    }

    /**
     * Opens a file. {@code demoReason} (a built-in demo) lets it be edited but never saved; a file that is not valid
     * JSON, or not an object, opens read-only with the parser's message.
     */
    public static AnimationPanel open(Path file, String demoReason) {
        AnimationPanel panel = new AnimationPanel(file.toAbsolutePath().normalize(), demoReason);
        panel.load();
        return panel;
    }

    private void load() {
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            String name = file.getFileName().toString();
            if (clipsFile) {
                ClipsDocument doc = ClipsDocument.parse(text, name);
                if (clipsHistory == null) {
                    clipsHistory = new AnimationHistory<>(doc);
                } else {
                    clipsHistory.reset(doc);
                }
            } else {
                AsmDocument doc = AsmDocument.parse(text, name);
                if (asmHistory == null) {
                    asmHistory = new AnimationHistory<>(doc);
                } else {
                    asmHistory.reset(doc);
                }
            }
            diskText = text;
            loadError = null;
        } catch (IOException | RuntimeException e) {
            loadError = e.getMessage();
            clipsHistory = null;
            asmHistory = null;
        }
    }

    public Path file() {
        return file;
    }

    /** Whether the file has edits that can be saved (never for a built-in demo, whose edits are not saved). */
    public boolean dirty() {
        return demoReason == null && edited();
    }

    /** Whether the file differs from the file, saved or not (a built-in demo's edits count too). */
    public boolean edited() {
        return history() != null && history().dirty();
    }

    /** Why saving is refused (a built-in demo), or null. Editing still works. */
    public String saveBlockedReason() {
        return demoReason;
    }

    public boolean readOnly() {
        return loadError != null;
    }

    /** Whether the tab's window had the keyboard focus last frame (shortcuts go to this file). */
    public boolean focused() {
        return focused;
    }

    private AnimationHistory<? extends AnimationDocument> history() {
        return clipsFile ? clipsHistory : asmHistory;
    }

    private AnimationDocument doc() {
        return history().current();
    }

    public boolean canUndo() {
        return !readOnly() && history().canUndo();
    }

    public boolean canRedo() {
        return !readOnly() && history().canRedo();
    }

    public String undoLabel() {
        return history() == null ? null : history().undoLabel();
    }

    public String redoLabel() {
        return history() == null ? null : history().redoLabel();
    }

    public void undo() {
        if (canUndo()) {
            history().undo();
        }
    }

    public void redo() {
        if (canRedo()) {
            history().redo();
        }
    }

    /** Problems for the Problems panel. */
    public List<String> problems() {
        String name = file.getFileName().toString();
        if (loadError != null) {
            return List.of("Animation " + name + ": " + loadError);
        }
        List<String> out = new ArrayList<>();
        if (!problems.isEmpty()) {
            List<String> messages = new ArrayList<>();
            for (AnimationValidator.Problem p : problems) {
                messages.add(p.message());
            }
            out.add("Animation " + name + ": the game will refuse this file: " + String.join("; ", messages));
        }
        return out;
    }

    /** Saves the file; returns null on success, otherwise the problem. */
    public String save() {
        if (readOnly()) {
            return "The file is read-only";
        }
        if (demoReason != null) {
            return demoReason;
        }
        try {
            doc().save(file);
            history().markSaved();
            diskText = doc().toJson();
            status = "Saved " + file.getFileName();
            LOG.info("Saved animation " + file);
            return null;
        } catch (IOException | RuntimeException e) {
            status = "Not saved: " + e.getMessage();
            LOG.warn("Animation " + file + ": " + status, e);
            return status;
        }
    }

    /** Saves, after a warning when the runtime would refuse the file (Ctrl+S, the Save button). */
    public void requestSave() {
        if (readOnly() || !dirty()) {
            return;
        }
        if (problems.isEmpty()) {
            save();
        } else {
            refusePopupRequested = true;
        }
    }

    /** Reads the file again (after Make Clips or an outside change); unsaved edits are lost. */
    public void reload() {
        load();
        validatedDoc = null;
        sim = null;
    }

    private void record(ClipsDocument after, String label) {
        if (!readOnly()) {
            clipsHistory.record(after, label);
        }
    }

    private void record(AsmDocument after, String label) {
        if (!readOnly()) {
            asmHistory.record(after, label);
        }
    }

    /** Runs an edit that may be refused (a name in use); the reason goes to the status line. */
    private void edit(Runnable change) {
        try {
            change.run();
            status = null;
        } catch (IllegalArgumentException e) {
            status = e.getMessage();
        }
    }

    // ================================================================== drawing

    /** Draws the tab's contents into the current ImGui window. */
    public void draw(Host host) {
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        if (focused && !wasFocused) {
            checkDisk();
        }
        wasFocused = focused;
        if (loadError != null) {
            Theme.error("Cannot edit " + file.getFileName() + ": " + loadError);
            ImGui.textWrapped("Fix the file in a text editor; it is read again when this tab gets the focus.");
            return;
        }
        AnimationAssets assets = host.assets();
        if (id == null) {
            id = assets.idFor(file);
        }
        assets.put(id, file, doc());
        validate(assets);
        drawToolbar(host);
        drawPopups();
        if (clipsFile) {
            drawClipsFile(host, assets);
        } else {
            drawAsmFile(host, assets);
        }
    }

    private void validate(AnimationAssets assets) {
        if (validatedDoc == doc() && validatedGeneration == assets.generation()) {
            return;
        }
        AnimationValidator v = new AnimationValidator(assets);
        problems = clipsFile ? v.clips(id) : v.asm(id);
        String setId = clipsFile ? id : ((AsmDocument) doc()).clipSet();
        clipSet = setId == null ? null : v.clipSet(setId);
        validatedDoc = doc();
        validatedGeneration = assets.generation();
    }

    /** The file changed outside the editor: reload it, or ask first when the tab has unsaved edits. */
    private void checkDisk() {
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (text.equals(diskText)) {
                return;
            }
            if (dirty()) {
                diskPopupRequested = true;
            } else {
                reload();
                status = "Read again: the file changed on disk";
            }
        } catch (IOException e) {
            status = "Cannot read the file: " + e.getMessage();
        }
    }

    private void drawToolbar(Host host) {
        ImGui.beginDisabled(!dirty());
        if (ImGui.smallButton("Save")) {
            requestSave();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(!canUndo());
        if (ImGui.smallButton("Undo")) {
            undo();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(!canRedo());
        if (ImGui.smallButton("Redo")) {
            redo();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(demoReason != null);
        if (ImGui.smallButton("Make Clips...")) {
            host.makeClips();
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip("Import sprite strips or an Aseprite export as a new clip set (the makeClips task)");
        ImGui.sameLine();
        if (ImGui.smallButton("Show in Files")) {
            status = AnimationFiles.reveal(file);
        }
        ImGui.sameLine();
        ImGui.textDisabled(AnimationFiles.relative(host.assetsDir(), file) + "  (" + id + ")");
        if (demoReason != null) {
            Theme.warning(demoReason);
        }
        if (status != null) {
            Theme.warning(status);
        }
        if (!problems.isEmpty()) {
            ImGui.pushStyleColor(imgui.flag.ImGuiCol.Text, 1f, 0.45f, 0.4f, 1f);
            boolean open = ImGui.collapsingHeader("The game will refuse this file (" + problems.size() + ")###problems",
                    ImGuiTreeNodeFlags.DefaultOpen);
            ImGui.popStyleColor();
            if (open) {
                for (AnimationValidator.Problem p : problems) {
                    ImGui.bulletText(p.message());
                }
            }
        }
    }

    private void drawPopups() {
        String refuse = "The game will refuse this file##" + file;
        if (refusePopupRequested) {
            ImGui.openPopup(refuse);
            refusePopupRequested = false;
        }
        if (ImGui.beginPopupModal(refuse)) {
            ImGui.text("The game will refuse this file:");
            for (AnimationValidator.Problem p : problems) {
                ImGui.bulletText(p.message());
            }
            if (ImGui.button("Save anyway")) {
                save();
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.button("Cancel")) {
                ImGui.closeCurrentPopup();
            }
            ImGui.endPopup();
        }
        String disk = "The file changed on disk##" + file;
        if (diskPopupRequested) {
            ImGui.openPopup(disk);
            diskPopupRequested = false;
        }
        if (ImGui.beginPopupModal(disk)) {
            ImGui.text(file.getFileName() + " was changed outside the editor, and this tab has unsaved edits.");
            if (ImGui.button("Reload (lose my edits)")) {
                reload();
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.button("Keep mine")) {
                try {
                    diskText = Files.readString(file, StandardCharsets.UTF_8);   // ask again only after a new change
                } catch (IOException e) {
                    status = "Cannot read the file: " + e.getMessage();
                }
                ImGui.closeCurrentPopup();
            }
            ImGui.endPopup();
        }
    }

    // ------------------------------------------------------------------ field helpers

    /** A text field that commits when it loses focus; returns the new text then, otherwise null. */
    private String text(String key, String current, float width, String hint) {
        ImString buf = texts.computeIfAbsent(key, k -> new ImString(256));
        if (!key.equals(activeField)) {
            buf.set(current == null ? "" : current);
        }
        ImGui.setNextItemWidth(width);
        if (hint == null) {
            ImGui.inputText("##" + key, buf);
        } else {
            ImGui.inputTextWithHint("##" + key, hint, buf);
        }
        if (ImGui.isItemActive()) {
            activeField = key;
        }
        String result = ImGui.isItemDeactivatedAfterEdit() ? buf.get().strip() : null;
        if (ImGui.isItemDeactivated() && key.equals(activeField)) {
            activeField = null;
        }
        return result;
    }

    /** A number field: empty means "not set" (NaN); returns null until committed, and refuses non-numbers. */
    private Float number(String key, float current, float width, String hint) {
        String t = text(key, Float.isNaN(current) ? "" : AnimationDocument.format(current), width, hint);
        if (t == null) {
            return null;
        }
        if (t.isEmpty()) {
            return Float.NaN;
        }
        try {
            return Float.parseFloat(t);
        } catch (NumberFormatException e) {
            status = "\"" + t + "\" is not a number";
            return null;
        }
    }

    private Integer integer(String key, int current, float width, String hint) {
        Float f = number(key, current < 0 ? Float.NaN : current, width, hint);
        if (f == null) {
            return null;
        }
        if (!Float.isNaN(f) && f != Math.floor(f)) {
            status = "\"" + AnimationDocument.format(f) + "\" is not a whole number";
            return null;
        }
        return Float.isNaN(f) ? -1 : (int) (float) f;
    }

    /** A combo of IDs or names; returns the choice when it changes. {@code none} adds an empty entry first. */
    private String combo(String key, String current, List<String> options, float width, String none) {
        String result = null;
        ImGui.setNextItemWidth(width);
        String preview = current == null ? (none == null ? "" : none) : current;
        if (ImGui.beginCombo("##" + key, preview)) {
            if (none != null && ImGui.selectable(none, current == null)) {
                result = "";
            }
            for (String o : options) {
                if (ImGui.selectable(o, o.equals(current))) {
                    result = o;
                }
            }
            if (current != null && !options.contains(current)) {
                ImGui.textDisabled(current + " (not found)");
            }
            ImGui.endCombo();
        }
        return result != null && !result.equals(current == null ? "" : current) ? result : null;
    }

    /** The runtime messages about a field, shown in red below it (or as a tooltip of the previous item). */
    private List<String> problemsAt(String path) {
        List<String> out = new ArrayList<>();
        for (AnimationValidator.Problem p : problems) {
            if (AnimationValidator.covers(p.path(), path)) {
                out.add(p.message());
            }
        }
        return out;
    }

    private void markProblems(String path) {
        List<String> found = problemsAt(path);
        if (!found.isEmpty()) {
            float x = ImGui.getItemRectMinX();
            float y = ImGui.getItemRectMaxY();
            ImGui.getWindowDrawList().addLine(x, y, ImGui.getItemRectMaxX(), y, color(1f, 0.4f, 0.35f, 1f), 2f);
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip(String.join("\n", found));
            }
        }
    }

    private static void error(String message) {
        Theme.error(message);
    }

    // ================================================================== clip sets

    private ClipsDocument clips() {
        return clipsHistory.current();
    }

    private void drawClipsFile(Host host, AnimationAssets assets) {
        ClipsDocument d = clips();
        List<String> names = d.clipNames();
        if (selectedClip == null || !names.contains(selectedClip)) {
            selectedClip = names.isEmpty() ? null : names.get(0);
        }
        float half = Math.max(360f, ImGui.getContentRegionAvailX() * 0.48f);
        if (ImGui.beginChild("##clipsLeft", half, 0f, true)) {
            ImGui.beginDisabled(readOnly());
            ImGui.text("Default frame duration");
            ImGui.sameLine();
            Float def = number("defaultDuration", d.defaultFrameDuration(), 80f, "0.1");
            if (def != null) {
                record(d.withDefaultFrameDuration(def), "Default frame duration");
            }
            markProblems("defaults");
            ImGui.sameLine();
            ImGui.textDisabled("s (empty: 0.1)");
            ImGui.endDisabled();
            ImGui.separator();
            drawClipList(d, names);
            ImGui.separator();
            if (selectedClip != null) {
                drawClipFields(d, selectedClip, assets);
            }
        }
        ImGui.endChild();
        ImGui.sameLine();
        if (ImGui.beginChild("##clipsRight", 0f, 0f, false)) {
            drawClipPreview(assets);
        }
        ImGui.endChild();
    }

    private void drawClipList(ClipsDocument d, List<String> names) {
        ImGui.text("Clips");
        ImGui.sameLine();
        ImGui.beginDisabled(readOnly());
        if (ImGui.smallButton("Add")) {
            String name = AnimationDocument.unique(names, "clip");
            ClipFields template = selectedClip == null ? null : d.clip(selectedClip);
            ClipFields fresh = template != null && template.source() == ClipFields.Source.SHEET
                    ? ClipFields.sheet(template.sheet(), template.frameWidth(), template.frameHeight())
                    : ClipFields.sheet("", 16, 16);
            edit(() -> record(d.withNewClip(name, fresh), "Add clip"));
            selectedClip = name;
        }
        ImGui.sameLine();
        ImGui.beginDisabled(selectedClip == null);
        if (ImGui.smallButton("Duplicate")) {
            String name = AnimationDocument.unique(names, selectedClip);
            edit(() -> record(d.withDuplicate(selectedClip, name), "Duplicate clip"));
            selectedClip = name;
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Rename")) {
            renaming = selectedClip;
            renameInput.set(selectedClip);
            renameFocus = true;
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Delete")) {
            edit(() -> record(d.withoutClip(selectedClip), "Delete clip " + selectedClip));
        }
        ImGui.sameLine();
        int index = selectedClip == null ? -1 : names.indexOf(selectedClip);
        ImGui.beginDisabled(index <= 0);
        if (ImGui.arrowButton("##clipUp", imgui.flag.ImGuiDir.Up)) {
            record(d.withMoved(selectedClip, index - 1), "Move clip");
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(index < 0 || index >= names.size() - 1);
        if (ImGui.arrowButton("##clipDown", imgui.flag.ImGuiDir.Down)) {
            record(d.withMoved(selectedClip, index + 1), "Move clip");
        }
        ImGui.endDisabled();
        ImGui.endDisabled();
        ImGui.endDisabled();
        if (ImGui.beginChild("##clipList", 0f, Math.min(200f, 24f + names.size() * 22f), false)) {
            for (String name : names) {
                if (name.equals(renaming)) {
                    ImGui.setNextItemWidth(200f);
                    if (renameFocus) {
                        ImGui.setKeyboardFocusHere();
                        renameFocus = false;
                    }
                    boolean done = ImGui.inputText("##renameClip", renameInput,
                            imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue);
                    if (done || ImGui.isItemDeactivated()) {
                        String to = renameInput.get().strip();
                        renaming = null;
                        if (!to.equals(name)) {
                            edit(() -> {
                                record(d.withRenamed(name, to), "Rename clip");
                                selectedClip = to;
                            });
                        }
                    }
                    continue;
                }
                boolean bad = !problemsAt("clips." + name).isEmpty();
                if (bad) {
                    ImGui.pushStyleColor(imgui.flag.ImGuiCol.Text, 1f, 0.45f, 0.4f, 1f);
                }
                if (ImGui.selectable(name + "##clip", name.equals(selectedClip))) {
                    if (!name.equals(selectedClip)) {
                        selectedClip = name;
                        pinnedFrame = -1;
                    }
                }
                if (bad) {
                    ImGui.popStyleColor();
                    if (ImGui.isItemHovered()) {
                        ImGui.setTooltip(String.join("\n", problemsAt("clips." + name)));
                    }
                }
                if (ImGui.isItemHovered() && ImGui.isMouseDoubleClicked(0) && !readOnly()) {
                    renaming = name;
                    renameInput.set(name);
                    renameFocus = true;
                }
            }
        }
        ImGui.endChild();
    }

    private void drawClipFields(ClipsDocument d, String name, AnimationAssets assets) {
        ClipFields f = d.clip(name);
        String path = "clips." + name;
        if (f == null) {
            error("\"" + name + "\" is not an object; fix it in a text editor.");
            return;
        }
        ImGui.beginDisabled(readOnly());
        String label = "Clip " + name;
        ImGui.text(label);
        float w = 200f;
        ImGui.text("Source");
        ImGui.sameLine(110f);
        String sourceLabel = switch (f.source()) {
            case SHEET -> "Sprite sheet";
            case ATLAS -> "Atlas sequence";
            case ASEPRITE -> "Aseprite export";
        };
        ImGui.setNextItemWidth(w);
        if (ImGui.beginCombo("##source", sourceLabel)) {
            for (ClipFields.Source s : ClipFields.Source.values()) {
                String l = switch (s) {
                    case SHEET -> "Sprite sheet";
                    case ATLAS -> "Atlas sequence";
                    case ASEPRITE -> "Aseprite export";
                };
                if (ImGui.selectable(l, s == f.source()) && s != f.source()) {
                    record(d.withClip(name, f.withSource(s)), "Clip source");
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip(CLIP_SOURCE_HINT);
        markProblems(path);
        switch (f.source()) {
            case SHEET -> drawSheetFields(d, name, f, assets, w);
            case ATLAS -> {
                ImGui.text("Atlas");
                ImGui.sameLine(110f);
                String a = combo("atlas", f.atlas(), assets.ids("atlas"), w, null);
                if (a != null) {
                    record(d.withClip(name, f.withAtlas(a, f.regions())), "Clip atlas");
                }
                markProblems(path + ".atlas");
                ImGui.text("Regions");
                ImGui.sameLine(110f);
                String r = text("regions", f.regions(), w, "hero/run");
                if (r != null) {
                    record(d.withClip(name, f.withAtlas(f.atlas(), r.isEmpty() ? null : r)), "Clip regions");
                }
                markProblems(path + ".regions");
            }
            case ASEPRITE -> {
                ImGui.text("Export");
                ImGui.sameLine(110f);
                String a = combo("aseprite", f.aseprite(), assets.ids("json"), w, null);
                if (a != null) {
                    record(d.withClip(name, f.withAseprite(a, f.texture(), f.tag())), "Clip Aseprite export");
                }
                markProblems(path + ".aseprite");
                ImGui.text("Texture");
                ImGui.sameLine(110f);
                String t = combo("asetexture", f.texture(), assets.ids("texture"), w, null);
                if (t != null) {
                    record(d.withClip(name, f.withAseprite(f.aseprite(), t, f.tag())), "Clip texture");
                }
                markProblems(path + ".texture");
                ImGui.text("Tag");
                ImGui.sameLine(110f);
                String tag = text("tag", f.tag(), w, "run");
                if (tag != null) {
                    record(d.withClip(name, f.withAseprite(f.aseprite(), f.texture(), tag.isEmpty() ? null : tag)),
                            "Clip tag");
                }
                markProblems(path + ".tag");
                ImGui.textDisabled("Frame durations come from the Aseprite file (change them there and run "
                        + "Make Clips again); a frame duration below overrides them all.");
            }
        }
        ImGui.text("Frame duration");
        ImGui.sameLine(110f);
        String hint = Float.isNaN(d.defaultFrameDuration()) ? "default 0.1"
                : "default " + AnimationDocument.format(d.defaultFrameDuration());
        Float dur = number("frameDuration", f.frameDuration(), 110f, hint);
        if (dur != null) {
            record(d.withClip(name, f.withFrameDuration(dur)), "Clip frame duration");
        }
        markProblems(path + ".frameDuration");
        ImGui.sameLine();
        ImGui.textDisabled("s");
        ImGui.text("Mode");
        ImGui.sameLine(110f);
        String m = combo("mode", f.mode(), ClipsDocument.MODES, 110f, "(loop)");
        if (m != null) {
            record(d.withClip(name, f.withMode(m.isEmpty() ? null : m)), "Clip mode");
        }
        markProblems(path + ".mode");
        drawEvents(d, name, f, path);
        ImGui.endDisabled();
    }

    private void drawSheetFields(ClipsDocument d, String name, ClipFields f, AnimationAssets assets, float w) {
        String path = "clips." + name;
        ImGui.text("Sheet");
        ImGui.sameLine(110f);
        String s = combo("sheet", f.sheet(), assets.ids("texture"), w, null);
        if (s != null) {
            record(d.withClip(name, f.withSheet(s, f.frameWidth(), f.frameHeight())), "Clip sheet");
        }
        markProblems(path + ".sheet");
        ImGui.text("Frame size");
        ImGui.sameLine(110f);
        Integer fw = integer("frameWidth", f.frameWidth(), 60f, "w");
        if (fw != null) {
            record(d.withClip(name, f.withSheet(f.sheet(), fw, f.frameHeight())), "Clip frame width");
        }
        markProblems(path + ".frameWidth");
        ImGui.sameLine();
        ImGui.text("x");
        ImGui.sameLine();
        Integer fh = integer("frameHeight", f.frameHeight(), 60f, "h");
        if (fh != null) {
            record(d.withClip(name, f.withSheet(f.sheet(), f.frameWidth(), fh)), "Clip frame height");
        }
        markProblems(path + ".frameHeight");
        ImGui.text("Frames");
        ImGui.sameLine(110f);
        Integer first = integer("first", f.first(), 60f, "all");
        if (first != null) {
            int last = first < 0 ? -1 : f.last() < 0 ? first : f.last();
            record(d.withClip(name, f.withFrames(first, last)), "Clip frames");
        }
        markProblems(path + ".frames");
        ImGui.sameLine();
        ImGui.text("to");
        ImGui.sameLine();
        Integer last = integer("last", f.last(), 60f, "all");
        if (last != null) {
            int firstFrame = last < 0 ? -1 : Math.max(0, f.first());
            record(d.withClip(name, f.withFrames(firstFrame, last)), "Clip frames");
        }
        ImGui.sameLine();
        int count = sheetFrames(assets, f);
        ImGui.textDisabled(count > 0 ? "(the sheet has frames 0-" + (count - 1) + ")" : "(empty: every frame)");
    }

    /** How many frames of the clip's size the sheet holds, or 0 when unknown. */
    private static int sheetFrames(AnimationAssets assets, ClipFields f) {
        if (f.sheet() == null || f.frameWidth() <= 0 || f.frameHeight() <= 0 || !assets.contains(f.sheet())) {
            return 0;
        }
        try {
            Texture t = assets.get(f.sheet(), Texture.class);
            return (t.getWidth() / f.frameWidth()) * (t.getHeight() / f.frameHeight());
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private void drawEvents(ClipsDocument d, String name, ClipFields f, String path) {
        ImGui.text("Events");
        ImGui.sameLine(110f);
        if (ImGui.smallButton("Add event")) {
            TreeMap<Integer, String> events = new TreeMap<>(f.events());
            int frame = 0;
            while (events.containsKey(frame)) {
                frame++;
            }
            events.put(frame, "event");
            record(d.withClip(name, f.withEvents(events)), "Add event");
        }
        markProblems(path + ".events");
        int row = 0;
        for (Map.Entry<Integer, String> e : f.events().entrySet()) {
            ImGui.pushID("event" + row++);
            ImGui.dummy(102f, 0f);
            ImGui.sameLine(110f);
            ImGui.text("frame");
            ImGui.sameLine();
            Integer frame = integer("eventFrame" + e.getKey(), e.getKey(), 50f, null);
            if (frame != null && frame >= 0 && !frame.equals(e.getKey())) {
                TreeMap<Integer, String> events = new TreeMap<>(f.events());
                if (events.containsKey(frame)) {
                    status = "Frame " + frame + " already has an event";
                } else {
                    events.put(frame, events.remove(e.getKey()));
                    record(d.withClip(name, f.withEvents(events)), "Event frame");
                }
            }
            markProblems(path + ".events." + e.getKey());
            ImGui.sameLine();
            String n = text("eventName" + e.getKey(), e.getValue(), 130f, "step");
            if (n != null && !n.isEmpty()) {
                TreeMap<Integer, String> events = new TreeMap<>(f.events());
                events.put(e.getKey(), n);
                record(d.withClip(name, f.withEvents(events)), "Event name");
            }
            ImGui.sameLine();
            if (ImGui.smallButton("x")) {
                TreeMap<Integer, String> events = new TreeMap<>(f.events());
                events.remove(e.getKey());
                record(d.withClip(name, f.withEvents(events)), "Delete event");
            }
            ImGui.popID();
        }
    }

    private void drawClipPreview(AnimationAssets assets) {
        if (selectedClip == null) {
            ImGui.textDisabled("No clip selected.");
            return;
        }
        String key = id + "/" + selectedClip;
        if (sim == null || !key.equals(simFor)) {
            sim = AsmSimulator.clip(assets, id, selectedClip);
            simFor = key;
            pinnedFrame = -1;
        }
        drawPlayback();
        Clip clip = clipSet == null ? null : clipSet.clip(selectedClip);
        if (clip == null) {
            ImGui.textDisabled("The preview needs a clip the game accepts" + (problems.isEmpty() ? "." : ": see the"
                    + " problems above."));
            return;
        }
        drawFrameAndStrip(sim.clip() != null ? sim.clip() : clip, Math.max(180f,
                ImGui.getContentRegionAvailY() - ClipPreview.STRIP_THUMB - 70f));
        ImGui.textDisabled(String.format(Locale.ROOT, "%d frames, %s per pass, %s", clip.frameCount(),
                ClipPreview.ms(clip.totalDuration()), clip.mode().name().toLowerCase(Locale.ROOT)));
    }

    // ------------------------------------------------------------------ playback (both kinds)

    private void drawPlayback() {
        if (ImGui.smallButton(playing ? "Pause" : "Play")) {
            playing = !playing;
            pinnedFrame = -1;
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Step")) {
            playing = false;
            pinnedFrame = -1;
            sim.stepOnce();
        }
        ImGui.setItemTooltip("One 1/60 s update");
        ImGui.sameLine();
        if (ImGui.smallButton("Restart")) {
            sim.restart();
            pinnedFrame = -1;
            lastSeenTransition = null;
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(90f);
        if (ImGui.beginCombo("##speed", speedLabel(SPEEDS[speedIndex]))) {
            for (int i = 0; i < SPEEDS.length; i++) {
                if (ImGui.selectable(speedLabel(SPEEDS[i]), i == speedIndex)) {
                    speedIndex = i;
                }
            }
            ImGui.endCombo();
        }
        ImGui.sameLine();
        if (ImGui.checkbox("Grid", preview.grid)) {
            preview.grid = !preview.grid;
        }
        ImGui.sameLine();
        if (ImGui.checkbox("Onion", preview.onion)) {
            preview.onion = !preview.onion;
        }
        ImGui.setItemTooltip("The previous frame at 30 % behind the current one");
        ImGui.sameLine();
        if (ImGui.checkbox("Checker", preview.checker)) {
            preview.checker = !preview.checker;
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(70f);
        if (ImGui.beginCombo("##zoom", preview.zoom == 0 ? "Fit" : preview.zoom + "x")) {
            for (int z = 0; z <= 8; z++) {
                if (ImGui.selectable(z == 0 ? "Fit" : z + "x", z == preview.zoom)) {
                    preview.zoom = z;
                }
            }
            ImGui.endCombo();
        }
        if (playing) {
            sim.step(ImGui.getIO().getDeltaTime() * SPEEDS[speedIndex]);
        }
    }

    private static String speedLabel(float s) {
        return (s == Math.floor(s) ? Integer.toString((int) s) : Float.toString(s)) + "x";
    }

    private void drawFrameAndStrip(Clip clip, float height) {
        int frame = pinnedFrame >= 0 && clip != null && pinnedFrame < clip.frameCount() ? pinnedFrame : sim.frame();
        TextureRegion region = pinnedFrame >= 0 && clip != null && pinnedFrame < clip.frameCount()
                ? clip.frame(pinnedFrame) : sim.region();
        TextureRegion previous = null;
        if (clip != null && clip.frameCount() > 1) {
            previous = clip.frame((frame - 1 + clip.frameCount()) % clip.frameCount());
        }
        preview.frame(region, previous, height);
        if (ImGui.beginChild("##strip", 0f, ClipPreview.STRIP_THUMB + 34f, false,
                imgui.flag.ImGuiWindowFlags.HorizontalScrollbar)) {
            int clicked = preview.strip(clip, frame);
            if (clicked >= 0) {
                pinnedFrame = clicked;
                playing = false;
            }
        }
        ImGui.endChild();
    }

    // ================================================================== state machines

    private AsmDocument asm() {
        return asmHistory.current();
    }

    private List<String> clipNames() {
        return clipSet == null ? List.of() : new ArrayList<>(clipSet.names());
    }

    private void drawAsmFile(Host host, AnimationAssets assets) {
        AsmDocument d = asm();
        if (!graphLaidOut) {
            graph.layout(d.stateNames(), host.graphPositions(file));
            graphLaidOut = true;
        }
        if (sim == null || !id.equals(simFor)) {
            sim = AsmSimulator.machine(assets, id);
            simFor = id;
        }
        float half = Math.max(420f, ImGui.getContentRegionAvailX() * 0.5f);
        if (ImGui.beginChild("##asmLeft", half, 0f, true)) {
            drawAsmHeader(d, assets);
            if (ImGui.collapsingHeader("Parameters (" + d.parameters().size() + ")###parameters",
                    ImGuiTreeNodeFlags.DefaultOpen)) {
                drawParameters(d);
            }
            if (ImGui.collapsingHeader("States (" + d.stateNames().size() + ")###states",
                    ImGuiTreeNodeFlags.DefaultOpen)) {
                drawStates(d);
            }
            if (ImGui.collapsingHeader("Transitions (" + d.transitions().size() + ")###transitions",
                    ImGuiTreeNodeFlags.DefaultOpen)) {
                drawTransitions(d);
            }
        }
        ImGui.endChild();
        ImGui.sameLine();
        if (ImGui.beginChild("##asmRight", 0f, 0f, false)) {
            drawGraph(host, d);
            drawSimulator(d);
        }
        ImGui.endChild();
        scrollToSelection = false;
    }

    private void drawAsmHeader(AsmDocument d, AnimationAssets assets) {
        ImGui.beginDisabled(readOnly());
        ImGui.text("Clip set");
        ImGui.sameLine(80f);
        String cs = combo("clipSet", d.clipSet(), assets.ids("clips"), 180f, null);
        if (cs != null) {
            record(d.withClipSet(cs), "Clip set");
        }
        markProblems("clipSet");
        ImGui.sameLine();
        ImGui.text("Initial");
        ImGui.sameLine();
        String in = combo("initial", d.initial(), d.stateNames(), 140f, null);
        if (in != null) {
            record(d.withInitial(in), "Initial state");
        }
        markProblems("initial");
        ImGui.endDisabled();
    }

    private void drawParameters(AsmDocument d) {
        ImGui.beginDisabled(readOnly());
        int flags = ImGuiTableFlags.Borders | ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingFixedFit;
        if (ImGui.beginTable("##params", 3, flags)) {
            ImGui.tableSetupColumn("Name", ImGuiTableColumnFlags.WidthStretch);
            ImGui.tableSetupColumn("Type", ImGuiTableColumnFlags.WidthFixed, 100f);
            ImGui.tableSetupColumn("", ImGuiTableColumnFlags.WidthFixed, 24f);
            ImGui.tableHeadersRow();
            for (Map.Entry<String, String> p : d.parameters().entrySet()) {
                String name = p.getKey();
                ImGui.pushID("param:" + name);
                ImGui.tableNextRow();
                ImGui.tableNextColumn();
                String to = text("pname:" + name, name, -1f, null);
                if (to != null && !to.equals(name)) {
                    edit(() -> record(d.withRenamedParameter(name, to), "Rename parameter"));
                }
                markProblems("parameters." + name);
                ImGui.setItemTooltip("Renaming rewrites every condition and speedParam that uses it");
                ImGui.tableNextColumn();
                String type = combo("ptype:" + name, p.getValue(), AsmDocument.TYPES, -1f, null);
                if (type != null) {
                    record(d.withParameterType(name, type), "Parameter type");
                }
                ImGui.tableNextColumn();
                if (ImGui.smallButton("x")) {
                    record(d.withoutParameter(name), "Delete parameter " + name);
                }
                ImGui.setItemTooltip("Delete (conditions that use it then show a problem)");
                ImGui.popID();
            }
            ImGui.endTable();
        }
        if (ImGui.smallButton("Add parameter")) {
            String name = AnimationDocument.unique(d.parameters().keySet(), "param");
            edit(() -> record(d.withNewParameter(name, "bool"), "Add parameter"));
        }
        ImGui.endDisabled();
    }

    private void drawStates(AsmDocument d) {
        ImGui.beginDisabled(readOnly());
        List<String> numbers = new ArrayList<>();
        for (Map.Entry<String, String> p : d.parameters().entrySet()) {
            if (p.getValue().equals("float") || p.getValue().equals("int")) {
                numbers.add(p.getKey());
            }
        }
        int flags = ImGuiTableFlags.Borders | ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingFixedFit;
        if (ImGui.beginTable("##states", 6, flags)) {
            ImGui.tableSetupColumn("Name", ImGuiTableColumnFlags.WidthStretch);
            ImGui.tableSetupColumn("Clip", ImGuiTableColumnFlags.WidthFixed, 100f);
            ImGui.tableSetupColumn("Speed", ImGuiTableColumnFlags.WidthFixed, 56f);
            ImGui.tableSetupColumn("x Param", ImGuiTableColumnFlags.WidthFixed, 90f);
            ImGui.tableSetupColumn("Exit", ImGuiTableColumnFlags.WidthFixed, 34f);
            ImGui.tableSetupColumn("", ImGuiTableColumnFlags.WidthFixed, 24f);
            ImGui.tableHeadersRow();
            for (String name : d.stateNames()) {
                StateFields s = d.state(name);
                String path = "states." + name;
                ImGui.pushID("state:" + name);
                ImGui.tableNextRow();
                if (name.equals(selectedState)) {
                    ImGui.tableSetBgColor(ImGuiTableBgTarget.RowBg0, color(0.94f, 0.48f, 0.23f, 0.25f));
                    if (scrollToSelection) {
                        ImGui.setScrollHereY(0.5f);
                    }
                }
                ImGui.tableNextColumn();
                String to = text("sname:" + name, name, -1f, null);
                if (ImGui.isItemActivated()) {
                    selectedState = name;
                    selectedTransition = -1;
                }
                if (to != null && !to.equals(name)) {
                    edit(() -> {
                        record(d.withRenamedState(name, to), "Rename state");
                        graph.rename(name, to);
                        selectedState = to;
                    });
                }
                markProblems(path);
                if (s == null) {
                    ImGui.tableNextColumn();
                    error("not an object");
                    ImGui.popID();
                    continue;
                }
                ImGui.tableNextColumn();
                String clip = combo("sclip:" + name, s.clip(), clipNames(), -1f, null);
                if (clip != null) {
                    record(d.withState(name, s.withClip(clip)), "State clip");
                }
                markProblems(path + ".clip");
                ImGui.tableNextColumn();
                Float speed = number("sspeed:" + name, s.speed(), -1f, "1");
                if (speed != null) {
                    record(d.withState(name, s.withSpeed(speed)), "State speed");
                }
                markProblems(path + ".speed");
                ImGui.tableNextColumn();
                String sp = combo("sparam:" + name, s.speedParam(), numbers, -1f, "(none)");
                if (sp != null) {
                    record(d.withState(name, s.withSpeedParam(sp.isEmpty() ? null : sp)), "State speedParam");
                }
                markProblems(path + ".speedParam");
                ImGui.setItemTooltip("The clip plays at speed x |parameter|");
                ImGui.tableNextColumn();
                if (ImGui.checkbox("##exit", s.exitOnFinish())) {
                    record(d.withState(name, s.withExitOnFinish(!s.exitOnFinish())), "State exitOnFinish");
                }
                ImGui.setItemTooltip("exitOnFinish: when a once clip finishes, go back to the initial state");
                ImGui.tableNextColumn();
                if (ImGui.smallButton("x")) {
                    record(d.withoutState(name), "Delete state " + name);
                }
                ImGui.setItemTooltip("Delete the state and its transitions");
                ImGui.popID();
            }
            ImGui.endTable();
        }
        if (ImGui.smallButton("Add state")) {
            List<String> clips = clipNames();
            String clip = clips.isEmpty() ? "" : clips.get(0);
            String name = AnimationDocument.unique(d.stateNames(), clip.isEmpty() ? "state" : clip);
            edit(() -> record(d.withNewState(name, new StateFields(clip, Float.NaN, null, false)), "Add state"));
            selectedState = name;
        }
        ImGui.endDisabled();
    }

    private void drawTransitions(AsmDocument d) {
        ImGui.beginDisabled(readOnly());
        List<TransitionFields> all = d.transitions();
        List<String> froms = new ArrayList<>();
        froms.add("*");
        froms.addAll(d.stateNames());
        int flags = ImGuiTableFlags.Borders | ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingFixedFit;
        if (ImGui.beginTable("##transitions", 8, flags)) {
            ImGui.tableSetupColumn("#", ImGuiTableColumnFlags.WidthFixed, 18f);
            ImGui.tableSetupColumn("From", ImGuiTableColumnFlags.WidthFixed, 74f);
            ImGui.tableSetupColumn("To", ImGuiTableColumnFlags.WidthFixed, 74f);
            ImGui.tableSetupColumn("When", ImGuiTableColumnFlags.WidthStretch);
            ImGui.tableSetupColumn("Prio", ImGuiTableColumnFlags.WidthFixed, 36f);
            ImGui.tableSetupColumn("Min t", ImGuiTableColumnFlags.WidthFixed, 40f);
            ImGui.tableSetupColumn("Exit t", ImGuiTableColumnFlags.WidthFixed, 40f);
            ImGui.tableSetupColumn("", ImGuiTableColumnFlags.WidthFixed, 66f);
            ImGui.tableHeadersRow();
            for (int i = 0; i < all.size(); i++) {
                TransitionFields t = all.get(i);
                String path = "transitions[" + i + "]";
                int index = i;
                ImGui.pushID("transition" + i);
                ImGui.tableNextRow();
                if (i == selectedTransition) {
                    ImGui.tableSetBgColor(ImGuiTableBgTarget.RowBg0, color(0.94f, 0.48f, 0.23f, 0.25f));
                    if (scrollToSelection) {
                        ImGui.setScrollHereY(0.5f);
                    }
                }
                ImGui.tableNextColumn();
                if (ImGui.selectable(Integer.toString(i), i == selectedTransition)) {
                    selectedTransition = i;
                    selectedState = null;
                }
                ImGui.tableNextColumn();
                String from = combo("tfrom" + i, t.from(), froms, -1f, null);
                if (from != null) {
                    record(d.withTransition(index, t.withFrom(from)), "Transition from");
                }
                markProblems(path + ".from");
                ImGui.tableNextColumn();
                String to = combo("tto" + i, t.to(), d.stateNames(), -1f, null);
                if (to != null) {
                    record(d.withTransition(index, t.withTo(to)), "Transition to");
                }
                markProblems(path + ".to");
                ImGui.tableNextColumn();
                String when = text("twhen" + i, t.when(), -1f, "always");
                if (ImGui.isItemActivated()) {
                    selectedTransition = i;
                    selectedState = null;
                }
                if (when != null) {
                    record(d.withTransition(index, t.withWhen(when.isEmpty() ? null : when)), "Transition when");
                }
                markProblems(path + ".when");
                ImGui.setItemTooltip("name, !name or name > 0.5 (> >= < <= == !=), joined by &&");
                ImGui.tableNextColumn();
                Integer prio = integer("tprio" + i, t.priority() == null ? -1 : t.priority(), -1f, "0");
                if (prio != null) {
                    record(d.withTransition(index, t.withPriority(prio < 0 ? null : prio)), "Transition priority");
                }
                markProblems(path + ".priority");
                ImGui.tableNextColumn();
                Float min = number("tmin" + i, t.minTime(), -1f, "0");
                if (min != null) {
                    record(d.withTransition(index, t.withMinTime(min)), "Transition minTime");
                }
                markProblems(path + ".minTime");
                ImGui.setItemTooltip("minTime: seconds in the state before the transition may fire");
                ImGui.tableNextColumn();
                Float exit = number("texit" + i, t.exitTime(), -1f, "-");
                if (exit != null) {
                    record(d.withTransition(index, t.withExitTime(exit)), "Transition exitTime");
                }
                markProblems(path + ".exitTime");
                ImGui.setItemTooltip("exitTime: fire only after this much of the clip (0-1) or when it finished");
                ImGui.tableNextColumn();
                ImGui.beginDisabled(i == 0);
                if (ImGui.arrowButton("##up", imgui.flag.ImGuiDir.Up)) {
                    record(d.withMovedTransition(index, index - 1), "Move transition");
                    selectedTransition = index - 1;
                }
                ImGui.endDisabled();
                ImGui.sameLine(0f, 2f);
                ImGui.beginDisabled(i == all.size() - 1);
                if (ImGui.arrowButton("##down", imgui.flag.ImGuiDir.Down)) {
                    record(d.withMovedTransition(index, index + 1), "Move transition");
                    selectedTransition = index + 1;
                }
                ImGui.endDisabled();
                ImGui.sameLine(0f, 2f);
                if (ImGui.smallButton("x")) {
                    record(d.withoutTransition(index), "Delete transition");
                    selectedTransition = -1;
                }
                ImGui.popID();
            }
            ImGui.endTable();
        }
        if (ImGui.smallButton("Add transition")) {
            String from = selectedState != null ? selectedState : d.initial() != null ? d.initial() : "*";
            List<String> states = d.stateNames();
            String to = states.stream().filter(s -> !s.equals(from)).findFirst().orElse(from);
            record(d.withNewTransition(TransitionFields.of(from, to, null)), "Add transition");
            selectedTransition = all.size();
        }
        ImGui.sameLine();
        ImGui.textDisabled("Order breaks priority ties: the first valid one wins.");
        ImGui.endDisabled();
    }

    private void drawGraph(Host host, AsmDocument d) {
        if (ImGui.smallButton("Recenter")) {
            graph.recenter();
        }
        ImGui.sameLine();
        ImGui.textDisabled("Drag boxes to arrange (saved in the editor workspace); right-drag pans.");
        Set<Object> invalid = new HashSet<>();
        for (AnimationValidator.Problem p : problems) {
            String path = p.path();
            if (path.startsWith("transitions[")) {
                int end = path.indexOf(']');
                try {
                    invalid.add(Integer.parseInt(path.substring("transitions[".length(), end)));
                } catch (RuntimeException ignored) {
                    // not an indexed path
                }
            } else if (path.startsWith("states.")) {
                String rest = path.substring("states.".length());
                for (String s : d.stateNames()) {
                    if (rest.equals(s) || rest.startsWith(s + ".")) {
                        invalid.add(s);
                    }
                }
            }
        }
        String last = sim.lastTransition();
        if (last != null && !last.equals(lastSeenTransition)) {
            lastSeenTransition = last;
            graph.flash(transitionIndex(last), sim.state());
        }
        float h = Math.max(180f, ImGui.getContentRegionAvailY() * 0.42f);
        graph.draw("##graph", ImGui.getContentRegionAvailX(), h, d.stateNames(), d.initial(), d.transitions(),
                sim.state(), selectedState, selectedTransition, invalid, false,
                new AsmGraph.Listener() {
                    @Override
                    public void selectState(String state) {
                        selectedState = state;
                        selectedTransition = -1;
                        scrollToSelection = true;
                    }

                    @Override
                    public void selectTransition(int index) {
                        selectedTransition = index;
                        selectedState = null;
                        scrollToSelection = true;
                    }

                    @Override
                    public void moved(Map<String, float[]> positions) {
                        host.graphMoved(file, positions);
                    }
                });
    }

    /** {@code "a -> b (transitions[3])"} → 3; -1 for "initial" and "finished". */
    static int transitionIndex(String lastTransition) {
        int i = lastTransition.lastIndexOf("(transitions[");
        if (i < 0) {
            return -1;
        }
        try {
            return Integer.parseInt(lastTransition.substring(i + "(transitions[".length(),
                    lastTransition.indexOf(']', i)));
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private void drawSimulator(AsmDocument d) {
        ImGui.separator();
        ImGui.text("Simulator");
        ImGui.sameLine();
        ImGui.textDisabled("(the game's own state machine and animation systems)");
        drawPlayback();
        if (sim.error() != null) {
            error("Not running: " + sim.error());
        } else if (!problems.isEmpty() && sim.state() != null) {
            Theme.warning("Running the last valid version (the edited file has "
                    + "problems), as the game's hot reload does.");
        }
        float left = Math.min(300f, ImGui.getContentRegionAvailX() * 0.45f);
        if (ImGui.beginChild("##simParams", left, 0f, true)) {
            drawSimParameters(d);
            ImGui.separator();
            ImGui.text("State: " + (sim.state() == null ? "-" : sim.state()));
            ImGui.text(String.format(Locale.ROOT, "Time in state: %.2f s", sim.timeInState()));
            ImGui.text("Clip: " + (sim.clipName() == null ? "-" : sim.clipName()) + "  frame " + sim.frame()
                    + (sim.finished() ? " (finished)" : ""));
            ImGui.text(String.format(Locale.ROOT, "Clip speed: %.3f", sim.speed()));
            ImGui.textWrapped("Last: " + (sim.lastTransition() == null ? "-" : sim.lastTransition()));
            ImGui.separator();
            ImGui.text("Log");
            if (ImGui.beginChild("##simLog", 0f, 0f, false)) {
                List<String> log = sim.log();
                for (String line : log) {
                    ImGui.textUnformatted(line);
                }
                if (log.size() != logSize) {
                    ImGui.setScrollHereY(1f);
                    logSize = log.size();
                }
            }
            ImGui.endChild();
        }
        ImGui.endChild();
        ImGui.sameLine();
        if (ImGui.beginChild("##simPreview", 0f, 0f, false)) {
            drawFrameAndStrip(sim.clip(), Math.max(120f,
                    ImGui.getContentRegionAvailY() - ClipPreview.STRIP_THUMB - 40f));
        }
        ImGui.endChild();
    }

    private void drawSimParameters(AsmDocument d) {
        Map<String, String> params = d.parameters();
        if (params.isEmpty()) {
            ImGui.textDisabled("No parameters.");
        }
        for (Map.Entry<String, String> p : params.entrySet()) {
            String name = p.getKey();
            String type = p.getValue();
            ImGui.pushID("sim:" + name);
            String refused = null;
            switch (type) {
                case "bool" -> {
                    boolean v = sim.value(name, type) != 0f;
                    if (ImGui.checkbox(name, v)) {
                        refused = sim.set(name, type, v ? 0f : 1f);
                    }
                }
                case "trigger" -> {
                    if (ImGui.button(name)) {
                        refused = sim.trigger(name);
                    }
                    ImGui.sameLine();
                    ImGui.textDisabled("trigger");
                }
                case "int" -> {
                    int[] v = {(int) sim.value(name, type)};
                    ImGui.setNextItemWidth(120f);
                    if (ImGui.dragInt(name, v, 0.1f)) {
                        refused = sim.set(name, type, v[0]);
                    }
                }
                case "float" -> {
                    float[] v = {sim.value(name, type)};
                    ImGui.setNextItemWidth(120f);
                    if (ImGui.dragFloat(name, v, 0.02f, -100f, 100f, "%.2f")) {
                        refused = sim.set(name, type, v[0]);
                    }
                    ImGui.sameLine();
                    if (ImGui.smallButton("0")) {
                        refused = sim.set(name, type, 0f);
                    }
                }
                default -> ImGui.textDisabled(name + ": unknown type \"" + type + "\"");
            }
            if (refused != null) {
                status = refused;
            }
            ImGui.popID();
        }
    }

    static int color(float r, float g, float b, float a) {
        return (Math.round(a * 255f) << 24) | (Math.round(b * 255f) << 16) | (Math.round(g * 255f) << 8)
                | Math.round(r * 255f);
    }

    /** The file was closed: stop serving its edits. */
    public void close(AnimationAssets assets) {
        if (id != null && assets != null) {
            assets.remove(id);
        }
    }

    @Override
    public void dispose() {
        sim = null;
    }

    @Override
    public String toString() {
        return "AnimationPanel[" + Objects.toString(file) + "]";
    }
}
