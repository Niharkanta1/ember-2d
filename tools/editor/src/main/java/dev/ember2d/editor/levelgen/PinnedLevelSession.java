package dev.ember2d.editor.levelgen;

import dev.ember2d.core.Log;
import dev.ember2d.editor.map.MapFiles;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.ui.Theme;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.state.LevelExport;
import dev.ember2d.kit.procgen.state.PinnedLevel;
import imgui.ImGui;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * A pinned level open in the editor (F-076, I-1444). The level is generated from the file's graph, seed and
 * parameters with the game's steps, the changes are applied, and the result is written as a working map (TMX with
 * the project's TSX files, in a temporary folder) that a Map tab edits with all its tools and its undo. Saving the
 * Map tab saves this: the working map is compared with the level as generated ({@link PinnedDiff}) and the changes,
 * plus the orphans the map cannot show, are written to the {@code *.level.json} file atomically. Reopening the file
 * regenerates the level, so a changed graph shows at once with the changes that still fit.
 */
public final class PinnedLevelSession {

    private static final Log LOG = Log.get("editor.levelgen");

    private final Path file;
    private final Supplier<GameManifest> manifest;
    private final StepRegistry steps;
    private final EditorAssets assets;
    private final Path workDir;
    private final Path workMap;
    private PinnedLevel pinned;
    private GeneratedLevel generated;
    private List<String> orphans;
    private List<String> warnings = List.of();
    private String problem;

    private PinnedLevelSession(Path file, Supplier<GameManifest> manifest, StepRegistry steps, Path workDir) {
        this.file = file;
        this.manifest = manifest;
        this.steps = steps;
        this.assets = new EditorAssets(manifest);
        this.workDir = workDir;
        this.workMap = workDir.resolve(file.getFileName().toString().replaceFirst("\\.level\\.json$", "")
                .replaceFirst("\\.json$", "") + ".tmx");
    }

    /**
     * Opens a pinned level: reads it, generates the level and writes the working map.
     *
     * @throws IOException for an unreadable file or tile source map
     * @throws RuntimeException for a bad file ({@code ProcgenDataException}) or a level that does not generate
     */
    public static PinnedLevelSession open(Path file, Supplier<GameManifest> manifest, StepRegistry steps)
            throws IOException {
        Path normalized = file.toAbsolutePath().normalize();
        Path dir = Files.createTempDirectory("ember2d-pinned-");
        PinnedLevelSession s = new PinnedLevelSession(normalized, manifest, steps, dir);
        try {
            s.pinned = PinnedLevel.parse(Files.readString(normalized, StandardCharsets.UTF_8),
                    normalized.getFileName().toString());
            s.regenerate();
        } catch (IOException | RuntimeException e) {
            s.dispose();
            throw e;
        }
        return s;
    }

    /** Writes a new pinned level (no changes) for the preview's level: Pin Level (F-076). */
    public static void create(Path file, String graphId, GraphPreview.Result result) throws IOException {
        if (Files.exists(file)) {
            throw new IOException(file.getFileName() + " exists; open it from the Assets panel or pick another name");
        }
        String text = PinnedLevel.of(graphId, result.seed(), result.params()).toJson();
        Files.createDirectories(file.getParent());
        MapFiles.writeAll(Map.of(file, text.getBytes(StandardCharsets.UTF_8)));
    }

    private void regenerate() throws IOException {
        LevelGenerator generator = new LevelGenerator(assets, steps);
        generated = generator.generate(pinned.source(), pinned.seed(), pinned.params());
        orphans = pinned.orphans(generated);
        GeneratedLevel edited = generator.generate(pinned.source(), pinned.seed(), pinned.params());
        pinned.applyTo(edited);
        Files.writeString(workMap, LevelExport.tmx(edited, tilesets(edited), pinned.params()), StandardCharsets.UTF_8);
        List<String> reasons = MapFiles.roundTripProblems(workMap);
        if (!reasons.isEmpty()) {
            throw new IOException("the level would not open safely in the Map tab: " + String.join("; ", reasons));
        }
    }

    /** The tile source map's TSX files as absolute paths (the working map lives outside the project). */
    private List<LevelExport.Tileset> tilesets(GeneratedLevel level) throws IOException {
        List<LevelExport.Tileset> out = new ArrayList<>();
        Path assets = manifest.get().assetsDir().toAbsolutePath().normalize();
        for (LevelExport.Tileset t : Bake.tilesets(manifest.get(), level, "")) {
            out.add(new LevelExport.Tileset(t.firstGid(), assets.resolve(t.source()).normalize().toString()
                    .replace('\\', '/')));
        }
        return out;
    }

    /** The {@code *.level.json} file. */
    public Path file() {
        return file;
    }

    /** The working map the Map tab edits. */
    public Path workMap() {
        return workMap;
    }

    public PinnedLevel pinned() {
        return pinned;
    }

    /** The level as generated (before changes). */
    public GeneratedLevel generated() {
        return generated;
    }

    /** Change keys the level has no target for any more (kept in the file until removed). */
    public List<String> orphans() {
        return List.copyOf(orphans);
    }

    /** What the last save could not keep. */
    public List<String> warnings() {
        return warnings;
    }

    /** The last save's problem, or null. */
    public String problem() {
        return problem;
    }

    /**
     * Saves after the Map tab wrote the working map: the changes from the map plus the orphans, written atomically.
     * Returns the problem or null.
     */
    public String save() {
        try {
            PinnedDiff.Result diff = PinnedDiff.of(generated, Files.readString(workMap, StandardCharsets.UTF_8));
            pinned = pinned.withChanges(diff.changes(), orphans);
            write();
            warnings = List.copyOf(diff.warnings());
            for (String w : warnings) {
                LOG.warn(file.getFileName() + ": " + w);
            }
            problem = null;
            LOG.info("Saved pinned level " + file + " (" + pinned.changes().size() + " change(s), " + orphans.size()
                    + " orphaned)");
            return null;
        } catch (IOException | RuntimeException e) {
            problem = "Pinned level not saved: " + e.getMessage();
            LOG.warn(problem, e);
            return problem;
        }
    }

    /** Removes an orphaned change from the file at once. Returns the problem or null. */
    public String removeOrphan(String key) {
        if (!orphans.contains(key)) {
            return null;
        }
        try {
            pinned.removeChange(key);
            write();
            orphans.remove(key);
            return null;
        } catch (IOException | RuntimeException e) {
            problem = "Not removed: " + e.getMessage();
            LOG.warn(problem, e);
            return problem;
        }
    }

    private void write() throws IOException {
        MapFiles.writeAll(Map.of(file, pinned.toJson().getBytes(StandardCharsets.UTF_8)));
    }

    /** The level as saved (generated, changes applied), for Bake to Map from a pinned level. */
    public GeneratedLevel level() {
        GeneratedLevel level = new LevelGenerator(assets, steps).generate(pinned.source(),
                pinned.seed(), pinned.params());
        pinned.applyTo(level);
        return level;
    }

    private Bake.Plan bakePlan;
    private String bakeMessage;

    /**
     * Draws the tab's pinned-level strip above the Map tab: the source, seed and changes, Bake to Map, the orphans
     * with Remove buttons, and what the last save could not keep.
     *
     * @param mapDirty whether the working map has unsaved edits (Bake needs them saved)
     * @param blocked why the file cannot be written (a built-in demo), or null
     * @param baked called with a map file Bake wrote
     */
    public void drawHeader(boolean mapDirty, String blocked, java.util.function.Consumer<Path> baked) {
        ImGui.textDisabled("Pinned " + pinned.source() + " seed " + Long.toHexString(pinned.seed())
                .toUpperCase(java.util.Locale.ROOT) + ": " + pinned.changes().size() + " change(s)"
                + (orphans.isEmpty() ? "" : ", " + orphans.size() + " orphaned"));
        ImGui.sameLine();
        String why = blocked != null ? blocked : mapDirty ? "Save the map first (Ctrl+S): Bake uses the saved changes."
                : null;
        ImGui.beginDisabled(why != null);
        if (ImGui.smallButton("Bake to Map##pinnedBake")) {
            bakeMessage = bake(file.getFileName().toString().replaceFirst("\\.level\\.json$", ""), false, baked);
        }
        ImGui.endDisabled();
        if (ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled)) {
            ImGui.setTooltip(why != null ? why : "Writes the level with its changes to maps/ as an ordinary map");
        }
        if (bakePlan != null) {
            ImGui.sameLine();
            Theme.warning(bakePlan.file().getFileName() + " exists with other content.");
            ImGui.sameLine();
            if (ImGui.smallButton("Overwrite##pinnedBakeOverwrite")) {
                bakeMessage = writeBake(baked);
            }
            ImGui.sameLine();
            if (ImGui.smallButton("Cancel##pinnedBakeCancel")) {
                bakePlan = null;
            }
        }
        if (bakeMessage != null) {
            Theme.errorWrapped(bakeMessage);
        }
        if (problem != null) {
            Theme.errorWrapped(problem);
        }
        for (String w : warnings) {
            Theme.warningWrapped("Not kept: " + w);
        }
        if (!orphans.isEmpty() && ImGui.treeNode("Orphaned changes (" + orphans.size() + ")##pinnedOrphans")) {
            ImGui.textDisabled("Their targets are gone since the graph changed; they stay in the file until removed.");
            for (String key : List.copyOf(orphans)) {
                ImGui.beginDisabled(blocked != null);
                if (ImGui.smallButton("Remove##" + key)) {
                    removeOrphan(key);
                }
                ImGui.endDisabled();
                ImGui.sameLine();
                ImGui.textUnformatted(pinned.describe(key));
            }
            ImGui.treePop();
        }
    }

    /**
     * Bakes the saved level to {@code maps/<name>.tmx}; asks first (a pending plan) when that would replace other
     * content unless {@code overwrite}. Returns the problem or null.
     */
    String bake(String name, boolean overwrite, java.util.function.Consumer<Path> baked) {
        try {
            Bake.Plan plan = Bake.planMap(manifest.get(), level(), pinned.params(), name);
            if (plan.replacesOther() && !overwrite) {
                bakePlan = plan;
                return null;
            }
            bakePlan = plan;
            return writeBake(baked);
        } catch (IOException | RuntimeException e) {
            return "Not baked: " + e.getMessage();
        }
    }

    private String writeBake(java.util.function.Consumer<Path> baked) {
        try {
            Bake.write(bakePlan);
            Path f = bakePlan.file();
            bakePlan = null;
            LOG.info("Baked pinned level " + file.getFileName() + " to " + f);
            baked.accept(f);
            return null;
        } catch (IOException | RuntimeException e) {
            return "Not baked: " + e.getMessage();
        }
    }

    /** A bake waiting for Overwrite, or null (tests). */
    Bake.Plan pendingBake() {
        return bakePlan;
    }

    /** Deletes the working map and frees what generation loaded. */
    public void dispose() {
        assets.dispose();
        try (Stream<Path> files = Files.walk(workDir)) {
            for (Path p : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            LOG.warn("Could not delete " + workDir + ": " + e.getMessage());
        }
    }
}
