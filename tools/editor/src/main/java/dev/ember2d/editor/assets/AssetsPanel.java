package dev.ember2d.editor.assets;

import dev.ember2d.editor.ui.Icons;
import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.ImGuiListClipper;
import imgui.ImGuiTableColumnSortSpecs;
import imgui.ImGuiTableSortSpecs;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiSortDirection;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * The Assets panel, the Asset Preview panel and the Import dialog for one game (F-054). Built-in demos can be browsed
 * and previewed; Import and Update Manifest are off for them.
 */
public final class AssetsPanel {

    /** What the panel asks of the editor. */
    public interface Host {
        /** Opens a map, clip set, state machine, autotile table or prefab in its own tab or panel. */
        void open(AssetItem item, OpenTarget target);

        /** Whether a Gradle task (or the game) is running, so no task can start. */
        boolean tasksBusy();

        /** Runs {@code assetManifest} for the game. */
        void updateManifest();

        /** Opens the user of a reference: a scene entity, a prefab, a map, an animation, or a file here (F-055). */
        void openUser(Opener opener);

        /** Why a rename cannot run now (unsaved documents, a running task, the file open in a tab), or null. */
        String renameBlocked(AssetItem item);

        /** After a rename wrote files, so open documents can reload (F-055). */
        void renamed(AssetRename.Plan plan, AssetRename.Result result);

        /** Shows the Assets and Asset Preview windows. */
        void showAssets();
    }

    /** Where a file that is not previewed here opens. */
    public enum OpenTarget {
        MAP, ANIMATION, AUTOTILE, PREFAB, MATERIAL, PARTICLE, UI_LAYOUT, SCENE, INPUT, LEVEL_GRAPH, ROOM_SET,
        /** F-076: a pinned level ({@code *.level.json}), edited in a Map tab. */
        PINNED_LEVEL,
        /** F-082: a Tiled world ({@code *.world}), arranged in a World tab. */
        WORLD,
        /** F-064: a sound or music asset, shown in the Audio panel (it is still previewed here). */
        AUDIO
    }

    /** Where {@code item} opens, or null when the Asset Preview shows it. */
    public static OpenTarget openTarget(AssetItem item) {
        return switch (AssetPreviews.kindOf(item)) {
            case MAP -> OpenTarget.MAP;
            case ANIMATION -> OpenTarget.ANIMATION;
            case AUTOTILE -> OpenTarget.AUTOTILE;
            case PREFAB -> OpenTarget.PREFAB;
            case MATERIAL -> OpenTarget.MATERIAL;
            case PARTICLE -> OpenTarget.PARTICLE;   // F-061: previewed here, edited in a Particle tab
            case UI_LAYOUT -> OpenTarget.UI_LAYOUT;   // F-062
            case SCENE -> OpenTarget.SCENE;   // F-070
            case INPUT -> OpenTarget.INPUT;   // F-063
            case LEVEL_GRAPH -> OpenTarget.LEVEL_GRAPH;   // F-075
            case ROOM_SET -> OpenTarget.ROOM_SET;   // F-074
            case PINNED_LEVEL -> OpenTarget.PINNED_LEVEL;   // F-076
            case WORLD -> OpenTarget.WORLD;   // F-082
            default -> null;
        };
    }

    private static final String IMPORT_POPUP = "Import Assets##assetImport";
    private static final String RENAME_POPUP = "Rename / Move Asset##assetRename";

    private final Path assetsDir;
    private final String writeBlockedReason;
    private final Function<AssetItem, AssetPreview> opener;
    private final PreviewSlot slot = new PreviewSlot();
    private final ImString filter = new ImString(256);
    private final ImString importFolder = new ImString(512);
    private final ImString importPaths = new ImString(4096);
    private final Deque<List<Path>> drops = new ArrayDeque<>();
    private AssetIndex index;
    private AssetReferenceIndex refs = AssetReferenceIndex.empty();
    private long selectedBytes = -1;
    private String typeFilter = "";
    private boolean tableView;
    private String selectedPath;
    private String selectedFolder = "";
    private int sortColumn;
    private boolean sortDescending;
    private String note;

    // import dialog
    private boolean openImport;
    private final List<Path> importSources = new ArrayList<>();
    private List<ImportPlan.ImportStep> importSteps = List.of();
    private final Map<String, ImportPlan.Choice> choices = new LinkedHashMap<>();
    private String importProblem;
    private ImportPlan.Result importResult;

    // rename dialog (F-055)
    private AssetItem renaming;
    private boolean openRename;
    private final ImString renamePath = new ImString(512);
    private final ImString renameId = new ImString(256);
    private String lastSuggestedId;
    private AssetRename.Plan renamePlan;
    private AssetRename.Result renameResult;

    /**
     * @param writeBlockedReason null when files may be written; else why not (built-in demos)
     */
    public AssetsPanel(Path assetsDir, String writeBlockedReason) {
        this(assetsDir, writeBlockedReason, item -> AssetPreviews.open(item, assetsDir));
    }

    AssetsPanel(Path assetsDir, String writeBlockedReason, Function<AssetItem, AssetPreview> opener) {
        this.assetsDir = Objects.requireNonNull(assetsDir, "assetsDir");
        this.writeBlockedReason = writeBlockedReason;
        this.opener = opener;
        refresh();
    }

    // ---- state ----

    /** Reads the folder, the manifest and the references again, and closes the preview (the file may have changed). */
    public void refresh() {
        rescan();
        slot.dispose();
    }

    /**
     * Reads the folder, manifest and references again after a save (F-055); keeps the preview open unless the selected
     * file changed size or went away.
     */
    public void refreshQuietly() {
        long before = selectedBytes;
        rescan();
        AssetItem item = selectedPath == null ? null : index.item(selectedPath);
        if (item == null || item.bytes() != before) {
            slot.dispose();
        }
    }

    private void rescan() {
        try {
            index = AssetIndex.scan(assetsDir);
        } catch (IOException e) {
            index = AssetIndex.empty(assetsDir, "Could not read " + assetsDir + ": " + e.getMessage());
        }
        refs = AssetReferenceIndex.build(assetsDir, index, refs);
        if (selectedPath != null && index.item(selectedPath) == null) {
            selectedPath = null;
        }
        AssetItem item = selectedPath == null ? null : index.item(selectedPath);
        selectedBytes = item == null ? -1 : item.bytes();
    }

    /** The current asset index. */
    public AssetIndex assets() {
        return index;
    }

    /** The current reference index (F-055). */
    public AssetReferenceIndex references() {
        return refs;
    }

    AssetIndex index() {
        return index;
    }

    /** Problems for the Problems panel: missing files and manifest errors. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        for (String p : index.problems()) {
            out.add("Assets: " + p);
        }
        if (importResult != null && importResult.failure() != null) {
            out.add("Import: " + importResult.failure());
        }
        return out;
    }

    public boolean writeBlocked() {
        return writeBlockedReason != null;
    }

    public String selected() {
        return selectedPath;
    }

    /** The listed file at {@code path}, or null. */
    public AssetItem item(String path) {
        return index.item(path);
    }

    /** Selects a file (or nothing for null); the preview opens on the next draw. */
    public void select(String path) {
        selectedPath = path;
        AssetItem item = path == null ? null : index.item(path);
        if (item != null) {
            selectedFolder = item.folder();
        }
        selectedBytes = item == null ? -1 : item.bytes();
    }

    /** The listed file with manifest ID {@code id}, or null. */
    public AssetItem itemById(String id) {
        for (AssetItem i : index.items()) {
            if (id.equals(i.id()) && i.status() != AssetStatus.NOT_IN_MANIFEST) {
                return i;
            }
        }
        return null;
    }

    /** The preview of the selected file, opened now if needed (the preview panel draws it). */
    AssetPreview preview() {
        AssetItem item = selectedPath == null ? null : index.item(selectedPath);
        if (item == null || item.status() == AssetStatus.MISSING_FILE
                || AssetPreviews.kindOf(item).opensElsewhere()) {
            slot.dispose();
            return null;
        }
        return slot.show(item.path(), () -> opener.apply(item));
    }

    /** Files dropped on the editor window (queued; the dialog opens on the next frame). */
    public void filesDropped(List<Path> files) {
        drops.add(List.copyOf(files));
    }

    /** File › Import Assets…: the dialog with a path field, into the selected folder. */
    public void startImport() {
        startImport(List.of());
    }

    private void startImport(List<Path> files) {
        if (writeBlockedReason != null) {
            note = writeBlockedReason;
            return;
        }
        importSources.clear();
        importSources.addAll(files);
        importFolder.set(selectedFolder);
        importPaths.set("");
        importResult = null;
        choices.clear();
        replan();
        openImport = true;
    }

    private void replan() {
        importProblem = null;
        importSteps = List.of();
        try {
            importSteps = ImportPlan.plan(assetsDir, importSources, importFolder.get());
            for (ImportPlan.ImportStep step : importSteps) {
                if (step.clash()) {
                    choices.putIfAbsent(step.target(), ImportPlan.Choice.SKIP);
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            importProblem = e.getMessage();
        }
    }

    /** Disposes the preview. */
    public void dispose() {
        slot.dispose();
    }

    // ---- browser ----

    /** Draws the Assets window's contents. */
    public void drawBrowser(Host host) {
        if (writeBlockedReason != null) {
            Theme.warning("Built-in demo: files are never changed");
        }
        if (ImGui.smallButton("Refresh")) {
            refresh();
        }
        ImGui.sameLine();
        if (ImGui.radioButton("Folders", !tableView)) {
            tableView = false;
        }
        ImGui.sameLine();
        if (ImGui.radioButton("Manifest", tableView)) {
            tableView = true;
        }
        ImGui.sameLine();
        ImGui.beginDisabled(writeBlockedReason != null);
        if (ImGui.smallButton("Import...")) {
            startImport();
        }
        ImGui.endDisabled();
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() * 0.6f);
        ImGui.inputTextWithHint("##assetFilter", "Filter: path or id", filter);
        ImGui.sameLine();
        ImGui.setNextItemWidth(-1f);
        if (ImGui.beginCombo("##assetType", typeFilter.isEmpty() ? "All types" : typeFilter)) {
            if (ImGui.selectable("All types", typeFilter.isEmpty())) {
                typeFilter = "";
            }
            for (String type : index.types()) {
                if (ImGui.selectable(type, type.equals(typeFilter))) {
                    typeFilter = type;
                }
            }
            ImGui.endCombo();
        }
        int missing = index.notInManifest();
        if (missing > 0) {
            Theme.warning(missing + " file(s) not in the manifest");
            ImGui.sameLine();
            ImGui.beginDisabled(writeBlockedReason != null || host.tasksBusy());
            if (ImGui.smallButton("Update Manifest")) {
                host.updateManifest();
            }
            ImGui.endDisabled();
        }
        if (note != null) {
            ImGui.textDisabled(note);
        }
        ImGui.separator();
        List<AssetItem> items = index.filter(filter.get(), typeFilter);
        if (ImGui.beginChild("##assetList")) {
            if (items.isEmpty()) {
                ImGui.textDisabled(index.items().isEmpty() ? "No files in core/assets." : "No matching files.");
            } else if (tableView) {
                drawTable(items, host);
            } else {
                drawFolder("", items, host);
            }
        }
        ImGui.endChild();
    }

    private void drawFolder(String prefix, List<AssetItem> items, Host host) {
        Map<String, List<AssetItem>> folders = new TreeMap<>();
        List<AssetItem> leaves = new ArrayList<>();
        for (AssetItem item : items) {
            String rest = item.path().substring(prefix.length());
            int slash = rest.indexOf('/');
            if (slash < 0) {
                leaves.add(item);
            } else {
                folders.computeIfAbsent(rest.substring(0, slash), k -> new ArrayList<>()).add(item);
            }
        }
        for (Map.Entry<String, List<AssetItem>> f : folders.entrySet()) {
            String folder = prefix + f.getKey() + "/";
            int flags = ImGuiTreeNodeFlags.OpenOnArrow | ImGuiTreeNodeFlags.OpenOnDoubleClick
                    | (folder.equals(selectedFolder) && selectedPath == null ? ImGuiTreeNodeFlags.Selected : 0);
            boolean open = ImGui.treeNodeEx(Icons.label(Icons.FOLDER, f.getKey()) + "  (" + f.getValue().size()
                    + ")##folder:" + folder, flags);
            if (ImGui.isItemClicked() && !ImGui.isItemToggledOpen()) {
                selectedFolder = folder;
                selectedPath = null;
            }
            if (open) {
                drawFolder(folder, f.getValue(), host);
                ImGui.treePop();
            }
        }
        for (AssetItem item : leaves) {
            drawRow(item, item.name(), host);
        }
    }

    private void drawRow(AssetItem item, String label, Host host) {
        String mark = switch (item.status()) {
            case NOT_IN_MANIFEST -> item.id() == null ? "   not in manifest" : "   not in manifest (" + item.type()
                    + " " + item.id() + ")";
            case MISSING_FILE -> "   missing file";
            case LOADED_BY_OTHER -> "   loaded by " + item.loadedBy();
            default -> "";
        };
        boolean colored = item.status() != AssetStatus.OK;
        if (item.status() == AssetStatus.MISSING_FILE) {
            Theme.pushText(Theme.palette().error());
        } else if (item.status() == AssetStatus.NOT_IN_MANIFEST) {
            Theme.pushText(Theme.palette().warning());
        } else if (colored) {
            ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getStyle().getColor(ImGuiCol.TextDisabled));
        }
        if (ImGui.selectable(Icons.label(Icons.forAsset(item.type(), item.path()), label) + mark + "##asset:"
                + item.path(), item.path().equals(selectedPath))) {
            select(item.path());
        }
        if (AssetPreviews.kindOf(item) == AssetPreviews.Kind.INPUT && ImGui.isItemHovered()
                && ImGui.isMouseDoubleClicked(0) && item.status() != AssetStatus.MISSING_FILE) {
            host.open(item, OpenTarget.INPUT);   // F-063: double-click opens the Input tab
        }
        if (colored) {
            ImGui.popStyleColor();
        }
        if (item.id() != null && item.status() == AssetStatus.OK) {
            ImGui.setItemTooltip(item.id() + "  (" + item.type() + ", " + String.join(", ", item.groups()) + ")");
        }
        drawContextMenu(item, host);
    }

    private void drawContextMenu(AssetItem item, Host host) {
        if (!ImGui.beginPopupContextItem("##assetMenu:" + item.path())) {
            return;
        }
        if (ImGui.menuItem("Copy id", "", false, item.id() != null)) {
            ImGui.setClipboardText(item.id());
        }
        if (ImGui.menuItem("Copy path")) {
            ImGui.setClipboardText(item.path());
        }
        boolean exists = item.status() != AssetStatus.MISSING_FILE;
        if (ImGui.menuItem("Reveal in Explorer", "", false, exists)) {
            desktop(assetsDir.resolve(item.path()).getParent());
        }
        if (ImGui.menuItem("Open with System App", "", false, exists)) {
            desktop(assetsDir.resolve(item.path()));
        }
        AssetPreviews.Kind kind = AssetPreviews.kindOf(item);
        if ((kind.opensElsewhere() || kind == AssetPreviews.Kind.PARTICLE)
                && ImGui.menuItem(openLabel(kind), "", false, exists)) {
            host.open(item, openTarget(item));
        }
        ImGui.separator();
        String blocked = writeBlockedReason != null ? writeBlockedReason : AssetRename.unsupported(item);
        if (blocked == null) {
            blocked = host.renameBlocked(item);
        }
        if (ImGui.menuItem("Rename / Move...", "", false, blocked == null)) {
            startRename(item);
        }
        if (blocked != null && ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled)) {
            ImGui.setTooltip(blocked);
        }
        ImGui.endPopup();
    }

    private void desktop(Path path) {
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                note = "This desktop cannot open files from Java.";
                return;
            }
            Desktop.getDesktop().open(path.toFile());
        } catch (IOException | RuntimeException e) {
            note = "Could not open " + path + ": " + e.getMessage();
        }
    }

    private void drawTable(List<AssetItem> items, Host host) {
        int flags = ImGuiTableFlags.Sortable | ImGuiTableFlags.RowBg | ImGuiTableFlags.Resizable
                | ImGuiTableFlags.ScrollY | ImGuiTableFlags.BordersInnerV;
        if (!ImGui.beginTable("##assetTable", 5, flags)) {
            return;
        }
        ImGui.tableSetupScrollFreeze(0, 1);
        ImGui.tableSetupColumn("ID", ImGuiTableColumnFlags.DefaultSort);
        ImGui.tableSetupColumn("Type");
        ImGui.tableSetupColumn("Group");
        ImGui.tableSetupColumn("Path");
        ImGui.tableSetupColumn("Status");
        ImGui.tableHeadersRow();
        ImGuiTableSortSpecs specs = ImGui.tableGetSortSpecs();
        if (specs != null && specs.getSpecsCount() > 0) {
            ImGuiTableColumnSortSpecs spec = specs.getSpecs()[0];
            sortColumn = spec.getColumnIndex();
            sortDescending = spec.getSortDirection() == ImGuiSortDirection.Descending;
            specs.setSpecsDirty(false);
        }
        List<AssetItem> rows = sorted(items, sortColumn, sortDescending);
        ImGuiListClipper clipper = new ImGuiListClipper();
        clipper.begin(rows.size());
        while (clipper.step()) {
            for (int i = clipper.getDisplayStart(); i < clipper.getDisplayEnd(); i++) {
            AssetItem item = rows.get(i);
            ImGui.tableNextRow();
            ImGui.tableNextColumn();
            drawRow(item, item.id() == null ? "-" : item.id(), host);
            ImGui.tableNextColumn();
            ImGui.text(item.type() == null ? "" : item.type());
            ImGui.tableNextColumn();
            ImGui.text(String.join(", ", item.groups()));
            ImGui.tableNextColumn();
            ImGui.text(item.path());
            ImGui.tableNextColumn();
            ImGui.text(item.status().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
            }
        }
        clipper.end();
        clipper.destroy();
        ImGui.endTable();
    }

    /** The rows sorted by a table column (0 ID, 1 type, 2 group, 3 path, 4 status), nulls last, then by path. */
    static List<AssetItem> sorted(List<AssetItem> items, int column, boolean descending) {
        Function<AssetItem, String> key = switch (column) {
            case 1 -> AssetItem::type;
            case 2 -> i -> i.groups().isEmpty() ? null : i.groups().get(0);
            case 3 -> AssetItem::path;
            case 4 -> i -> i.status().name();
            default -> AssetItem::id;
        };
        Comparator<AssetItem> byKey = Comparator.comparing(key, Comparator.nullsLast(Comparator.naturalOrder()));
        if (descending) {
            byKey = Comparator.comparing(key, Comparator.nullsLast(Comparator.<String>reverseOrder()));
        }
        return items.stream().sorted(byKey.thenComparing(AssetItem::path)).toList();
    }

    // ---- preview ----

    /** Draws the Asset Preview window's contents. */
    public void drawPreview(Host host) {
        AssetItem item = selectedPath == null ? null : index.item(selectedPath);
        if (item == null) {
            ImGui.textDisabled("Select a file in the Assets panel.");
            return;
        }
        ImGui.text(item.path());
        String info = (item.id() == null ? "" : item.id() + "   ") + (item.type() == null ? "" : item.type() + "   ")
                + (item.groups().isEmpty() ? "" : "group " + String.join(", ", item.groups()) + "   ")
                + size(item.bytes());
        ImGui.textDisabled(info);
        switch (item.status()) {
            case NOT_IN_MANIFEST -> Theme.warning("Not in the manifest"
                    + (item.id() == null ? "" : ": Update Manifest adds it as " + item.type() + " " + item.id()));
            case MISSING_FILE -> {
                Theme.error("The manifest lists this file, but it does not exist.");
                return;
            }
            case LOADED_BY_OTHER -> ImGui.textDisabled("Loaded by " + item.loadedBy() + "; needs no entry of its own.");
            default -> {
            }
        }
        drawUsedBy(item, host);
        AssetPreviews.Kind kind = AssetPreviews.kindOf(item);
        if (kind.opensElsewhere()) {
            ImGui.separator();
            if (ImGui.button(openLabel(kind))) {
                host.open(item, openTarget(item));
            }
            return;
        }
        ImGui.separator();
        if (kind == AssetPreviews.Kind.PARTICLE && ImGui.button(openLabel(kind))) {   // F-061
            host.open(item, openTarget(item));
        }
        if ((kind == AssetPreviews.Kind.SOUND || kind == AssetPreviews.Kind.MUSIC) && item.id() != null
                && item.status() == AssetStatus.OK && ImGui.button("Open in Audio panel")) {   // F-064
            host.open(item, OpenTarget.AUDIO);
        }
        AssetPreview preview = preview();
        if (preview != null) {
            preview.draw(Math.max(1f, ImGui.getContentRegionAvailX()), Math.max(1f, ImGui.getContentRegionAvailY()));
        }
    }

    private void drawUsedBy(AssetItem item, Host host) {
        List<AssetRef> users = new ArrayList<>();
        if (item.id() != null && item.status() != AssetStatus.NOT_IN_MANIFEST) {
            users.addAll(refs.usersOf(item.id()));
        }
        users.addAll(refs.usersOfFile(item.path()));
        if (users.isEmpty()) {
            ImGui.textDisabled(item.status() == AssetStatus.OK ? "No data file uses it. Code may still load it by ID."
                    : "No data file uses it.");
            return;
        }
        if (!ImGui.treeNodeEx("Used by (" + users.size() + ")##usedBy", ImGuiTreeNodeFlags.DefaultOpen)) {
            return;
        }
        float height = Math.min(users.size(), 8) * ImGui.getTextLineHeightWithSpacing() + 4f;
        if (ImGui.beginChild("##usedByList", 0f, height)) {
            for (int i = 0; i < users.size(); i++) {
                AssetRef r = users.get(i);
                String text = r.location() + (r.region() == null ? "" : "  (" + r.region() + ")")
                        + (r.state() == AssetRef.State.MISSING_REGION ? "  - region missing" : "");
                if (ImGui.selectable(text + "##user" + i)) {
                    host.openUser(r.opener());
                }
            }
        }
        ImGui.endChild();
        ImGui.treePop();
    }

    /**
     * Draws a "Uses" list (F-055) for the Inspector: each reference with its state; clicking selects the asset here and
     * shows the Assets windows.
     */
    public void drawUses(List<AssetRef> uses, Host host) {
        if (uses.isEmpty()) {
            return;
        }
        ImGui.separator();
        if (!ImGui.treeNodeEx("Uses (" + uses.size() + ")##uses", ImGuiTreeNodeFlags.DefaultOpen)) {
            return;
        }
        for (int i = 0; i < uses.size(); i++) {
            AssetRef r = uses.get(i);
            String where = r.location().contains(" · ") ? r.location().substring(r.location().lastIndexOf(" · ") + 3)
                    : r.location();
            String target = r.target() + (r.region() == null ? "" : "/" + r.region());
            String state = switch (r.state()) {
                case OK -> "";
                case MISSING_ID -> "  - not in the manifest";
                case MISSING_REGION -> "  - no such region";
                case MISSING_FILE -> "  - file missing";
            };
            boolean bad = r.state() != AssetRef.State.OK;
            if (bad) {
                Theme.pushText(Theme.palette().error());
            }
            if (ImGui.selectable(where + ": " + target + state + "##use" + i)) {
                AssetItem item = r.kind() == RefKind.FILE_PATH ? index.item(r.target()) : itemById(r.target());
                if (item == null && r.kind() == RefKind.PREFAB) {
                    item = index.item("prefabs/" + r.target() + ".json");
                }
                if (item != null) {
                    select(item.path());
                    host.showAssets();
                }
            }
            if (bad) {
                ImGui.popStyleColor();
            }
        }
        ImGui.treePop();
    }

    static String openLabel(AssetPreviews.Kind kind) {
        return switch (kind) {
            case MAP -> "Open in Map tab";
            case ANIMATION -> "Open in Animation tab";
            case AUTOTILE -> "Open in Autotile tab";
            case PREFAB -> "Show in Prefabs";
            case MATERIAL -> "Open in Material tab";
            case PARTICLE -> "Edit in Particle tab";
            case UI_LAYOUT -> "Open in UI Layout tab";
            case SCENE -> "Open in World";
            case INPUT -> "Open in Input tab";
            case LEVEL_GRAPH -> "Open in Level Graph tab";
            case ROOM_SET -> "Open in Room Set tab";
            case PINNED_LEVEL -> "Open as Pinned Level";
            case WORLD -> "Open in World tab";
            default -> "Open";
        };
    }

    static String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0);
        }
        return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    // ---- import ----

    /** Draws the Import dialog; called every frame outside any window. */
    public void drawDialogs(Host host) {
        drawRenameDialog(host);
        if (!drops.isEmpty()) {
            List<Path> dropped = drops.poll();
            if (!ImGui.isPopupOpen(IMPORT_POPUP)) {
                startImport(dropped);
            }
        }
        if (openImport) {
            ImGui.openPopup(IMPORT_POPUP);
            openImport = false;
        }
        ImGui.setNextWindowSize(ImGui.getFontSize() * 40f, 0f, imgui.flag.ImGuiCond.Appearing);
        if (!ImGui.beginPopupModal(IMPORT_POPUP, ImGuiWindowFlags.None)) {
            return;
        }
        if (importResult != null) {
            drawImportResult(host);
            ImGui.endPopup();
            return;
        }
        ImGui.text("Copy files into core/assets/");
        ImGui.setNextItemWidth(-1f);
        if (ImGui.inputTextWithHint("##importFolder", "folder, for example gfx/ (empty: the assets root)",
                importFolder)) {
            replan();
        }
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() - ImGui.calcTextSize("Add").x
                - ImGui.getStyle().getFramePaddingX() * 2f - ImGui.getStyle().getItemSpacingX());
        ImGui.inputTextWithHint("##importPaths", "or paste full paths of files or folders, separated by ;",
                importPaths);
        ImGui.sameLine();
        if (ImGui.button("Add")) {
            addPaths(importPaths.get());
            importPaths.set("");
        }
        ImGui.textDisabled("Tip: drop files or folders on the editor window.");
        if (importProblem != null) {
            Theme.error(importProblem);
        }
        ImGui.separator();
        if (importSteps.isEmpty()) {
            ImGui.textDisabled("No files yet.");
        }
        float listHeight = Math.min(300f, ImGui.getTextLineHeightWithSpacing() * (importSteps.size() + 1) + 8f);
        if (!importSteps.isEmpty() && ImGui.beginChild("##importSteps", 0f, listHeight, true)) {
            for (ImportPlan.ImportStep step : importSteps) {
                ImGui.pushID(step.target());
                if (step.clash()) {
                    ImGui.setNextItemWidth(ImGui.getFontSize() * 7f);
                    ImportPlan.Choice choice = choices.getOrDefault(step.target(), ImportPlan.Choice.SKIP);
                    if (ImGui.beginCombo("##choice", label(choice))) {
                        for (ImportPlan.Choice c : ImportPlan.Choice.values()) {
                            if (ImGui.selectable(label(c), c == choice)) {
                                choices.put(step.target(), c);
                            }
                        }
                        ImGui.endCombo();
                    }
                    ImGui.sameLine();
                    Theme.warning(step.target() + "  (exists)");
                } else {
                    ImGui.text(step.target());
                }
                ImGui.setItemTooltip(step.source().toString());
                ImGui.popID();
            }
        }
        if (!importSteps.isEmpty()) {
            ImGui.endChild();
        }
        ImGui.beginDisabled(importSteps.isEmpty() || importProblem != null);
        if (ImGui.button("Import")) {
            importResult = ImportPlan.execute(assetsDir, importSteps, choices);
            refresh();
            if (!importResult.copied().isEmpty()) {
                select(importResult.copied().get(0));
            }
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    private void drawImportResult(Host host) {
        ImGui.text("Copied " + importResult.copied().size() + " file(s)"
                + (importResult.skipped().isEmpty() ? "" : ", skipped " + importResult.skipped().size()) + ".");
        for (String copied : importResult.copied()) {
            ImGui.bulletText(copied);
        }
        if (importResult.failure() != null) {
            Theme.error(importResult.failure());
        }
        if (!importResult.copied().isEmpty()) {
            ImGui.text("Update the manifest now?");
            ImGui.beginDisabled(host.tasksBusy());
            if (ImGui.button("Update Manifest")) {
                host.updateManifest();
                ImGui.closeCurrentPopup();
            }
            ImGui.endDisabled();
            if (host.tasksBusy()) {
                ImGui.setItemTooltip("A task or the game is running");
            }
            ImGui.sameLine();
        }
        if (ImGui.button(importResult.copied().isEmpty() ? "Close" : "Not now")) {
            ImGui.closeCurrentPopup();
        }
    }

    // ---- rename (F-055) ----

    /** Opens the Rename / Move dialog for a manifest-listed file. */
    public void startRename(AssetItem item) {
        renaming = item;
        renamePath.set(item.path());
        renameId.set(item.id());
        lastSuggestedId = item.id();
        renameResult = null;
        replanRename();
        openRename = true;
    }

    private void replanRename() {
        renamePlan = AssetRename.plan(assetsDir, index, refs, renaming.path(), renamePath.get(), renameId.get());
    }

    private void drawRenameDialog(Host host) {
        if (openRename) {
            ImGui.openPopup(RENAME_POPUP);
            openRename = false;
        }
        ImGui.setNextWindowSize(ImGui.getFontSize() * 42f, 0f, imgui.flag.ImGuiCond.Appearing);
        if (!ImGui.beginPopupModal(RENAME_POPUP, ImGuiWindowFlags.None)) {
            return;
        }
        if (renameResult != null) {
            ImGui.text(renameResult.failure() == null ? "Renamed." : "The rename stopped.");
            for (String w : renameResult.written()) {
                ImGui.bulletText(w);
            }
            if (renameResult.failure() != null) {
                Theme.error(renameResult.failure());
                if (!renameResult.written().isEmpty()) {
                    ImGui.textWrapped("The files above were changed; undo them by hand or rename again.");
                }
            }
            if (!renamePlan.manual().isEmpty()) {
                ImGui.text("Still to fix by hand:");
                for (AssetRef r : renamePlan.manual()) {
                    ImGui.bulletText(r.location());
                }
            }
            if (ImGui.button("Close")) {
                ImGui.closeCurrentPopup();
            }
            ImGui.endPopup();
            return;
        }
        ImGui.text("Rename or move " + renaming.path() + "  (" + renaming.id() + ")");
        ImGui.setNextItemWidth(-ImGui.getFontSize() * 6f);
        if (ImGui.inputText("New path", renamePath)) {
            String suggested = AssetRename.suggestedId(assetsDir, index, renamePath.get(), renaming.id());
            if (renameId.get().equals(lastSuggestedId)) {
                renameId.set(suggested);   // follow the path until the ID is edited by hand
            }
            lastSuggestedId = suggested;
            replanRename();
        }
        ImGui.setNextItemWidth(-ImGui.getFontSize() * 6f);
        if (ImGui.inputText("New ID", renameId)) {
            replanRename();
        }
        ImGui.setItemTooltip("Filled from the manifest rules for the new path. Keep the old ID to move only the file.");
        ImGui.separator();
        ImGui.text("Will be updated:");
        ImGui.bulletText("manifest.json: the entry's path and ID (type, group and font settings kept)");
        for (AssetRef r : renamePlan.updates()) {
            ImGui.bulletText(r.location());
        }
        ImGui.text("Fix by hand:");
        if (renamePlan.manual().isEmpty()) {
            ImGui.textDisabled("  Nothing in data files.");
        }
        for (AssetRef r : renamePlan.manual()) {
            ImGui.bulletText(r.location());
        }
        ImGui.textDisabled("Code that loads " + renaming.id() + " by name is not searched.");
        for (String b : renamePlan.blockers()) {
            Theme.error(b);
        }
        ImGui.textDisabled("This cannot be undone in the editor; rename back to reverse it.");
        ImGui.separator();
        String blocked = host.renameBlocked(renaming);
        ImGui.beginDisabled(!renamePlan.runnable() || blocked != null);
        boolean run = ImGui.button("Rename");
        ImGui.endDisabled();
        if (blocked != null && ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled)) {
            ImGui.setTooltip(blocked);
        }
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        if (run) {
            renameResult = AssetRename.execute(assetsDir, renamePlan);
            refresh();
            if (renameResult.written().stream().anyMatch(w -> w.contains(" -> "))) {
                select(renamePlan.to());
            }
            host.renamed(renamePlan, renameResult);
        }
        ImGui.endPopup();
    }

    private void addPaths(String text) {
        for (String part : text.split(";")) {
            String p = part.strip();
            if (p.startsWith("\"") && p.endsWith("\"") && p.length() > 1) {
                p = p.substring(1, p.length() - 1);
            }
            if (p.isEmpty()) {
                continue;
            }
            try {
                Path path = Path.of(p);
                if (!Files.exists(path)) {
                    importProblem = "Not found: " + p;
                    return;
                }
                importSources.add(path);
            } catch (InvalidPathException e) {
                importProblem = "Not a path: " + p;
                return;
            }
        }
        replan();
    }

    private static String label(ImportPlan.Choice choice) {
        return switch (choice) {
            case REPLACE -> "Replace";
            case KEEP_BOTH -> "Keep both";
            case SKIP -> "Skip";
        };
    }
}
