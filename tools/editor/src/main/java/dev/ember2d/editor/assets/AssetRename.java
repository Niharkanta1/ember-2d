package dev.ember2d.editor.assets;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.Log;
import dev.ember2d.tools.assets.ManifestTool;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Moving or renaming a manifest-listed asset (F-055): the file moves, its manifest entry gets the new path and ID (other
 * keys kept), and every JSON data file that uses the old ID is rewritten. Tiled files and code are listed for the
 * developer to fix. Only the listed string values change; every other byte of each file stays.
 */
public final class AssetRename {

    private static final Log LOG = Log.get("editor.assets");

    /** Files that refer to others by relative path: renamed only within their folder. */
    private static final Set<String> RELATIVE_PATH_FILES = Set.of("tmx", "tmj", "tsx", "atlas", "fnt", "p");

    /**
     * What a rename will do.
     *
     * @param updates  JSON references rewritten to the new ID
     * @param manual   references the developer must fix (Tiled files; file paths to the old path)
     * @param blockers why the rename cannot run; empty when it can
     */
    public record Plan(String from, String to, String oldId, String newId, List<AssetRef> updates,
            List<AssetRef> manual, List<String> blockers) {
        public Plan {
            updates = List.copyOf(updates);
            manual = List.copyOf(manual);
            blockers = List.copyOf(blockers);
        }

        public boolean runnable() {
            return blockers.isEmpty();
        }
    }

    /** What a rename did: the files written or moved, and the failure that stopped it (null when none). */
    public record Result(List<String> written, String failure) {
        public Result {
            written = List.copyOf(written);
        }
    }

    private AssetRename() {
    }

    /** Why this file cannot be renamed here at all, or null. */
    public static String unsupported(AssetItem item) {
        if (item == null || item.id() == null || item.status() != AssetStatus.OK) {
            return "Only files listed in the manifest can be renamed here.";
        }
        if ("prefab".equals(item.type())) {
            return "Rename prefabs in the Prefabs panel.";
        }
        if ("scene".equals(item.type())) {
            return "Scenes cannot be renamed here.";
        }
        return null;
    }

    /** The ID Update Manifest would give a file at {@code newPath}, unique against the manifest except {@code oldId}. */
    public static String suggestedId(Path assetsDir, AssetIndex assets, String newPath, String oldId) {
        Set<String> taken = takenIds(assets, oldId);
        String id = ManifestTool.idFor(assetsDir, normalize(newPath), taken);
        return id == null ? oldId : id;
    }

    public static Plan plan(Path assetsDir, AssetIndex assets, AssetReferenceIndex refs, String from, String to,
            String newId) {
        AssetItem item = assets.item(from);
        List<String> blockers = new ArrayList<>();
        String why = unsupported(item);
        String oldId = item == null ? null : item.id();
        String target = normalize(to);
        String id = newId == null ? "" : newId.strip();
        if (why != null) {
            blockers.add(why);
        }
        String pathProblem = pathProblem(target);
        if (pathProblem != null) {
            blockers.add(pathProblem);
        }
        boolean moves = !target.equals(from);
        if (pathProblem == null && moves && !target.equalsIgnoreCase(from) && Files.exists(assetsDir.resolve(target))) {
            blockers.add(target + " already exists.");
        }
        if (pathProblem == null && moves && RELATIVE_PATH_FILES.contains(extension(from))
                && !folder(from).equals(folder(target))) {
            blockers.add("." + extension(from) + " files name other files by relative path; rename them within "
                    + folder(from).replaceAll("/$", "").replaceAll("^$", "the assets root") + ".");
        }
        if (pathProblem == null && moves && !extension(from).equals(extension(target))) {
            blockers.add("Keep the file extension (." + extension(from) + ").");
        }
        if (id.isEmpty()) {
            blockers.add("The ID is empty.");
        } else if (id.contains("/") || id.chars().anyMatch(Character::isWhitespace)) {
            blockers.add("IDs cannot contain '/' or spaces.");
        } else if (!id.equals(oldId) && (takenIds(assets, oldId).contains(id)
                || AssetReferenceIndex.BUILT_IN.contains(id))) {
            blockers.add("The ID " + id + " is taken.");
        }
        if (!moves && id.equals(oldId)) {
            blockers.add("Nothing to change.");
        }
        if (assets.problems().stream().anyMatch(p -> p.startsWith("manifest.json is") || p.startsWith("manifest.json has"))) {
            blockers.add("Fix manifest.json first.");
        }

        List<AssetRef> updates = new ArrayList<>();
        List<AssetRef> manual = new ArrayList<>();
        if (oldId != null) {
            boolean idChanges = !id.equals(oldId);
            for (AssetRef r : refs.usersOf(oldId)) {
                if (!idChanges) {
                    continue;
                }
                if (r.rewritable()) {
                    updates.add(r);
                } else {
                    manual.add(r);
                }
            }
            if (moves) {
                for (AssetRef r : refs.usersOfFile(from)) {
                    if (r.user().equals(item.loadedBy())) {
                        continue;
                    }
                    manual.add(r);
                }
            }
        }
        return new Plan(from, target, oldId, id, updates, manual, blockers);
    }

    /**
     * Runs a plan: works out every new file text first (nothing is written if one fails), then moves the file and
     * writes the manifest and each user atomically. Stops at the first failure; earlier writes stay and are listed.
     */
    public static Result execute(Path assetsDir, Plan plan) {
        if (!plan.runnable()) {
            return new Result(List.of(), "The rename is blocked: " + String.join(" ", plan.blockers()));
        }
        Map<String, String> texts = new LinkedHashMap<>();
        try {
            texts.put("manifest.json", manifestText(assetsDir, plan));
            Map<String, Map<List<String>, String>> byUser = new LinkedHashMap<>();
            for (AssetRef r : plan.updates()) {
                String value = r.region() == null ? plan.newId() : plan.newId() + "/" + r.region();
                byUser.computeIfAbsent(r.user(), k -> new LinkedHashMap<>()).put(r.pointer(), value);
            }
            for (Map.Entry<String, Map<List<String>, String>> e : byUser.entrySet()) {
                String text = Files.readString(assetsDir.resolve(e.getKey()), StandardCharsets.UTF_8);
                try {
                    texts.put(e.getKey(), JsonStrings.replace(text, e.getValue()));
                } catch (IOException ex) {
                    throw new IOException(e.getKey() + ": " + ex.getMessage(), ex);
                }
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("Rename " + plan.from() + " -> " + plan.to() + ": nothing was changed", e);
            return new Result(List.of(), "Nothing was changed: " + e.getMessage());
        }

        List<String> written = new ArrayList<>();
        String current = "moving " + plan.from();
        try {
            if (!plan.to().equals(plan.from())) {
                Path to = assetsDir.resolve(plan.to());
                Files.createDirectories(to.getParent());
                Files.move(assetsDir.resolve(plan.from()), to);
                written.add(plan.from() + " -> " + plan.to());
            }
            for (Map.Entry<String, String> e : texts.entrySet()) {
                String user = e.getKey().equals(plan.from()) ? plan.to() : e.getKey();
                current = "writing " + user;
                writeAtomically(assetsDir.resolve(user), e.getValue());
                written.add(user);
            }
            LOG.info("Renamed " + plan.oldId() + " (" + plan.from() + ") to " + plan.newId() + " (" + plan.to()
                    + "); wrote " + written);
            return new Result(written, null);
        } catch (IOException | RuntimeException e) {
            LOG.error("Rename " + plan.from() + " stopped while " + current + "; already written: " + written, e);
            return new Result(written, "Stopped while " + current + ": " + e.getMessage());
        }
    }

    private static String manifestText(Path assetsDir, Plan plan) throws IOException {
        Path manifest = assetsDir.resolve("manifest.json");
        String text = Files.readString(manifest, StandardCharsets.UTF_8);
        JsonValue assets = new JsonReader().parse(text).get("assets");
        int index = 0;
        for (JsonValue e = assets.child; e != null; e = e.next, index++) {
            if (e.isObject() && plan.from().equals(e.getString("path", null))) {
                Map<List<String>, String> values = new LinkedHashMap<>();
                if (!plan.to().equals(plan.from())) {
                    values.put(List.of("assets", "#" + index, "path"), plan.to());
                }
                if (!plan.newId().equals(plan.oldId())) {
                    values.put(List.of("assets", "#" + index, "id"), plan.newId());
                }
                return JsonStrings.replace(text, values);
            }
        }
        throw new IOException("manifest.json has no entry for " + plan.from());
    }

    private static void writeAtomically(Path file, String text) throws IOException {
        Path temp = file.resolveSibling(file.getFileName() + ".rename.tmp");
        Files.writeString(temp, text, StandardCharsets.UTF_8);
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.deleteIfExists(temp);
            throw e;
        }
    }

    private static Set<String> takenIds(AssetIndex assets, String except) {
        Set<String> taken = new HashSet<>();
        for (AssetItem i : assets.items()) {
            if (i.id() != null && (i.status() == AssetStatus.OK || i.status() == AssetStatus.MISSING_FILE)
                    && !i.id().equals(except)) {
                taken.add(i.id());
            }
        }
        return taken;
    }

    /** Why a target path is not allowed, or null. */
    static String pathProblem(String path) {
        if (path.isEmpty() || path.endsWith("/")) {
            return "Type the new path of the file, for example gfx/items/coin.png.";
        }
        String folderProblem = ImportPlan.folderProblem(path);
        if (folderProblem != null) {
            return folderProblem;
        }
        if (path.equals("manifest.json")) {
            return "That name is the manifest's.";
        }
        return null;
    }

    static String normalize(String path) {
        String p = path == null ? "" : path.strip().replace('\\', '/');
        while (p.startsWith("./")) {
            p = p.substring(2);
        }
        return p.replaceAll("/+", "/");
    }

    private static String folder(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash + 1);
    }

    private static String extension(String path) {
        String file = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        int dot = file.lastIndexOf('.');
        return dot < 0 ? "" : file.substring(dot + 1);
    }
}
