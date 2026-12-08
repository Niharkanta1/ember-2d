package dev.ember2d.editor.prefab;

import dev.ember2d.core.Log;
import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.TypedFieldEditor;
import dev.ember2d.editor.scene.TypedFieldsPanel;
import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * The Prefabs panel and the Prefab Inspector (F-053) for one game: the prefab list with create, duplicate, rename and
 * delete; typed component editing with a per-prefab undo history; validation; and save. Built-in demos can be edited
 * but are never saved, and their file actions are off. The editor runs the Gradle tasks through {@link Host}.
 */
public final class PrefabPanel {

    private static final Log LOG = Log.get("editor.prefab");

    /** What the panel asks of the editor. */
    public interface Host {
        /** The game's component schema, or null when there is none yet. */
        ComponentSchemaDocument schema();

        /** Prefab files changed: run assetManifest (when {@code manifest}), tiledTypes and componentSchema. */
        void prefabFilesChanged(boolean manifest);

        /** Renames the prefab in the open scene as one unsaved undo step; returns the entities changed. */
        int renameInOpenScene(String from, String to);

        /** The scene file open in the editor (changed through {@link #renameInOpenScene}), or null. */
        Path openSceneFile();

        /** The user selected a prefab: show it in the Inspector. */
        void inspect();
    }

    private static final String NAME_POPUP = "Prefab ID##prefabName";
    private static final String DELETE_POPUP = "Delete Prefab##prefabDelete";
    private static final String CONFLICT_POPUP = "Prefab Changed on Disk##prefabConflict";

    private enum NameMode { NEW, DUPLICATE, RENAME }

    /** A list row: the version, or why the file cannot be read. */
    record Entry(String id, Integer version, String error) {
    }

    private static final class Open {
        final PrefabHistory history;
        FileTime modified;

        Open(PrefabDocument loaded, FileTime modified) {
            this.history = new PrefabHistory(loaded);
            this.modified = modified;
        }
    }

    private final PrefabStore store;
    private final String saveBlockedReason;
    private final Map<String, Open> open = new LinkedHashMap<>();
    private final Set<String> rawComponents = new HashSet<>();
    private final ImString filter = new ImString(256);
    private final ImString nameInput = new ImString(256);
    private final ImString componentInput = new ImString(128);
    private final ImString rawInput = new ImString(16384);
    private List<Entry> entries = List.of();
    private List<String> listProblems = List.of();
    private final List<String> referenceProblems = new ArrayList<>();
    private String selectedId;
    private String actionProblem;
    private String note;

    // dialogs
    private NameMode nameMode;
    private boolean openNamePopup;
    private boolean openDeletePopup;
    private boolean openConflictPopup;
    private List<PrefabReferences.PrefabUse> uses = List.of();
    private boolean rawActive;
    private String rawKey;

    // preview and validation caches
    private PrefabDocument previewSource;
    private EcsSceneDocument preview;
    private PrefabDocument checkedDocument;
    private ComponentSchemaDocument checkedSchema;
    private List<String> checked = List.of();

    /**
     * @param saveBlockedReason null when prefabs can be saved; otherwise why not (built-in demos), which also turns
     *                          the file actions off
     */
    public PrefabPanel(PrefabStore store, String saveBlockedReason) {
        this.store = Objects.requireNonNull(store, "store");
        this.saveBlockedReason = saveBlockedReason;
        refresh();
    }

    public PrefabStore store() {
        return store;
    }

    // ---- state ----

    /** Reads the prefab list again (versions and unreadable files); open prefabs keep their edits. */
    public void refresh() {
        List<Entry> list = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        try {
            for (String id : store.ids()) {
                Open o = open.get(id);
                if (o != null) {
                    list.add(new Entry(id, o.history.current().version(), null));
                    continue;
                }
                try {
                    list.add(new Entry(id, store.load(id).version(), null));
                } catch (IOException e) {
                    list.add(new Entry(id, null, e.getMessage()));
                    problems.add(e.getMessage());
                }
            }
        } catch (IOException e) {
            problems.add("Could not list the prefabs folder: " + e.getMessage());
        }
        entries = List.copyOf(list);
        problems.addAll(PrefabValidator.oldVersions(versions()));
        listProblems = List.copyOf(problems);
        if (selectedId != null && entries.stream().noneMatch(e -> e.id().equals(selectedId))) {
            selectedId = null;
        }
    }

    List<Entry> entries() {
        return entries;
    }

    private Map<String, Integer> versions() {
        Map<String, Integer> versions = new LinkedHashMap<>();
        for (Entry e : entries) {
            if (e.version() != null) {
                versions.put(e.id(), e.version());
            }
        }
        return versions;
    }

    public String selected() {
        return selectedId;
    }

    /** Selects a prefab (or none for null) without asking the Inspector to show it. */
    public void select(String id) {
        selectedId = id;
        actionProblem = null;
    }

    /** The selected prefab as edited, or null when none is selected or it cannot be read. */
    public PrefabDocument selectedDocument() {
        Open o = openSelected();
        return o == null ? null : o.history.current();
    }

    public boolean saveBlocked() {
        return saveBlockedReason != null;
    }

    /** Whether any prefab has unsaved changes. Built-in demos never count: they are never saved. */
    public boolean dirty() {
        return !dirtyIds().isEmpty();
    }

    public List<String> dirtyIds() {
        if (saveBlockedReason != null) {
            return List.of();
        }
        List<String> ids = new ArrayList<>();
        for (Map.Entry<String, Open> e : open.entrySet()) {
            if (e.getValue().history.dirty()) {
                ids.add(e.getKey());
            }
        }
        return ids;
    }

    private boolean dirty(String id) {
        Open o = open.get(id);
        return o != null && o.history.dirty();
    }

    /** Problems for the Problems panel: unreadable files, old versions, field problems, references and actions. */
    public List<String> problems(ComponentSchemaDocument schema) {
        List<String> all = new ArrayList<>();
        for (String p : listProblems) {
            all.add("Prefabs: " + p);
        }
        for (Open o : open.values()) {
            for (String p : PrefabValidator.validate(o.history.current(), schema)) {
                all.add("Prefab fields: " + p);
            }
        }
        for (String p : referenceProblems) {
            all.add("Prefab references: " + p);
        }
        if (actionProblem != null) {
            all.add("Prefabs: " + actionProblem);
        }
        return all;
    }

    /** The edited prefab as a one-entity scene at the origin, for the Prefab Preview (F-050 renderer); or null. */
    public EcsSceneDocument previewScene() {
        PrefabDocument document = selectedDocument();
        if (document == null) {
            return null;
        }
        if (document != previewSource) {
            Map<String, String> components = new LinkedHashMap<>(document.components());
            components.remove("Transform");   // the spawn position sets it
            try {
                preview = new EcsSceneDocument(List.of(new EcsSceneDocument.EntityDocument("prefab-preview",
                        document.id(), List.of(), null, 0f, 0f, components)));
            } catch (IllegalArgumentException e) {
                preview = EcsSceneDocument.empty();
            }
            previewSource = document;
        }
        return preview;
    }

    // ---- undo ----

    /** Typing into a field is one undo step until it loses focus (F-048). */
    public void closeStep() {
        for (Open o : open.values()) {
            o.history.closeStep();
        }
    }

    public boolean canUndo() {
        Open o = openSelected();
        return o != null && o.history.canUndo();
    }

    public boolean canRedo() {
        Open o = openSelected();
        return o != null && o.history.canRedo();
    }

    public String undoLabel() {
        Open o = openSelected();
        return o == null ? null : o.history.undoLabel();
    }

    public String redoLabel() {
        Open o = openSelected();
        return o == null ? null : o.history.redoLabel();
    }

    public void undo() {
        Open o = openSelected();
        if (o != null && o.history.undo() != null) {
            rawKey = null;
        }
    }

    public void redo() {
        Open o = openSelected();
        if (o != null && o.history.redo() != null) {
            rawKey = null;
        }
    }

    // ---- save ----

    /** Saves the selected prefab (Ctrl+S); returns null when saved or unchanged, else why not. */
    public String save(Host host) {
        return selectedId == null ? null : save(selectedId, host, false);
    }

    /** Saves every prefab with unsaved changes (exit prompt); returns false when one could not be saved. */
    public boolean saveAll(Host host) {
        boolean ok = true;
        for (String id : dirtyIds()) {
            ok &= save(id, host, true) == null;
        }
        return ok;
    }

    private String save(String id, Host host, boolean overwrite) {
        Open o = open.get(id);
        if (o == null || !o.history.dirty()) {
            return null;
        }
        if (saveBlockedReason != null) {
            return fail(saveBlockedReason);
        }
        PrefabDocument document = o.history.current();
        List<String> problems = PrefabValidator.validate(document, host.schema());
        if (!problems.isEmpty()) {
            return fail("Not saved: " + problems.get(0) + (problems.size() > 1
                    ? " (and " + (problems.size() - 1) + " more, see Problems)" : ""));
        }
        try {
            if (!overwrite && !Objects.equals(store.modified(id), o.modified)) {
                selectedId = id;
                openConflictPopup = true;
                return "The file changed on disk";
            }
            store.save(document);
            o.history.markSaved(document);
            o.modified = store.modified(id);
            LOG.info("Saved prefab " + PrefabStore.label(id));
        } catch (IOException e) {
            LOG.warn("Could not save prefab " + PrefabStore.label(id), e);
            return fail("Could not save " + PrefabStore.label(id) + ": " + e.getMessage());
        }
        actionProblem = null;
        refresh();
        host.prefabFilesChanged(false);
        return null;
    }

    private String fail(String problem) {
        actionProblem = problem;
        return problem;
    }

    // ---- list ----

    /** Draws the Prefabs window's contents. */
    public void drawList(Host host) {
        if (saveBlockedReason != null) {
            Theme.warning("Built-in demo: changes are never saved");
        }
        boolean files = saveBlockedReason == null;
        ImGui.beginDisabled(!files);
        if (ImGui.button("New...")) {
            startName(NameMode.NEW, "");
        }
        ImGui.sameLine();
        ImGui.beginDisabled(selectedId == null);
        if (ImGui.button("Duplicate...")) {
            startName(NameMode.DUPLICATE, selectedId + "-copy");
        }
        ImGui.sameLine();
        boolean selectedDirty = selectedId != null && dirty(selectedId);
        ImGui.beginDisabled(selectedDirty);
        if (ImGui.button("Rename...")) {
            startName(NameMode.RENAME, selectedId);
        }
        ImGui.sameLine();
        if (ImGui.button("Delete...")) {
            startDelete();
        }
        ImGui.endDisabled();
        if (selectedDirty) {
            ImGui.setItemTooltip("Save or revert the prefab first");
        }
        ImGui.endDisabled();
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.smallButton("Refresh")) {
            refresh();
        }
        ImGui.setNextItemWidth(-1f);
        ImGui.inputTextWithHint("##prefabFilter", "Filter by ID", filter);
        if (note != null) {
            ImGui.textDisabled(note);
        }
        ImGui.separator();
        if (ImGui.beginChild("##prefabList")) {
            String text = filter.get().trim().toLowerCase(java.util.Locale.ROOT);
            if (entries.isEmpty()) {
                ImGui.textDisabled("No prefabs yet (core/assets/prefabs). Use New...");
            } else if (!text.isEmpty()) {
                for (Entry e : entries) {
                    if (e.id().contains(text)) {
                        drawRow(e, e.id(), host);
                    }
                }
            } else {
                drawFolder("", entries, host);
            }
        }
        ImGui.endChild();
    }

    private void drawFolder(String prefix, List<Entry> list, Host host) {
        Map<String, List<Entry>> folders = new TreeMap<>();
        List<Entry> leaves = new ArrayList<>();
        for (Entry e : list) {
            String rest = e.id().substring(prefix.length());
            int slash = rest.indexOf('/');
            if (slash < 0) {
                leaves.add(e);
            } else {
                folders.computeIfAbsent(rest.substring(0, slash), k -> new ArrayList<>()).add(e);
            }
        }
        for (Map.Entry<String, List<Entry>> f : folders.entrySet()) {
            if (ImGui.treeNodeEx(f.getKey() + "##folder:" + prefix + f.getKey(), ImGuiTreeNodeFlags.DefaultOpen)) {
                drawFolder(prefix + f.getKey() + "/", f.getValue(), host);
                ImGui.treePop();
            }
        }
        for (Entry e : leaves) {
            drawRow(e, e.id().substring(prefix.length()), host);
        }
    }

    private void drawRow(Entry e, String label, Host host) {
        StringBuilder text = new StringBuilder(label);
        if (dirty(e.id())) {
            text.append(" *");
        }
        boolean error = e.error() != null || !validation(e.id(), host.schema()).isEmpty();
        boolean old = e.version() != null && e.version() < PrefabValidator.highest(versions());
        if (error) {
            text.append("  [error]");
        }
        if (old) {
            text.append("  [old v").append(e.version()).append(']');
        }
        if (error) {
            ImGui.pushStyleColor(imgui.flag.ImGuiCol.Text, 1f, 0.45f, 0.4f, 1f);
        }
        if (ImGui.selectable(text + "##prefab:" + e.id(), e.id().equals(selectedId))) {
            select(e.id());
            host.inspect();
        }
        if (error) {
            ImGui.popStyleColor();
        }
        if (e.error() != null) {
            ImGui.setItemTooltip(e.error());
        }
    }

    private List<String> validation(String id, ComponentSchemaDocument schema) {
        Open o = open.get(id);
        return o == null ? List.of() : PrefabValidator.validate(o.history.current(), schema);
    }

    // ---- inspector ----

    /** Draws the Inspector's contents for the selected prefab. */
    public void drawInspector(Host host) {
        if (selectedId == null) {
            ImGui.text("No prefab selected.");
            return;
        }
        ImGui.text("Prefab " + selectedId);
        ImGui.textDisabled(PrefabStore.label(selectedId));
        Open o;
        try {
            o = load(selectedId);
        } catch (IOException e) {
            Theme.error(e.getMessage());
            ImGui.textWrapped("The file breaks the runtime's prefab rules, so the editor will not change it. Fix it "
                    + "in a text editor, then press Refresh in the Prefabs panel.");
            return;
        }
        PrefabDocument document = o.history.current();
        ComponentSchemaDocument schema = host.schema();
        int highest = PrefabValidator.highest(versions());
        ImGui.text("Version " + document.version());
        if (document.version() < highest) {
            ImGui.sameLine();
            Theme.warning("older than version " + highest);
            ImGui.setItemTooltip("Other prefabs use version " + highest + ". The game loads this file only with a "
                    + "migration (PrefabLibrary.addMigration).");
        }
        if (saveBlockedReason != null) {
            Theme.warning("Built-in demo: changes are never saved");
        }
        List<String> problems = checked(document, schema);
        ImGui.beginDisabled(saveBlockedReason != null || !o.history.dirty() || !problems.isEmpty());
        if (ImGui.button("Save")) {
            save(host);
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(!o.history.dirty());
        boolean revert = ImGui.button("Revert");
        ImGui.endDisabled();
        if (revert) {
            revert(selectedId);
            return;
        }
        for (String p : problems) {
            Theme.error(p.substring(PrefabStore.label(selectedId).length() + 2));
        }
        if (actionProblem != null) {
            Theme.error(actionProblem);
        }
        ImGui.separator();
        ImGui.text("Components");
        if (schema == null) {
            ImGui.textDisabled("No component schema: fields are JSON.");
        }
        String selectedComponent = o.history.component();
        if (selectedComponent != null && !document.components().containsKey(selectedComponent)) {
            selectedComponent = null;
        }
        for (String type : document.components().keySet()) {
            if (ImGui.selectable(type + "##prefabComponent:" + type, type.equals(selectedComponent))) {
                o.history.select(type);
                selectedComponent = type;
                rawKey = null;
            }
        }
        if (document.components().isEmpty()) {
            ImGui.textDisabled("No components yet.");
        }
        drawAddComponent(o, document, schema);
        if (selectedComponent != null) {
            ImGui.separator();
            drawComponent(o, document, selectedComponent, schema);
            if (ImGui.button("Remove Component")) {
                o.history.record(document.removeComponent(selectedComponent), null,
                        "Remove " + selectedComponent, null);
                rawKey = null;
            }
        }
    }

    private void drawAddComponent(Open o, PrefabDocument document, ComponentSchemaDocument schema) {
        if (schema != null) {
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() * 0.5f);
            if (ImGui.beginCombo("##prefabComponentChoice", "Choose component")) {
                for (String name : schema.componentNames()) {
                    if (!document.components().containsKey(name) && ImGui.selectable(name)) {
                        componentInput.set(name);
                    }
                }
                ImGui.endCombo();
            }
            ImGui.sameLine();
        }
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() - ImGui.calcTextSize("Add Component").x
                - ImGui.getStyle().getFramePaddingX() * 2f - ImGui.getStyle().getItemSpacingX());
        ImGui.inputTextWithHint("##prefabNewComponent", "Component name", componentInput);
        ImGui.sameLine();
        if (ImGui.button("Add Component")) {
            String type = componentInput.get().trim();
            try {
                if (type.isEmpty()) {
                    throw new IllegalArgumentException("Enter a component name.");
                }
                o.history.record(document.addComponent(type), type, "Add " + type, null);
                componentInput.set("");
                actionProblem = null;
                rawKey = null;
            } catch (IllegalArgumentException e) {
                actionProblem = e.getMessage();
            }
        }
    }

    private void drawComponent(Open o, PrefabDocument document, String type, ComponentSchemaDocument schema) {
        Optional<ComponentSchemaDocument.ComponentTypeSchema> schemaType = schema == null
                ? Optional.empty() : schema.component(type);
        boolean raw = schemaType.isEmpty() || rawComponents.contains(type);
        ImGui.text(type);
        if (schemaType.isPresent()) {
            ImGui.sameLine();
            if (ImGui.smallButton(raw ? "Typed" : "Raw JSON")) {
                if (raw) {
                    rawComponents.remove(type);
                } else {
                    rawComponents.add(type);
                }
                rawKey = null;
            }
        }
        String payload = document.components().get(type);
        if (!raw) {
            try {
                TypedFieldsPanel.Edit edit = TypedFieldsPanel.draw(TypedFieldEditor.rows(schemaType.get(), payload,
                        null));
                if (edit != null) {
                    applyField(o, document, type, payload, edit);
                }
                return;
            } catch (IllegalArgumentException e) {
                Theme.warning(e.getMessage());
            }
        }
        String key = selectedId + "\u0000" + type;
        if (!rawActive && (!key.equals(rawKey) || !payload.equals(rawInput.get()))) {
            rawInput.set(payload);
            rawKey = key;
        }
        boolean changed = ImGui.inputTextMultiline("##prefabComponentJson", rawInput, -1f, 220f);
        rawActive = ImGui.isItemActive();
        if (changed) {
            try {
                o.history.record(document.updateComponent(type, rawInput.get()), type, "Edit " + type,
                        "raw:" + type);
                actionProblem = null;
            } catch (IllegalArgumentException e) {
                actionProblem = "Not applied: " + e.getMessage();
            }
        }
    }

    private void applyField(Open o, PrefabDocument document, String type, String payload, TypedFieldsPanel.Edit edit) {
        try {
            String updated = edit.removes()
                    ? TypedFieldEditor.reset(payload, edit.field())
                    : TypedFieldEditor.set(payload, edit.field(), edit.valueJson());
            PrefabDocument next = document.updateComponent(type, updated);
            if (edit.removes()) {
                o.history.record(next, type, "Reset " + type + "." + edit.field(), null);
            } else {
                o.history.record(next, type, "Edit " + type + "." + edit.field(),
                        "field:" + type + ":" + edit.field());
            }
            actionProblem = null;
        } catch (IllegalArgumentException e) {
            actionProblem = e.getMessage();
        }
    }

    private List<String> checked(PrefabDocument document, ComponentSchemaDocument schema) {
        if (document != checkedDocument || schema != checkedSchema) {
            checked = PrefabValidator.validate(document, schema);
            checkedDocument = document;
            checkedSchema = schema;
        }
        return checked;
    }

    private Open openSelected() {
        if (selectedId == null) {
            return null;
        }
        try {
            return load(selectedId);
        } catch (IOException e) {
            return null;
        }
    }

    private Open load(String id) throws IOException {
        Open o = open.get(id);
        if (o == null) {
            o = new Open(store.load(id), store.modified(id));
            open.put(id, o);
        }
        return o;
    }

    /** Records an edit of a prefab as one undo step, as the Inspector does (also used by tests). */
    void edit(String id, PrefabDocument after, String label) throws IOException {
        load(id).history.record(after, null, label, null);
    }

    private void revert(String id) {
        open.remove(id);
        rawKey = null;
        actionProblem = null;
        refresh();
    }

    // ---- file actions ----

    private void startName(NameMode mode, String initial) {
        nameMode = mode;
        nameInput.set(initial);
        uses = List.of();
        if (mode == NameMode.RENAME) {
            findUses();
        }
        openNamePopup = true;
    }

    private void startDelete() {
        findUses();
        openDeletePopup = true;
    }

    private void findUses() {
        try {
            uses = PrefabReferences.find(store.assetsDir(), selectedId);
        } catch (IOException e) {
            uses = List.of();
            actionProblem = "Could not search for uses of " + selectedId + ": " + e.getMessage();
        }
    }

    /** Draws the panel's dialogs; called every frame outside any window. */
    public void drawDialogs(Host host) {
        if (openNamePopup) {
            ImGui.openPopup(NAME_POPUP);
            openNamePopup = false;
        }
        if (openDeletePopup) {
            ImGui.openPopup(DELETE_POPUP);
            openDeletePopup = false;
        }
        if (openConflictPopup) {
            ImGui.openPopup(CONFLICT_POPUP);
            openConflictPopup = false;
        }
        drawNameDialog(host);
        drawDeleteDialog(host);
        drawConflictDialog(host);
    }

    private void drawNameDialog(Host host) {
        if (!ImGui.beginPopupModal(NAME_POPUP, ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        String title = switch (nameMode) {
            case NEW -> "New prefab";
            case DUPLICATE -> "Duplicate " + selectedId + " as";
            case RENAME -> "Rename " + selectedId + " to";
        };
        ImGui.text(title);
        ImGui.setNextItemWidth(ImGui.getFontSize() * 22f);
        if (ImGui.isWindowAppearing()) {
            ImGui.setKeyboardFocusHere();
        }
        ImGui.inputTextWithHint("##prefabId", "enemies/slime", nameInput);
        String id = nameInput.get().trim();
        String problem = PrefabStore.idProblem(id);
        if (problem == null && entries.stream().anyMatch(e -> e.id().equals(id))) {
            problem = PrefabStore.label(id) + " already exists.";
        }
        ImGui.textDisabled("File: " + (problem == null ? PrefabStore.label(id) : "-"));
        if (problem != null) {
            Theme.error(problem);
        }
        if (nameMode == NameMode.RENAME) {
            drawUses("Scene entities are renamed; map objects are listed in Problems to fix in Tiled.");
        }
        ImGui.beginDisabled(problem != null);
        if (ImGui.button(nameMode == NameMode.RENAME ? "Rename" : "Create")) {
            runNameAction(id, host);
            ImGui.closeCurrentPopup();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    private void runNameAction(String id, Host host) {
        try {
            switch (nameMode) {
                case NEW -> store.create(id, PrefabValidator.highest(versions()));
                case DUPLICATE -> store.duplicate(selectedId, id);
                case RENAME -> rename(selectedId, id, host);
            }
            actionProblem = null;
            selectedId = id;
            refresh();
            host.inspect();
            host.prefabFilesChanged(true);
        } catch (IOException e) {
            actionProblem = e.getMessage();
            refresh();
        }
    }

    private void rename(String from, String to, Host host) throws IOException {
        store.rename(from, to);
        Open o = open.remove(from);
        if (o != null) {
            o.history.renamed(to);
            o.modified = store.modified(to);
            open.put(to, o);
        }
        referenceProblems.clear();
        int inScene = host.renameInOpenScene(from, to);
        List<Path> scenes = PrefabReferences.renameInScenes(store.assetsDir(), from, to, host.openSceneFile());
        for (PrefabReferences.PrefabUse use : uses) {
            if (use.map()) {
                referenceProblems.add(use.file() + " " + use.where() + " still uses \"" + from + "\"; change its "
                        + "class to \"" + to + "\" in Tiled");
            }
        }
        note = "Renamed " + from + " to " + to + ": " + inScene + " entities in the open scene (unsaved), "
                + scenes.size() + " other scene file(s) updated.";
    }

    private void drawDeleteDialog(Host host) {
        if (!ImGui.beginPopupModal(DELETE_POPUP, ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        ImGui.text("Move " + PrefabStore.label(selectedId) + " to the Recycle Bin?");
        drawUses("These uses stay and are listed in Problems.");
        if (ImGui.button("Move to Recycle Bin")) {
            String id = selectedId;
            try {
                store.delete(id);
                open.remove(id);
                referenceProblems.clear();
                for (PrefabReferences.PrefabUse use : uses) {
                    referenceProblems.add(use.file() + " " + use.where() + " uses the deleted prefab \"" + id + "\"");
                }
                selectedId = null;
                actionProblem = null;
                note = "Moved " + PrefabStore.label(id) + " to the Recycle Bin.";
                refresh();
                host.prefabFilesChanged(true);
            } catch (IOException e) {
                actionProblem = "Could not delete " + PrefabStore.label(id) + ": " + e.getMessage();
            }
            ImGui.closeCurrentPopup();
        }
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    private void drawUses(String hint) {
        if (uses.isEmpty()) {
            ImGui.textDisabled("Not used by any scene or map.");
            return;
        }
        ImGui.text("Used by:");
        for (PrefabReferences.PrefabUse use : uses) {
            ImGui.bulletText(use.file() + ": " + use.where());
        }
        ImGui.textDisabled(hint);
    }

    private void drawConflictDialog(Host host) {
        if (!ImGui.beginPopupModal(CONFLICT_POPUP, ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        ImGui.text(PrefabStore.label(selectedId) + " changed on disk since the editor read it.");
        if (ImGui.button("Overwrite")) {
            save(selectedId, host, true);
            ImGui.closeCurrentPopup();
        }
        ImGui.sameLine();
        if (ImGui.button("Reload (lose edits)")) {
            revert(selectedId);
            ImGui.closeCurrentPopup();
        }
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    /** A note under the list (a task waiting for the game to stop, the last rename); null to clear it. */
    public void note(String text) {
        note = text;
    }
}
