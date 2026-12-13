package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.Log;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.ui.Theme;
import dev.ember2d.kit.procgen.StepInfo;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.graph.NodeState;
import imgui.ImGui;
import imgui.flag.ImGuiFocusedFlags;
import imgui.flag.ImGuiInputTextFlags;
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

        /** The game's own steps for the checks and the preview; the built-in steps until the game's are loaded. */
        default GameSteps gameSteps() {
            return GameSteps.builtIn();
        }

        /** A line on the game's steps (loaded from, building, failed), or null. */
        default String gameStepsStatus() {
            return null;
        }

        /** Whether {@link #buildGameSteps()} can run now (a Gradle task is not already running). */
        default boolean canBuildGameSteps() {
            return false;
        }

        /** Builds the game and loads its {@code StepSetup} classes (a Gradle task). */
        default void buildGameSteps() {
        }

        /** Whether {@link #playSeed} can run now. */
        default boolean canPlaySeed() {
            return false;
        }

        /** Plays the game at the level ({@code DevLevel}: the graph's manifest ID, the seed and the values). */
        default void playSeed(String graphId, long seed, Map<String, String> values) {
        }

        /** Pin Level wrote a new {@code *.level.json} (F-076): the editor updates the manifest and opens it. */
        default void pinned(Path file) {
        }

        /** A bake wrote {@code file} (F-076): the editor updates the manifest and opens it. */
        default void baked(Path file) {
        }

        /**
         * Bake to Room wrote room maps (F-076): the editor updates the manifest and, when {@code roomSet} is not null,
         * adds the rooms to that room set file.
         */
        default void bakedRooms(List<Path> files, Path roomSet) {
        }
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
    // preview (I-1431)
    private GraphPreview preview;
    private GameSteps gameSteps = GameSteps.builtIn();
    private final ImString seedText = new ImString(24);
    private long seed = DEFAULT_SEED;
    private final Map<String, String> values = new LinkedHashMap<>();
    private final Map<String, ImString> stringInputs = new HashMap<>();
    private boolean previewTiles = true;
    private boolean livePreview = true;
    private boolean firstPreview = true;
    private String seedError;
    // bake (F-076)
    private final ImString bakeName = new ImString(96);
    private Bake.Plan bakePlan;
    private String bakeError;
    private String bakeDone;
    private boolean openBake;
    private final ImString roomBase = new ImString(96);
    private final ImInt roomCount = new ImInt(1);
    private int roomSetIndex;
    private List<Bake.Plan> roomPlans;
    private boolean openRoomBake;
    private final ImString pinName = new ImString(96);
    private boolean openPin;

    /** The seed a new tab previews. */
    static final long DEFAULT_SEED = 0x7F3A21C9L;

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

    /**
     * The registry the tab checks with: the built-in steps, the game's own (once loaded), and placeholders for node
     * types neither registers.
     */
    StepRegistry steps() {
        if (steps == null || stepsVersion != doc.version()) {
            steps = doc.registry(gameSteps);
            stepsVersion = doc.version();
        }
        return steps;
    }

    /** Uses the game's steps for the checks and the preview (the host loads them). */
    void gameSteps(GameSteps game) {
        if (game != null && game != gameSteps) {
            gameSteps = game;
            steps = null;
            problemsVersion = -1;
            if (preview != null) {
                preview.steps(game);
            }
        }
    }

    /** The node types neither the built-in steps nor the game's setups register. */
    Set<String> unknownTypes() {
        return doc.unknownTypes(gameSteps);
    }

    /** The preview (created on first draw, or by tests with a manifest). */
    GraphPreview preview(java.util.function.Supplier<GameManifest> manifest) {
        if (preview == null) {
            preview = new GraphPreview(manifest);
            preview.steps(gameSteps);
        }
        return preview;
    }

    /** The seed the preview uses. */
    long seed() {
        return seed;
    }

    void seed(long seed) {
        this.seed = seed;
        seedText.set(seedText(seed));
    }

    /** The values the sliders set, by parameter name (others use their defaults). */
    Map<String, String> values() {
        return values;
    }

    /** Asks the preview for the graph as it is now (debounced); see {@link GraphPreview#request}. */
    void requestPreview(long now) {
        if (preview != null) {
            values.keySet().retainAll(paramNames());
            preview.request(doc, seed, values, now);
        }
    }

    private Set<String> paramNames() {
        Set<String> names = new HashSet<>();
        for (GraphDocument.Param p : doc.params()) {
            names.add(p.name());
        }
        return names;
    }

    static String seedText(long seed) {
        return "0x" + Long.toHexString(seed).toUpperCase(Locale.ROOT);
    }

    /** A seed typed as decimal or 0x hex; null when it is not a number. */
    static Long parseSeed(String text) {
        String t = text == null ? "" : text.trim();
        try {
            return t.startsWith("0x") || t.startsWith("0X") ? Long.parseUnsignedLong(t.substring(2), 16)
                    : Long.parseLong(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The seed "New seed" picks after {@code seed} (as the demos do). */
    static long nextSeed(long seed) {
        return seed * 6364136223846793005L + 1442695040888963407L;
    }

    /** The graph's manifest ID (for Play this seed), or null when the manifest does not list the file. */
    static String manifestId(GameManifest manifest, Path file) {
        if (manifest == null) {
            return null;
        }
        Path f = file.toAbsolutePath().normalize();
        for (GameManifest.Entry e : manifest.entries()) {
            if (f.equals(manifest.assetsDir().resolve(e.path()).toAbsolutePath().normalize())) {
                return e.id();
            }
        }
        return null;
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
        if (preview != null) {
            preview.dispose();   // owns the generated level and the maps it loaded
            preview = null;
        }
    }

    // ------------------------------------------------------------------ drawing

    public void draw(Host host) {
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        gameSteps(host.gameSteps());
        GraphPreview pv = preview(host::manifest);
        if (seedText.get().isEmpty()) {
            seedText.set(seedText(seed));
        }
        if (livePreview || firstPreview) {
            requestPreview(System.nanoTime());
            if (firstPreview) {
                pv.finishNow();   // the first level at once
                firstPreview = false;
            }
        }
        pv.update(System.nanoTime());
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
            float all = Math.max(240f, ImGui.getContentRegionAvailY() - 4f);
            float h = Math.max(120f, all * 0.55f);
            Set<String> bad = new HashSet<>();
            for (GraphDocument.Problem p : graphProblems()) {
                if (p.nodeId() != null && !p.message().startsWith("warning: ")) {
                    bad.add(p.nodeId());
                }
            }
            if (pv.problem() != null && pv.failedNode() != null) {
                bad.add(pv.failedNode());   // the node a failed run stopped at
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
            if (ImGui.beginChild("##preview", 0, 0, true)) {
                previewSection(host, pv);
            }
            ImGui.endChild();
            ImGui.tableSetColumnIndex(2);
            if (ImGui.beginChild("##inspector", 0, 0, false)) {
                inspector(host, registry);
            }
            ImGui.endChild();
            ImGui.endTable();
        }
    }

    // ------------------------------------------------------------------ preview

    private void previewSection(Host host, GraphPreview pv) {
        ImGui.alignTextToFramePadding();
        ImGui.text("Preview");
        ImGui.sameLine();
        ImGui.setNextItemWidth(150f);
        if (ImGui.inputText("##seed", seedText, ImGuiInputTextFlags.EnterReturnsTrue)
                || ImGui.isItemDeactivatedAfterEdit()) {
            Long s = parseSeed(seedText.get());
            seedError = s == null ? "not a seed: " + seedText.get() : null;
            if (s != null) {
                seed = s;
            }
        }
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip("Seed (decimal or 0x hex); Enter to apply");
        }
        ImGui.sameLine();
        if (ImGui.smallButton("New seed")) {
            seed(nextSeed(seed));
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Again")) {
            pv.again();
            requestPreview(System.nanoTime() - GraphPreview.DEBOUNCE_NANOS);
        }
        ImGui.sameLine();
        if (ImGui.checkbox("Live", livePreview)) {
            livePreview = !livePreview;
        }
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip("Generate again 300 ms after each edit");
        }
        if (!livePreview) {
            ImGui.sameLine();
            if (ImGui.smallButton("Generate")) {
                pv.again();
                requestPreview(System.nanoTime() - GraphPreview.DEBOUNCE_NANOS);
            }
        }
        ImGui.sameLine();
        if (ImGui.checkbox("Tiles", previewTiles)) {
            previewTiles = !previewTiles;
        }
        ImGui.sameLine();
        String id = manifestId(host.manifest(), doc.file());
        boolean edited = doc.dirty() && saveBlockedReason == null;
        boolean canPlay = id != null && host.canPlaySeed() && !edited;
        ImGui.beginDisabled(!canPlay);
        if (ImGui.smallButton("Play this seed")) {
            host.playSeed(id, seed, new LinkedHashMap<>(values));
        }
        ImGui.endDisabled();
        if (ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled)) {
            ImGui.setTooltip(id == null ? "The manifest does not list this graph (Update Manifest)"
                    : edited ? "Save the graph first: the game reads the file"
                    : !host.canPlaySeed() ? "Select the game to play it (and wait for running tasks)"
                    : "Starts the game's dev run at " + id + ", seed " + seedText(seed)
                    + (values.isEmpty() ? "" : ", " + values)
                    + (doc.dirty() ? " (the graph as saved: demo edits are not saved)" : ""));
        }
        ImGui.sameLine();
        bakeButton(pv);
        ImGui.sameLine();
        roomButton(pv);
        ImGui.sameLine();
        pinButton(pv);
        bakePopup(host, pv);
        roomPopup(host, pv);
        pinPopup(host, pv);
        if (seedError != null) {
            Theme.error(seedError);
        }
        if (bakeDone != null) {
            Theme.success(bakeDone);
        }
        gameStepsLine(host);
        if (pv.busy()) {
            ImGui.textDisabled("Generating...");
        } else if (pv.problem() != null) {
            Theme.errorWrapped(pv.problem() + (pv.stale() ? " The last good level is shown greyed." : ""));
        }
        GraphPreview.Result r = pv.result();
        if (r != null) {
            ImGui.text(String.format(Locale.ROOT, "checksum %016x   attempts %d   %.2f ms   seed %s%s", r.checksum(),
                    r.attempts(), r.totalNanos() / 1e6, seedText(r.seed()), pv.stale() ? "   (earlier edit)" : ""));
            if (pv.problem() == null && pv.failedNode() != null) {
                ImGui.textDisabled("An earlier attempt failed at \"" + pv.failedNode() + "\": " + pv.reason());
            }
        }
        if (ImGui.beginTable("##previewSplit", 2, ImGuiTableFlags.Resizable | ImGuiTableFlags.BordersInnerV)) {
            ImGui.tableSetupColumn("Level", ImGuiTableColumnFlags.WidthStretch);
            ImGui.tableSetupColumn("Values", ImGuiTableColumnFlags.WidthFixed, 260f);
            ImGui.tableNextRow();
            ImGui.tableSetColumnIndex(0);
            String node = canvas.selected();
            NodeState state = pv.nodeState(node);
            if (state != null) {
                ImGui.textDisabled(String.format(Locale.ROOT, "Node \"%s\": its own result (%.2f ms, #%08x). "
                        + "Click the empty canvas for the level.", node, state.nanos() / 1e6,
                        state.checksum() & 0xFFFFFFFFL));
            } else if (node != null && r != null) {
                ImGui.textDisabled("Node \"" + node + "\" did not run in this level; showing the level.");
            }
            float pw = ImGui.getContentRegionAvailX();
            float ph = Math.max(60f, ImGui.getContentRegionAvailY() - 4f);
            pv.draw(state != null ? node : null, previewTiles, pw, ph);
            ImGui.tableSetColumnIndex(1);
            if (ImGui.beginChild("##previewValues", 0, 0, false)) {
                sliders();
                if (r != null) {
                    ImGui.separator();
                    ImGui.textDisabled("Node times (slowest first)");
                    for (String line : pv.nodeTimes()) {
                        ImGui.text(line);
                    }
                }
            }
            ImGui.endChild();
            ImGui.endTable();
        }
    }

    /** Why Bake cannot run now, or null. */
    String bakeBlockedReason(GraphPreview pv) {
        if (saveBlockedReason != null) {
            return "Bake is off for built-in demos: they are never saved.";
        }
        if (pv.result() == null || pv.stale() || pv.busy()) {
            return "Wait for the preview's level.";
        }
        return null;
    }

    private void bakeButton(GraphPreview pv) {
        String blocked = bakeBlockedReason(pv);
        ImGui.beginDisabled(blocked != null);
        if (ImGui.smallButton("Bake to Map...")) {
            bakeName.set(Bake.defaultName(doc.file(), pv.result().seed()));
            bakePlan = null;
            bakeError = null;
            openBake = true;
        }
        ImGui.endDisabled();
        if (ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled)) {
            ImGui.setTooltip(blocked != null ? blocked
                    : "Writes this level as a Tiled map in maps/, adds it to the manifest and opens it in a Map tab");
        }
    }

    private void bakePopup(Host host, GraphPreview pv) {
        if (openBake) {
            openBake = false;
            ImGui.openPopup("Bake to Map##bake");
        }
        if (!ImGui.beginPopupModal("Bake to Map##bake", imgui.flag.ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        GraphPreview.Result r = pv.result();
        if (r == null) {
            ImGui.closeCurrentPopup();
            ImGui.endPopup();
            return;
        }
        ImGui.text("maps/");
        ImGui.sameLine();
        ImGui.setNextItemWidth(260f);
        if (ImGui.inputText("##bakeName", bakeName)) {
            bakePlan = null;
        }
        ImGui.sameLine();
        ImGui.text(".tmx");
        ImGui.textDisabled("Seed " + seedText(r.seed()) + ", checksum " + Long.toHexString(r.checksum()));
        if (bakeError != null) {
            Theme.errorWrapped(bakeError);
        }
        if (bakePlan != null && bakePlan.replacesOther()) {
            Theme.warningWrapped("maps/" + bakePlan.file().getFileName() + " exists with other content (edited "
                    + "since it was baked, or another level). Overwrite it?");
            if (ImGui.button("Overwrite")) {
                writeBake(host, bakePlan);
            }
        } else if (ImGui.button("Bake")) {
            bake(host, pv, bakeName.get().trim());
        }
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            bakePlan = null;
            ImGui.closeCurrentPopup();
        }
        if (bakeDone != null && bakePlan == null && bakeError == null) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    /** Plans the bake; writes it at once unless it would replace other content. Returns the problem or null. */
    String bake(Host host, GraphPreview pv, String name) {
        bakeDone = null;
        try {
            Bake.Plan plan = Bake.planMap(host.manifest(), pv.result().level(), pv.result().params(), name);
            if (plan.replacesOther()) {
                bakePlan = plan;   // asks first
                bakeError = null;
                return null;
            }
            return writeBake(host, plan);
        } catch (IOException | RuntimeException e) {
            bakeError = "Not baked: " + e.getMessage();
            return bakeError;
        }
    }

    String writeBake(Host host, Bake.Plan plan) {
        try {
            Bake.write(plan);
            bakePlan = null;
            bakeError = null;
            bakeDone = "Baked " + dev.ember2d.editor.map.MapFiles.relative(host.manifest().assetsDir(), plan.file());
            LOG.info(bakeDone);
            host.baked(plan.file());
            return null;
        } catch (IOException | RuntimeException e) {
            bakeError = "Not baked: " + e.getMessage();
            LOG.warn("Bake of " + plan.file() + " failed", e);
            return bakeError;
        }
    }

    /** Why Bake to Room cannot run now, or null. */
    String roomBakeBlockedReason(GraphPreview pv) {
        String blocked = bakeBlockedReason(pv);
        return blocked != null ? blocked : doc.roomGraphProblem();
    }

    private void roomButton(GraphPreview pv) {
        String blocked = roomBakeBlockedReason(pv);
        ImGui.beginDisabled(blocked != null);
        if (ImGui.smallButton("Bake to Room...")) {
            String name = doc.file().getFileName().toString().replaceFirst("\\.graph\\.json$", "");
            roomBase.set(name);
            roomPlans = null;
            bakeError = null;
            openRoomBake = true;
        }
        ImGui.endDisabled();
        if (ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled)) {
            ImGui.setTooltip(blocked != null ? blocked
                    : "Writes room maps (with connectors and the graph's room header) in rooms/ for room sets");
        }
    }

    /** The game's room set files (manifest paths ending in .rooms.json). */
    private static List<GameManifest.Entry> roomSets(GameManifest manifest) {
        List<GameManifest.Entry> out = new ArrayList<>();
        if (manifest != null) {
            for (GameManifest.Entry e : manifest.entries()) {
                if (e.path().endsWith(".rooms.json")) {
                    out.add(e);
                }
            }
        }
        return out;
    }

    private void roomPopup(Host host, GraphPreview pv) {
        if (openRoomBake) {
            openRoomBake = false;
            ImGui.openPopup("Bake to Room##bakeRoom");
        }
        if (!ImGui.beginPopupModal("Bake to Room##bakeRoom", imgui.flag.ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        GraphPreview.Result r = pv.result();
        if (r == null) {
            ImGui.closeCurrentPopup();
            ImGui.endPopup();
            return;
        }
        ImGui.text("rooms/");
        ImGui.sameLine();
        ImGui.setNextItemWidth(220f);
        if (ImGui.inputText("##roomBase", roomBase)) {
            roomPlans = null;
        }
        ImGui.sameLine();
        ImGui.text(roomCount.get() == 1 ? ".tmx" : "_1.tmx ...");
        ImGui.setNextItemWidth(120f);
        if (ImGui.inputInt("Variants", roomCount)) {
            roomCount.set(Math.max(1, Math.min(Bake.MAX_VARIANTS, roomCount.get())));
            roomPlans = null;
        }
        ImGui.textDisabled("Seeds " + seedText(r.seed()) + (roomCount.get() > 1 ? " to "
                + seedText(r.seed() + roomCount.get() - 1) : ""));
        List<GameManifest.Entry> sets = roomSets(host.manifest());
        List<String> labels = new ArrayList<>();
        labels.add("(no room set)");
        for (GameManifest.Entry e : sets) {
            labels.add(e.path());
        }
        roomSetIndex = Math.max(0, Math.min(roomSetIndex, labels.size() - 1));
        ImInt pick = new ImInt(roomSetIndex);
        ImGui.setNextItemWidth(260f);
        if (ImGui.combo("Add to", pick, labels.toArray(new String[0]))) {
            roomSetIndex = pick.get();
        }
        if (bakeError != null) {
            Theme.errorWrapped(bakeError);
        }
        Path set = roomSetIndex == 0 ? null : host.manifest().assetsDir().resolve(sets.get(roomSetIndex - 1).path());
        if (roomPlans != null) {
            Theme.warningWrapped("These rooms exist with other content: " + replaced(roomPlans) + ". Overwrite them?");
            if (ImGui.button("Overwrite")) {
                writeRooms(host, roomPlans, set);
            }
        } else if (ImGui.button("Bake")) {
            bakeRooms(host, pv, roomBase.get().trim(), roomCount.get(), set);
        }
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            roomPlans = null;
            ImGui.closeCurrentPopup();
        }
        if (bakeDone != null && roomPlans == null && bakeError == null) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    private static String replaced(List<Bake.Plan> plans) {
        List<String> names = new ArrayList<>();
        for (Bake.Plan p : plans) {
            if (p.replacesOther()) {
                names.add(p.file().getFileName().toString());
            }
        }
        return String.join(", ", names);
    }

    /**
     * Plans the rooms (seeds from the preview's seed); writes them at once unless one would replace other content.
     * Returns the problem or null.
     */
    String bakeRooms(Host host, GraphPreview pv, String base, int count, Path roomSet) {
        bakeDone = null;
        try {
            GraphPreview.Result r = pv.result();
            List<Bake.Plan> plans = Bake.planRooms(host.manifest(), seed -> seed == r.seed() ? r.level()
                    : pv.generate(seed), r.params(), r.graph().room(), base, r.seed(), count, pv::map);
            if (plans.stream().anyMatch(Bake.Plan::replacesOther)) {
                roomPlans = plans;   // asks first
                bakeError = null;
                return null;
            }
            return writeRooms(host, plans, roomSet);
        } catch (IOException | RuntimeException e) {
            bakeError = "Not baked: " + e.getMessage();
            return bakeError;
        }
    }

    String writeRooms(Host host, List<Bake.Plan> plans, Path roomSet) {
        List<Path> files = new ArrayList<>();
        try {
            for (Bake.Plan p : plans) {
                Bake.write(p);
                files.add(p.file());
            }
            roomPlans = null;
            bakeError = null;
            bakeDone = "Baked " + files.size() + (files.size() == 1 ? " room" : " rooms") + " in rooms/"
                    + (roomSet == null ? "" : " for " + roomSet.getFileName());
            LOG.info(bakeDone + ": " + files);
            host.bakedRooms(files, roomSet);
            return null;
        } catch (IOException | RuntimeException e) {
            bakeError = "Not baked (" + files.size() + " written): " + e.getMessage();
            LOG.warn("Bake to Room failed", e);
            if (!files.isEmpty()) {
                host.bakedRooms(files, null);
            }
            return bakeError;
        }
    }

    private void pinButton(GraphPreview pv) {
        String blocked = bakeBlockedReason(pv);
        ImGui.beginDisabled(blocked != null);
        if (ImGui.smallButton("Pin Level...")) {
            pinName.set(Bake.defaultName(doc.file(), pv.result().seed()));
            bakeError = null;
            openPin = true;
        }
        ImGui.endDisabled();
        if (ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled)) {
            ImGui.setTooltip(blocked != null ? blocked : "Writes levels/<name>.level.json (this graph, seed and "
                    + "values) and opens it: edit it with the Map tools, the changes stay on top of the graph");
        }
    }

    private void pinPopup(Host host, GraphPreview pv) {
        if (openPin) {
            openPin = false;
            ImGui.openPopup("Pin Level##pin");
        }
        if (!ImGui.beginPopupModal("Pin Level##pin", imgui.flag.ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        ImGui.text("levels/");
        ImGui.sameLine();
        ImGui.setNextItemWidth(240f);
        ImGui.inputText("##pinName", pinName);
        ImGui.sameLine();
        ImGui.text(".level.json");
        if (bakeError != null) {
            Theme.errorWrapped(bakeError);
        }
        if (ImGui.button("Pin") && pv.result() != null && pin(host, pv, pinName.get().trim()) == null) {
            ImGui.closeCurrentPopup();
        }
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    /** Writes {@code levels/<name>.level.json} for the shown level and tells the host; returns the problem or null. */
    String pin(Host host, GraphPreview pv, String name) {
        try {
            String bad = Bake.nameProblem(name);
            if (bad != null) {
                throw new IllegalArgumentException(bad);
            }
            Path file = host.manifest().assetsDir().toAbsolutePath().normalize().resolve("levels")
                    .resolve(name + ".level.json");
            PinnedLevelSession.create(file, manifestId(host.manifest(), doc.file()), pv.result());
            bakeError = null;
            LOG.info("Pinned " + doc.file().getFileName() + " seed " + seedText(pv.result().seed()) + " as " + file);
            host.pinned(file);
            return null;
        } catch (IOException | RuntimeException e) {
            bakeError = "Not pinned: " + e.getMessage();
            return bakeError;
        }
    }

    /** Room plans waiting for Overwrite, or null (tests). */
    List<Bake.Plan> pendingRooms() {
        return roomPlans;
    }

    /** A plan waiting for Overwrite, or null (tests). */
    Bake.Plan pendingBake() {
        return bakePlan;
    }

    private void gameStepsLine(Host host) {
        Set<String> unknown = unknownTypes();
        String status = host.gameStepsStatus();
        if (!unknown.isEmpty()) {
            Theme.warningWrapped((gameSteps.loaded() ? "The game's StepSetup does not register " + unknown
                    : "Build the game to preview: the graph uses its own steps " + unknown) + ".");
        } else if (gameSteps.problem() != null) {
            Theme.errorWrapped(gameSteps.problem());
        }
        if (status != null) {
            ImGui.textDisabled(status);
        }
        if (host.canBuildGameSteps() || !unknown.isEmpty()) {
            if (status != null) {
                ImGui.sameLine();
            }
            ImGui.beginDisabled(!host.canBuildGameSteps());
            if (ImGui.smallButton(gameSteps.loaded() ? "Rebuild game steps" : "Build")) {
                host.buildGameSteps();
            }
            ImGui.endDisabled();
            if (ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled)) {
                ImGui.setTooltip("Compiles the game and loads its StepSetup classes (META-INF/services), so the "
                        + "preview runs the game's own steps");
            }
        }
    }

    /** Sliders for the declared parameters; a change regenerates (debounced). */
    private void sliders() {
        List<GraphDocument.Param> params = doc.params();
        if (params.isEmpty()) {
            ImGui.textDisabled("No declared parameters (Graph tab).");
            return;
        }
        ImGui.textDisabled("Parameters (preview only; not saved)");
        for (GraphDocument.Param p : params) {
            String v = values.getOrDefault(p.name(), p.defaultValue() == null ? "" : p.defaultValue());
            ImGui.setNextItemWidth(150f);
            String label = p.name() + "##slider";
            String type = p.type() == null ? "" : p.type();
            switch (type) {
                case "int" -> {
                    int value = Math.round(number(v, 0f));
                    int min = (int) Math.floor(number(p.min(), Math.min(0, value)));
                    int max = (int) Math.ceil(number(p.max(), Math.max(1, value * 2)));
                    int[] a = {value};
                    if (ImGui.sliderInt(label, a, min, Math.max(min + 1, max))) {
                        values.put(p.name(), Integer.toString(a[0]));
                    }
                }
                case "float" -> {
                    float value = number(v, 0f);
                    float min = number(p.min(), Math.min(0f, value));
                    float max = number(p.max(), Math.max(1f, value * 2f));
                    float[] a = {value};
                    if (ImGui.sliderFloat(label, a, min, max > min ? max : min + 1f, "%.3f")) {
                        values.put(p.name(), String.format(Locale.ROOT, "%.3f", a[0]));
                    }
                }
                case "bool" -> {
                    if (ImGui.checkbox(label, "true".equals(v))) {
                        values.put(p.name(), "true".equals(v) ? "false" : "true");
                    }
                }
                default -> {
                    ImString text = stringInputs.computeIfAbsent(p.name(), k -> new ImString(v, 256));
                    if (!ImGui.isItemActive() && !text.get().equals(v) && !ImGui.isAnyItemActive()) {
                        text.set(v);
                    }
                    ImGui.inputText(label, text);
                    if (ImGui.isItemDeactivatedAfterEdit()) {
                        values.put(p.name(), text.get());
                    }
                }
            }
        }
        ImGui.beginDisabled(values.isEmpty());
        if (ImGui.smallButton("Defaults")) {
            values.clear();
        }
        ImGui.endDisabled();
    }

    private static float number(String text, float fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        try {
            return Float.parseFloat(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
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
        List<String> game = new ArrayList<>(unknownTypes());
        for (String name : registry.names()) {
            StepInfo info = registry.info(name);
            if (info == null) {
                if (!game.contains(name)) {
                    game.add(name);   // a game step without StepInfo
                }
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
                            && registry.info(type) == null);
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
                Set<String> game = unknownTypes();
                if (!game.isEmpty()) {
                    ImGui.textWrapped("Steps " + game + " are neither built in nor registered by the game's "
                            + "StepSetup" + (gameSteps.loaded() ? "" : " (not loaded: Build in the preview)")
                            + ": their parameters are not checked here and the preview cannot run them.");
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
