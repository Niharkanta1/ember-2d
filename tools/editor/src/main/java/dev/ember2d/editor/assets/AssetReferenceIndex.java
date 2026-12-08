package dev.ember2d.editor.assets;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.editor.io.XmlTree;
import dev.ember2d.render.MaterialLibrary;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Which data files use which assets (F-055). Reads scenes, prefabs, clip sets, state machines, materials and Tiled
 * files (maps, tilesets, templates) under the assets folder; other files (the game's own JSON, ink, code) are not read.
 * Each file's candidate values are cached by size and modified time, so a rebuild parses only changed files; the
 * values are classified against the current manifest on every build.
 */
public final class AssetReferenceIndex {

    /** Built-in materials (F-035): always known, never in the manifest. */
    static final Set<String> BUILT_IN = Set.of(MaterialLibrary.WIND, MaterialLibrary.DISSOLVE, MaterialLibrary.SCROLL,
            MaterialLibrary.WATER);

    private static final Pattern LOOKS_LIKE_ID = Pattern.compile("[A-Za-z0-9_-]+\\.[^\\s]+");
    private static final Set<String> IMAGES = Set.of("png", "jpg", "jpeg");

    /** How a value was found, before it is checked against the manifest. */
    private enum Source { STRUCTURAL_ID, PREFAB_FIELD, LOOSE_STRING, MAP_CLASS, FILE_PATH }

    private record Candidate(String location, List<String> pointer, String value, Source source, Opener opener) {
    }

    private record Cached(long size, long modified, List<Candidate> candidates, String error) {
    }

    private final Map<String, Cached> cache;
    private final List<AssetRef> refs;
    private final List<String> unreadable;
    private final Map<String, Set<String>> regions;
    private final Map<String, List<AssetRef>> byTarget = new HashMap<>();
    private final Map<String, List<AssetRef>> byFile = new HashMap<>();
    private final Map<String, List<AssetRef>> byUser = new HashMap<>();
    private final Set<String> parsedThisBuild;

    private AssetReferenceIndex(Map<String, Cached> cache, List<AssetRef> refs, List<String> unreadable,
            Map<String, Set<String>> regions, Set<String> parsedThisBuild) {
        this.cache = cache;
        this.refs = List.copyOf(refs);
        this.unreadable = List.copyOf(unreadable);
        this.regions = regions;
        this.parsedThisBuild = Set.copyOf(parsedThisBuild);
        for (AssetRef r : this.refs) {
            Map<String, List<AssetRef>> by = r.kind() == RefKind.FILE_PATH ? byFile : byTarget;
            by.computeIfAbsent(r.target(), k -> new ArrayList<>()).add(r);
            byUser.computeIfAbsent(r.user(), k -> new ArrayList<>()).add(r);
        }
    }

    /** An index with nothing in it. */
    public static AssetReferenceIndex empty() {
        return new AssetReferenceIndex(new HashMap<>(), List.of(), List.of(), new HashMap<>(), Set.of());
    }

    /**
     * Reads the user files listed in {@code assets} (files on disk) and classifies their values against its manifest.
     *
     * @param previous the last index, whose per-file cache is reused for unchanged files (or null)
     */
    public static AssetReferenceIndex build(Path assetsDir, AssetIndex assets, AssetReferenceIndex previous) {
        Map<String, Cached> cache = new HashMap<>();
        Set<String> parsed = new HashSet<>();
        Map<String, AssetItem> listedById = new HashMap<>();
        Set<String> onDisk = new HashSet<>();
        for (AssetItem item : assets.items()) {
            if (item.status() != AssetStatus.MISSING_FILE) {
                onDisk.add(item.path());
            }
            if (item.id() != null && (item.status() == AssetStatus.OK || item.status() == AssetStatus.MISSING_FILE)) {
                listedById.putIfAbsent(item.id(), item);
            }
        }
        Set<String> prefixes = new HashSet<>();
        for (String id : listedById.keySet()) {
            int dot = id.indexOf('.');
            if (dot > 0) {
                prefixes.add(id.substring(0, dot));
            }
        }

        List<AssetRef> refs = new ArrayList<>();
        List<String> unreadable = new ArrayList<>();
        for (AssetItem item : assets.items()) {
            String path = item.path();
            if (item.status() == AssetStatus.MISSING_FILE || userKind(path) == null) {
                continue;
            }
            Path file = assetsDir.resolve(path);
            Cached cached;
            try {
                long size = Files.size(file);
                long modified = Files.getLastModifiedTime(file).toMillis();
                Cached old = previous == null ? null : previous.cache.get(path);
                if (old != null && old.size == size && old.modified == modified) {
                    cached = old;
                } else {
                    cached = read(file, path, size, modified);
                    parsed.add(path);
                }
            } catch (IOException e) {
                cached = new Cached(-1, -1, List.of(), e.getMessage());
            }
            cache.put(path, cached);
            if (cached.error != null) {
                unreadable.add(path + ": " + cached.error);
                continue;
            }
            for (Candidate c : cached.candidates) {
                AssetRef ref = classify(path, c, listedById, prefixes, onDisk);
                if (ref != null) {
                    refs.add(ref);
                }
            }
        }

        Map<String, Set<String>> regions = new HashMap<>();
        List<AssetRef> checked = new ArrayList<>(refs.size());
        for (AssetRef r : refs) {
            if (r.region() != null && r.state() == AssetRef.State.OK) {
                AssetItem atlas = listedById.get(r.target());
                if (atlas != null && "atlas".equals(atlas.type())) {
                    Set<String> names = regions.computeIfAbsent(r.target(),
                            k -> readRegions(assetsDir.resolve(atlas.path())));
                    if (names != null && !names.contains(r.region())) {
                        r = new AssetRef(r.user(), r.location(), r.target(), r.region(), r.kind(),
                                AssetRef.State.MISSING_REGION, r.opener(), r.pointer());
                    }
                }
            }
            checked.add(r);
        }
        // files loaded by another asset (atlas pages, particle images, font pages) are used by it (F-054)
        for (AssetItem item : assets.items()) {
            if (item.status() == AssetStatus.LOADED_BY_OTHER && item.loadedBy() != null
                    && checked.stream().noneMatch(r -> r.kind() == RefKind.FILE_PATH
                            && r.user().equals(item.loadedBy()) && r.target().equals(item.path()))) {
                checked.add(new AssetRef(item.loadedBy(), item.loadedBy() + " · loads it", item.path(), null,
                        RefKind.FILE_PATH, AssetRef.State.OK, Opener.asset(item.loadedBy()), List.of()));
            }
        }
        return new AssetReferenceIndex(cache, checked, unreadable, regions, parsed);
    }

    /** Every reference. */
    public List<AssetRef> refs() {
        return refs;
    }

    /** References to a manifest or prefab ID. */
    public List<AssetRef> usersOf(String id) {
        return byTarget.getOrDefault(id, List.of());
    }

    /** References to a file path (Tiled files, loaders), relative to the assets folder. */
    public List<AssetRef> usersOfFile(String path) {
        return byFile.getOrDefault(path, List.of());
    }

    /** Everything a file refers to. */
    public List<AssetRef> usesOf(String userFile) {
        return byUser.getOrDefault(userFile, List.of());
    }

    /** What one scene entity refers to. */
    public List<AssetRef> usesOfEntity(String sceneFile, String entityId) {
        return usesOf(sceneFile).stream()
                .filter(r -> r.opener().kind() == Opener.Kind.SCENE_ENTITY && entityId.equals(r.opener().key()))
                .toList();
    }

    /** Files that could not be read, as "path: error". */
    public List<String> unreadable() {
        return unreadable;
    }

    /** The region names of an atlas read during the build, or null when unknown or unreadable. */
    public Set<String> regionsOf(String atlasId) {
        return regions.get(atlasId);
    }

    /** The files parsed by this build (not taken from the cache); for tests. */
    Set<String> parsedThisBuild() {
        return parsedThisBuild;
    }

    /** Whether a file is a Tiled file, which F-055 never rewrites. */
    public static boolean isTiledFile(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".tmx") || lower.endsWith(".tmj") || lower.endsWith(".tsx") || lower.endsWith(".tx");
    }

    // ---- reading ----

    private enum UserKind { SCENE, PREFAB, CLIPS, ASM, MATERIAL, TILED_XML, TILED_JSON }

    private static UserKind userKind(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.startsWith("scenes/") && lower.endsWith(".scene.json")) {
            return UserKind.SCENE;
        }
        if (lower.startsWith("prefabs/") && lower.endsWith(".json")) {
            return UserKind.PREFAB;
        }
        if (lower.endsWith(".clips.json")) {
            return UserKind.CLIPS;
        }
        if (lower.endsWith(".asm.json")) {
            return UserKind.ASM;
        }
        if (lower.endsWith(".material.json")) {
            return UserKind.MATERIAL;
        }
        if (lower.endsWith(".tmx") || lower.endsWith(".tsx") || lower.endsWith(".tx")) {
            return UserKind.TILED_XML;
        }
        if (lower.endsWith(".tmj")) {
            return UserKind.TILED_JSON;
        }
        return null;
    }

    private static Cached read(Path file, String path, long size, long modified) {
        UserKind kind = userKind(path);
        List<Candidate> out = new ArrayList<>();
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (kind == UserKind.TILED_XML) {
                XmlTree.Element root = XmlTree.parse(text, path);
                xml(root, path, folderOf(path), mapOpener(path), out);
            } else {
                JsonValue root = new JsonReader().parse(text);
                if (root == null) {
                    throw new IOException("empty file");
                }
                switch (kind) {
                    case SCENE -> scene(root, path, out);
                    case PREFAB -> {
                        String id = path.substring("prefabs/".length(), path.length() - ".json".length());
                        JsonValue components = root.get("components");
                        if (components != null) {
                            loose(components, List.of("components"), "prefab " + id + " · ", "",
                                    new Opener(Opener.Kind.PREFAB, path, id), out);
                        }
                    }
                    case CLIPS -> keyed(root, new ArrayList<>(), path, Set.of("sheet", "atlas"),
                            new Opener(Opener.Kind.ANIMATION, path, null), out);
                    case ASM -> keyed(root, new ArrayList<>(), path, Set.of("clipSet"),
                            new Opener(Opener.Kind.ANIMATION, path, null), out);
                    case MATERIAL -> material(root, path, out);
                    case TILED_JSON -> tmj(root, new ArrayList<>(), path, folderOf(path), mapOpener(path), out);
                    default -> {
                    }
                }
            }
            return new Cached(size, modified, List.copyOf(out), null);
        } catch (IOException | RuntimeException e) {
            return new Cached(size, modified, List.of(), e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    private static Opener mapOpener(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".tmx") || lower.endsWith(".tmj") ? new Opener(Opener.Kind.MAP, path, null)
                : Opener.asset(path);
    }

    private static void scene(JsonValue root, String path, List<Candidate> out) {
        String name = path.substring("scenes/".length(), path.length() - ".scene.json".length());
        Opener file = Opener.asset(path);
        JsonValue settings = root.get("settings");
        if (settings != null && settings.isObject()) {
            JsonValue map = settings.get("map");
            if (map != null && map.isString()) {
                out.add(new Candidate("scene " + name + " · settings · map", List.of("settings", "map"),
                        map.asString(), Source.STRUCTURAL_ID, file));
            }
            JsonValue music = settings.get("music");
            if (music != null && music.isObject() && music.get("id") != null && music.get("id").isString()) {
                out.add(new Candidate("scene " + name + " · settings · music", List.of("settings", "music", "id"),
                        music.getString("id"), Source.STRUCTURAL_ID, file));
            } else if (music != null && music.isString()) {
                out.add(new Candidate("scene " + name + " · settings · music", List.of("settings", "music"),
                        music.asString(), Source.STRUCTURAL_ID, file));
            }
        }
        JsonValue entities = root.get("entities");
        if (entities == null || !entities.isArray()) {
            return;
        }
        int i = 0;
        for (JsonValue e = entities.child; e != null; e = e.next, i++) {
            String id = e.getString("id", "#" + i);
            String label = e.getString("name", null);
            String where = "scene " + name + " · entity " + (label == null ? "" : "\"" + label + "\" ") + "("
                    + (id.length() > 8 ? id.substring(0, 8) : id) + ") · ";
            Opener opener = new Opener(Opener.Kind.SCENE_ENTITY, path, id);
            JsonValue prefab = e.get("prefab");
            if (prefab != null && prefab.isString()) {
                out.add(new Candidate(where + "prefab", List.of("entities", "#" + i, "prefab"), prefab.asString(),
                        Source.PREFAB_FIELD, opener));
            }
            JsonValue components = e.get("components");
            if (components != null) {
                loose(components, List.of("entities", "#" + i, "components"), where, "", opener, out);
            }
        }
    }

    /** Every string under a components object; the label is {@code Type.field[.sub][n]}. */
    private static void loose(JsonValue value, List<String> pointer, String where, String label, Opener opener,
            List<Candidate> out) {
        if (value.isString()) {
            out.add(new Candidate(where + label, pointer, value.asString(), Source.LOOSE_STRING, opener));
            return;
        }
        int i = 0;
        for (JsonValue c = value.child; c != null; c = c.next, i++) {
            List<String> p = new ArrayList<>(pointer);
            String l;
            if (value.isArray()) {
                p.add("#" + i);
                l = label + "[" + i + "]";
            } else {
                p.add(c.name);
                l = label.isEmpty() ? c.name : label + "." + c.name;
            }
            loose(c, p, where, l, opener, out);
        }
    }

    /** Strings under the given keys anywhere in the file. */
    private static void keyed(JsonValue value, List<String> pointer, String path, Set<String> keys, Opener opener,
            List<Candidate> out) {
        int i = 0;
        for (JsonValue c = value.child; c != null; c = c.next, i++) {
            List<String> p = new ArrayList<>(pointer);
            p.add(value.isArray() ? "#" + i : c.name);
            if (value.isObject() && keys.contains(c.name) && c.isString()) {
                out.add(new Candidate(path + " · " + label(p), p, c.asString(), Source.STRUCTURAL_ID, opener));
            } else if (c.isObject() || c.isArray()) {
                keyed(c, p, path, keys, opener, out);
            }
        }
    }

    private static void material(JsonValue root, String path, List<Candidate> out) {
        Opener opener = new Opener(Opener.Kind.MATERIAL, path, null);
        for (String key : List.of("fragment", "vertex")) {
            JsonValue v = root.get(key);
            if (v != null && v.isString()) {
                out.add(new Candidate(path + " · " + key, List.of(key), v.asString(), Source.STRUCTURAL_ID, opener));
            }
        }
        JsonValue textures = root.get("textures");
        if (textures != null && textures.isObject()) {
            for (JsonValue t = textures.child; t != null; t = t.next) {
                if (t.isString()) {
                    out.add(new Candidate(path + " · textures." + t.name, List.of("textures", t.name), t.asString(),
                            Source.STRUCTURAL_ID, opener));
                }
            }
        }
    }

    private static void xml(XmlTree.Element e, String path, String folder, Opener opener, List<Candidate> out) {
        String where = path + " · ";
        switch (e.name) {
            case "tileset" -> {
                if (e.attr("source") != null) {
                    out.add(new Candidate(where + "tileset " + e.attrOr("firstgid", ""), List.of(),
                            resolve(folder, e.attr("source")), Source.FILE_PATH, opener));
                }
            }
            case "image" -> {
                if (e.attr("source") != null) {
                    out.add(new Candidate(where + "image", List.of(), resolve(folder, e.attr("source")),
                            Source.FILE_PATH, opener));
                }
            }
            case "object" -> {
                String id = e.attr("id");
                String label = id == null ? "template object" : "object " + id;
                if (e.attr("template") != null) {
                    out.add(new Candidate(where + label + " · template", List.of(),
                            resolve(folder, e.attr("template")), Source.FILE_PATH, opener));
                }
                for (String key : List.of("type", "class")) {
                    if (e.attr(key) != null && !e.attr(key).isEmpty()) {
                        out.add(new Candidate(where + label + " · class", List.of(), e.attr(key), Source.MAP_CLASS,
                                opener));
                    }
                }
            }
            case "property" -> {
                String type = e.attrOr("type", "string");
                String value = e.attr("value") != null ? e.attr("value") : e.text();
                if (value != null && !value.isEmpty()) {
                    String label = where + "property " + e.attrOr("name", "?");
                    if (type.equals("file")) {
                        out.add(new Candidate(label, List.of(), resolve(folder, value), Source.FILE_PATH, opener));
                    } else if (type.equals("string")) {
                        out.add(new Candidate(label, List.of(), value, Source.LOOSE_STRING, opener));
                    }
                }
            }
            default -> {
            }
        }
        for (XmlTree.Element child : e.elements()) {
            xml(child, path, folder, opener, out);
        }
    }

    private static void tmj(JsonValue value, List<String> pointer, String path, String folder, Opener opener,
            List<Candidate> out) {
        String where = path + " · ";
        if (value.isObject()) {
            for (String key : List.of("source", "image", "template")) {
                JsonValue v = value.get(key);
                if (v != null && v.isString() && !v.asString().isEmpty()) {
                    out.add(new Candidate(where + key, List.of(), resolve(folder, v.asString()), Source.FILE_PATH,
                            opener));
                }
            }
            if (value.has("id") && (value.has("x") || value.has("template"))) {   // an object
                for (String key : List.of("type", "class")) {
                    String v = value.getString(key, null);
                    if (v != null && !v.isEmpty()) {
                        out.add(new Candidate(where + "object " + value.getString("id", "?") + " · class", List.of(),
                                v, Source.MAP_CLASS, opener));
                    }
                }
            }
            if (value.has("name") && value.has("value") && value.has("type") && !value.has("x")) {   // a property
                String type = value.getString("type", "string");
                JsonValue v = value.get("value");
                if (v.isString() && !v.asString().isEmpty()) {
                    String label = where + "property " + value.getString("name", "?");
                    if (type.equals("file")) {
                        out.add(new Candidate(label, List.of(), resolve(folder, v.asString()), Source.FILE_PATH,
                                opener));
                    } else if (type.equals("string")) {
                        out.add(new Candidate(label, List.of(), v.asString(), Source.LOOSE_STRING, opener));
                    }
                }
            }
        }
        for (JsonValue c = value.child; c != null; c = c.next) {
            if (c.isObject() || c.isArray()) {
                tmj(c, pointer, path, folder, opener, out);
            }
        }
    }

    private static String label(List<String> pointer) {
        StringBuilder b = new StringBuilder();
        for (String p : pointer) {
            if (p.startsWith("#")) {
                b.append('[').append(p.substring(1)).append(']');
            } else {
                if (b.length() > 0) {
                    b.append('.');
                }
                b.append(p);
            }
        }
        return b.toString();
    }

    private static String folderOf(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash + 1);
    }

    /** {@code folder + relative}, with {@code .} and {@code ..} resolved; '/' separators. */
    static String resolve(String folder, String relative) {
        String joined = (folder + relative.replace('\\', '/'));
        List<String> parts = new ArrayList<>();
        for (String p : joined.split("/")) {
            if (p.isEmpty() || p.equals(".")) {
                continue;
            }
            if (p.equals("..") && !parts.isEmpty() && !parts.get(parts.size() - 1).equals("..")) {
                parts.remove(parts.size() - 1);
            } else {
                parts.add(p);
            }
        }
        return String.join("/", parts);
    }

    // ---- classifying ----

    private static AssetRef classify(String user, Candidate c, Map<String, AssetItem> listed, Set<String> prefixes,
            Set<String> onDisk) {
        String v = c.value();
        switch (c.source()) {
            case FILE_PATH -> {
                return ref(user, c, v, null, RefKind.FILE_PATH,
                        onDisk.contains(v) ? AssetRef.State.OK : AssetRef.State.MISSING_FILE);
            }
            case PREFAB_FIELD -> {
                return ref(user, c, v, null, RefKind.PREFAB,
                        listed.containsKey(v) || onDisk.contains("prefabs/" + v + ".json") ? AssetRef.State.OK
                                : AssetRef.State.MISSING_ID);
            }
            case MAP_CLASS -> {
                boolean prefab = (listed.containsKey(v) && "prefab".equals(listed.get(v).type()))
                        || onDisk.contains("prefabs/" + v + ".json");
                return prefab ? ref(user, c, v, null, RefKind.PREFAB, AssetRef.State.OK) : null;
            }
            case STRUCTURAL_ID -> {
                if (v.isEmpty()) {
                    return null;
                }
                if (listed.containsKey(v) || BUILT_IN.contains(v)) {
                    return ref(user, c, v, null, RefKind.ID, AssetRef.State.OK);
                }
                int slash = v.indexOf('/');
                if (slash > 0 && listed.containsKey(v.substring(0, slash))) {
                    return ref(user, c, v.substring(0, slash), v.substring(slash + 1), RefKind.ID, AssetRef.State.OK);
                }
                return ref(user, c, slash > 0 ? v.substring(0, slash) : v, slash > 0 ? v.substring(slash + 1) : null,
                        RefKind.ID, AssetRef.State.MISSING_ID);
            }
            case LOOSE_STRING -> {
                if (listed.containsKey(v) || BUILT_IN.contains(v)) {
                    return ref(user, c, v, null, RefKind.ID, AssetRef.State.OK);
                }
                int slash = v.indexOf('/');
                String asset = slash > 0 ? v.substring(0, slash) : v;
                String region = slash > 0 ? v.substring(slash + 1) : null;
                if (slash > 0 && listed.containsKey(asset)) {
                    return ref(user, c, asset, region, RefKind.ID, AssetRef.State.OK);
                }
                int dot = asset.indexOf('.');
                if (dot > 0 && prefixes.contains(asset.substring(0, dot)) && LOOKS_LIKE_ID.matcher(asset).matches()
                        && !isFileName(asset)) {
                    return ref(user, c, asset, region, RefKind.ID, AssetRef.State.MISSING_ID);
                }
                return null;
            }
            default -> {
                return null;
            }
        }
    }

    /** "hero.png" in a text field is a file name, not an ID with prefix "hero". */
    private static boolean isFileName(String s) {
        String lower = s.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        return dot > 0 && (IMAGES.contains(lower.substring(dot + 1)) || lower.endsWith(".json"));
    }

    private static AssetRef ref(String user, Candidate c, String target, String region, RefKind kind,
            AssetRef.State state) {
        return new AssetRef(user, c.location(), target, region, kind, state, c.opener(), c.pointer());
    }

    // ---- atlases ----

    /** Region names in an atlas file (lines without ':' that are not page image names); null if unreadable. */
    static Set<String> readRegions(Path atlas) {
        try {
            Set<String> names = new LinkedHashSet<>();
            for (String line : Files.readAllLines(atlas, StandardCharsets.UTF_8)) {
                String t = line.trim();
                if (t.isEmpty() || t.contains(":")) {
                    continue;
                }
                String lower = t.toLowerCase(Locale.ROOT);
                int dot = lower.lastIndexOf('.');
                if (dot > 0 && IMAGES.contains(lower.substring(dot + 1))) {
                    continue;   // a page
                }
                names.add(t);
            }
            return names;
        } catch (IOException e) {
            return null;
        }
    }
}
