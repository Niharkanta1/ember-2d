package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.Log;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.ui.Theme;
import dev.ember2d.kit.procgen.StepInfo;
import dev.ember2d.kit.procgen.StepRegistry;
import imgui.ImGui;
import imgui.flag.ImGuiFocusedFlags;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * A Level Graph tab (F-075) for {@code *.graph.json}: the palette of node types (the built-in steps by category, and
 * the game's own steps the file uses), the node canvas, the selected node's form, the graph's header and declared
 * parameters, and the problems {@code LevelGraph.parse} reports for the graph as it is now.
 */
public final class LevelGraphPanel implements Disposable {

    private static final Log LOG = Log.get("editor.levelgen");

    /** What the tab needs from the editor. */
    public interface Host {
        /** The game's manifest (read again when it changes), or null. */
        GameManifest manifest();
    }

    private final GraphDocument doc;
    private final String saveBlockedReason;
    private final GraphCanvas canvas = new GraphCanvas();
    private final NodeForm form = new NodeForm();
    private final ImString search = new ImString(64);
    private boolean focused;
    private String problem;
    private int problemsVersion = -1;
    private List<GraphDocument.Problem> cachedProblems = List.of();
    private StepRegistry steps;
    private int stepsVersion = -1;
    // header inputs
    private final Map<String, ImString> inputs = new HashMap<>();
    private int inputsVersion = -1;
    private final int[] size = new int[2];
    private final ImInt tileSize = new ImInt();
    private final ImInt attempts = new ImInt();
    private String headerError;
    private boolean openAddMenu;

    private LevelGraphPanel(GraphDocument doc, String saveBlockedReason) {
        this.doc = doc;
        this.saveBlockedReason = saveBlockedReason;
    }

    /**
     * Opens a level graph file.
     *
     * @param saveBlockedReason why saving is refused (a built-in demo), or null
     */
    public static LevelGraphPanel open(Path file, String saveBlockedReason) throws IOException {
        return new LevelGraphPanel(GraphDocument.load(file), saveBlockedReason);
    }

    /** A tab for a graph not on disk yet (a template, a converted pipeline): dirty until saved. */
    public static LevelGraphPanel create(Path file, String text, String saveBlockedReason) throws IOException {
        return new LevelGraphPanel(GraphDocument.create(file, text), saveBlockedReason);
    }

    public Path file() {
        return doc.file();
    }

    public GraphDocument document() {
        return doc;
    }

    public boolean dirty() {
        return saveBlockedReason == null && doc.dirty();
    }

    public boolean edited() {
        return doc.dirty();
    }

    public String saveBlockedReason() {
        return saveBlockedReason;
    }

    public boolean focused() {
        return focused;
    }

    public void undo() {
        doc.undo();
    }

    public void redo() {
        doc.redo();
    }

    public boolean canUndo() {
        return doc.canUndo();
    }

    public boolean canRedo() {
        return doc.canRedo();
    }

    /** The canvas selection (tests and the editor's menus). */
    public Set<String> selection() {
        return canvas.selection;
    }

    /** Saves (with the canvas view); returns null on success, otherwise the problem. */
    public String save() {
        if (saveBlockedReason != null) {
            return problem = saveBlockedReason;
        }
        try {
            doc.save(canvas.viewForSave());
            problem = null;
            LOG.info("Saved level graph " + doc.file());
            return null;
        } catch (IOException e) {
            problem = "not saved: " + e.getMessage();
            LOG.warn("Level graph " + doc.file() + " " + problem, e);
            return problem;
        }
    }

    /** The registry the tab checks with: built-in steps plus the game's own steps the file uses. */
    StepRegistry steps() {
        if (steps == null || stepsVersion != doc.version()) {
            steps = doc.registry();
            stepsVersion = doc.version();
        }
        return steps;
    }

    /** The graph's problems as it is now (cached per edit). */
    public List<GraphDocument.Problem> graphProblems() {
        if (problemsVersion != doc.version()) {
            cachedProblems = doc.problems(steps());
            problemsVersion = doc.version();
        }
        return cachedProblems;
    }

    /** Problems for the Problems panel. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        String name = doc.file().getFileName().toString();
        if (problem != null) {
            out.add("Level graph " + name + ": " + problem);
        }
        for (GraphDocument.Problem p : graphProblems()) {
            if (!p.message().startsWith("warning: ")) {
                out.add("Level graph " + name + ": " + p.message());
            }
        }
        return out;
    }

    @Override
    public void dispose() {
        // the preview (I-1431) owns the generated level; nothing yet
    }

    // ------------------------------------------------------------------ drawing

    public void draw(Host host) {
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        if (saveBlockedReason != null) {
            Theme.warning(saveBlockedReason);
        }
        toolbar();
        if (problem != null) {
            Theme.error(problem);
        }
        if (canvas.error() != null) {
            Theme.error(canvas.error());
        }
        StepRegistry registry = steps();
        if (ImGui.beginTable("##levelGraphSplit", 3, ImGuiTableFlags.Resizable | ImGuiTableFlags.BordersInnerV)) {
            ImGui.tableSetupColumn("Palette", ImGuiTableColumnFlags.WidthFixed, 170f);
            ImGui.tableSetupColumn("Canvas", ImGuiTableColumnFlags.WidthStretch);
            ImGui.tableSetupColumn("Inspector", ImGuiTableColumnFlags.WidthFixed, 330f);
            ImGui.tableNextRow();
            ImGui.tableSetColumnIndex(0);
            if (ImGui.beginChild("##palette", 0, 0, false)) {
                palette(registry, false);
            }
            ImGui.endChild();
            ImGui.tableSetColumnIndex(1);
            float w = ImGui.getContentRegionAvailX();
            float h = Math.max(120f, ImGui.getContentRegionAvailY() - 4f);
            Set<String> bad = new HashSet<>();
            for (GraphDocument.Problem p : graphProblems()) {
                if (p.nodeId() != null && !p.message().startsWith("warning: ")) {
                    bad.add(p.nodeId());
                }
            }
            canvas.draw(doc, registry, w, h, bad, false, (gx, gy) -> openAddMenu = true);
            if (openAddMenu) {
                openAddMenu = false;
                ImGui.openPopup("##addNode");
            }
            if (ImGui.beginPopup("##addNode")) {
                palette(registry, true);
                ImGui.endPopup();
            }
            ImGui.tableSetColumnIndex(2);
            if (ImGui.beginChild("##inspector", 0, 0, false)) {
                inspector(host, registry);
            }
            ImGui.endChild();
            ImGui.endTable();
        }
    }

    private void toolbar() {
        ImGui.beginDisabled(!dirty());
        if (ImGui.smallButton("Save")) {
            save();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(!doc.canUndo());
        if (ImGui.smallButton("Undo")) {
            doc.undo();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(!doc.canRedo());
        if (ImGui.smallButton("Redo")) {
            doc.redo();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.textDisabled("|");
        ImGui.sameLine();
        if (ImGui.smallButton("Frame all")) {
            canvas.frameAll();
        }
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip("F on the canvas");
        }
        ImGui.sameLine();
        ImGui.beginDisabled(canvas.selection.isEmpty());
        if (ImGui.smallButton("Duplicate")) {
            canvas.duplicate(doc);
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Delete")) {
            canvas.delete(doc);
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(canvas.selected() == null);
        if (ImGui.smallButton("Bypass")) {
            canvas.toggleBypass(doc);
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.textDisabled("Right click: add a node. Drag from a pin to link. Middle drag or Space: pan.");
    }

    /** The node types by category; a click adds one (at the canvas centre, or where the menu was opened). */
    private void palette(StepRegistry registry, boolean menu) {
        if (!menu) {
            ImGui.setNextItemWidth(-1);
            ImGui.inputTextWithHint("##search", "search", search);
        }
        String filter = menu ? "" : search.get().trim().toLowerCase(Locale.ROOT);
        Map<String, List<String>> byCategory = new LinkedHashMap<>();
        for (String c : StepInfo.CATEGORIES) {
            byCategory.put(c, new ArrayList<>());
        }
        List<String> game = new ArrayList<>(doc.gameTypes());
        for (String name : registry.names()) {
            StepInfo info = registry.info(name);
            if (info == null) {
                continue;   // the game's own steps are listed below
            }
            byCategory.computeIfAbsent(info.category(), k -> new ArrayList<>()).add(name);
        }
        byCategory.put("Game steps", game);
        for (Map.Entry<String, List<String>> e : byCategory.entrySet()) {
            List<String> shown = new ArrayList<>();
            for (String n : e.getValue()) {
                StepInfo info = registry.info(n);
                if (filter.isEmpty() || n.toLowerCase(Locale.ROOT).contains(filter)
                        || info != null && info.help().toLowerCase(Locale.ROOT).contains(filter)) {
                    shown.add(n);
                }
            }
            if (shown.isEmpty()) {
                continue;
            }
            int color = GraphCanvas.categoryColor(e.getKey().equals("Game steps") ? null : e.getKey());
            Theme.pushText(color | 0x404040);
            ImGui.text(e.getKey());
            ImGui.popStyleColor();
            for (String n : shown) {
                StepInfo info = registry.info(n);
                if (menu ? ImGui.menuItem(n) : ImGui.selectable("  " + n)) {
                    float[] at = menu ? canvas.menuPoint() : canvas.center();
                    String id = doc.addNode(n, at[0], at[1]);
                    canvas.select(id);
                }
                if (ImGui.isItemHovered() && info != null) {
                    ImGui.setTooltip(info.help());
                }
            }
        }
    }

    private void inspector(Host host, StepRegistry registry) {
        if (ImGui.beginTabBar("##inspectorTabs")) {
            if (ImGui.beginTabItem("Node")) {
                String id = canvas.selected();
                if (id == null) {
                    ImGui.textDisabled(canvas.selection.isEmpty() ? "Select a node on the canvas."
                            : canvas.selection.size() + " nodes selected.");
                } else {
                    GraphDocument.Node n = doc.node(id);
                    String type = n == null ? null : n.type();
                    form.draw(doc, id, type == null ? null : registry.info(type), type != null
                            && doc.gameTypes().contains(type));
                    for (GraphDocument.Problem p : graphProblems()) {
                        if (id.equals(p.nodeId())) {
                            Theme.errorWrapped(p.message());
                        }
                    }
                }
                ImGui.endTabItem();
            }
            if (ImGui.beginTabItem("Graph")) {
                header(host);
                ImGui.endTabItem();
            }
            List<GraphDocument.Problem> all = graphProblems();
            if (ImGui.beginTabItem("Problems (" + all.size() + ")###problems")) {
                if (all.isEmpty()) {
                    Theme.success("The graph parses.");
                }
                Set<String> game = doc.gameTypes();
                if (!game.isEmpty()) {
                    ImGui.textWrapped("Game steps " + game + " are not built in: their parameters are not checked "
                            + "here (the game's load checks them).");
                }
                for (GraphDocument.Problem p : all) {
                    if (p.message().startsWith("warning: ")) {
                        Theme.warningWrapped(p.message());
                    } else {
                        Theme.errorWrapped(p.message());
                    }
                    if (p.nodeId() != null && ImGui.isItemClicked()) {
                        canvas.select(p.nodeId());
                    }
                }
                ImGui.endTabItem();
            }
            ImGui.endTabBar();
        }
    }

    private void header(Host host) {
        if (inputsVersion != doc.version()) {
            inputs.clear();
            size[0] = doc.width();
            size[1] = doc.height();
            tileSize.set(doc.tileSize());
            attempts.set(doc.attempts());
            inputsVersion = doc.version();
        }
        if (headerError != null) {
            Theme.errorWrapped(headerError);
        }
        ImGui.setNextItemWidth(160);
        ImGui.inputInt2("Size (cells)", size);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            apply(() -> doc.setSize(size[0], size[1]));
        }
        ImGui.setNextItemWidth(160);
        ImGui.inputInt("Tile size", tileSize);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            apply(() -> doc.setTileSize(tileSize.get()));
        }
        ImGui.setNextItemWidth(160);
        ImGui.inputInt("Attempts", attempts);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            apply(() -> doc.setAttempts(attempts.get()));
        }
        ImString tiles = input("tiles", doc.tiles());
        ImGui.setNextItemWidth(160);
        ImGui.inputTextWithHint("Tile source map", "map asset ID", tiles);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            apply(() -> doc.setTiles(tiles.get()));
        }
        GameManifest manifest = host.manifest();
        if (manifest != null) {
            ImGui.sameLine();
            if (ImGui.smallButton("...##tilesPick")) {
                ImGui.openPopup("##tilesPick");
            }
            if (ImGui.beginPopup("##tilesPick")) {
                for (GameManifest.Entry e : manifest.entries()) {
                    if ("map".equals(e.type()) && ImGui.selectable(e.id())) {
                        apply(() -> doc.setTiles(e.id()));
                    }
                }
                ImGui.endPopup();
            }
        }

        ImGui.separator();
        ImGui.text("Kinds");
        ImGui.sameLine();
        ImGui.textDisabled("(the first is id 0, the empty cell)");
        List<String> kinds = doc.kinds();
        for (int i = 0; i < kinds.size(); i++) {
            ImGui.pushID("kind" + i);
            ImString k = input("kind" + i, kinds.get(i));
            ImGui.setNextItemWidth(140);
            ImGui.inputText("##k", k);
            if (ImGui.isItemDeactivatedAfterEdit() && !k.get().isBlank()) {
                List<String> next = new ArrayList<>(kinds);
                next.set(i, k.get().trim());
                apply(() -> doc.setKinds(next));
            }
            ImGui.sameLine();
            int at = i;
            ImGui.beginDisabled(i == 0);
            if (ImGui.smallButton("^")) {
                List<String> next = new ArrayList<>(kinds);
                next.add(at - 1, next.remove(at));
                apply(() -> doc.setKinds(next));
            }
            ImGui.endDisabled();
            ImGui.sameLine();
            if (ImGui.smallButton("x")) {
                List<String> next = new ArrayList<>(kinds);
                next.remove(at);
                apply(() -> doc.setKinds(next));
            }
            ImGui.popID();
        }
        if (ImGui.smallButton("+ kind")) {
            List<String> next = new ArrayList<>(kinds);
            Set<String> taken = new TreeSet<>(kinds);
            String name = "kind";
            for (int i = 2; taken.contains(name); i++) {
                name = "kind" + i;
            }
            next.add(name);
            apply(() -> doc.setKinds(next));
        }

        ImGui.separator();
        ImGui.text("Parameters");
        ImGui.sameLine();
        ImGui.textDisabled("(nodes refer to them with $; games set them per run)");
        List<GraphDocument.Param> params = doc.params();
        if (!params.isEmpty() && ImGui.beginTable("##params", 6, ImGuiTableFlags.SizingFixedFit
                | ImGuiTableFlags.BordersInnerH)) {
            ImGui.tableSetupColumn("name");
            ImGui.tableSetupColumn("type");
            ImGui.tableSetupColumn("default");
            ImGui.tableSetupColumn("min");
            ImGui.tableSetupColumn("max");
            ImGui.tableSetupColumn("");
            ImGui.tableHeadersRow();
            for (int i = 0; i < params.size(); i++) {
                GraphDocument.Param p = params.get(i);
                int at = i;
                ImGui.pushID("param" + i);
                ImGui.tableNextRow();
                ImGui.tableSetColumnIndex(0);
                paramField(at, "name", p.name(), 80);
                ImGui.tableSetColumnIndex(1);
                ImGui.setNextItemWidth(60);
                if (ImGui.beginCombo("##type", p.type() == null ? "?" : p.type())) {
                    for (String t : GraphDocument.PARAM_TYPES) {
                        if (ImGui.selectable(t, t.equals(p.type()))) {
                            apply(() -> doc.setParamField(at, "type", t));
                        }
                    }
                    ImGui.endCombo();
                }
                ImGui.tableSetColumnIndex(2);
                paramField(at, "default", p.defaultValue(), 54);
                ImGui.tableSetColumnIndex(3);
                paramField(at, "min", p.min(), 40);
                ImGui.tableSetColumnIndex(4);
                paramField(at, "max", p.max(), 40);
                ImGui.tableSetColumnIndex(5);
                if (ImGui.smallButton("x")) {
                    apply(() -> doc.removeParam(at));
                }
                ImGui.popID();
            }
            ImGui.endTable();
        }
        if (ImGui.smallButton("+ parameter")) {
            apply(() -> doc.addParam("param"));
        }
    }

    private void paramField(int index, String key, String value, float width) {
        ImString s = input("param" + index + "." + key, value);
        ImGui.setNextItemWidth(width);
        ImGui.inputText("##" + key, s);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            String t = s.get();
            apply(() -> doc.setParamField(index, key, t));
        }
    }

    private ImString input(String key, String value) {
        return inputs.computeIfAbsent(key, k -> {
            ImString s = new ImString(256);
            s.set(value == null ? "" : value);
            return s;
        });
    }

    private void apply(Runnable edit) {
        try {
            edit.run();
            headerError = null;
        } catch (IllegalArgumentException e) {
            headerError = e.getMessage();
        }
    }
}
