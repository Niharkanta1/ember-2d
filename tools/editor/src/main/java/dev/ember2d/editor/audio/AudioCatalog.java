package dev.ember2d.editor.audio;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.audio.AudioCategory;
import dev.ember2d.editor.assets.AssetIndex;
import dev.ember2d.editor.assets.AssetItem;
import dev.ember2d.editor.assets.AssetRef;
import dev.ember2d.editor.assets.AssetReferenceIndex;
import dev.ember2d.editor.assets.AssetStatus;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * A game's sound and music assets (F-064): one {@link AudioItem} per {@code sound} or {@code music} manifest entry,
 * with its header, its users in asset files (F-055) and in the game's code ({@code core/src} string literals, as F-070
 * finds scene IDs), and the checks. Headers are cached by size and modified time across builds.
 */
public final class AudioCatalog {

    /** Above this, a sound effect is likely too big for Android's SoundPool (decoded 16-bit samples). */
    static final long SOUNDPOOL_LIMIT = 1024 * 1024;
    static final int MAX_JAVA_FILES = 2000;

    private record Cached(long size, long modified, AudioInfo info, String error) {
    }

    private final List<AudioItem> items;
    private final Map<String, AudioItem> byId = new LinkedHashMap<>();
    private final List<AudioCheck> checks;
    private final Map<Path, Cached> cache;

    private AudioCatalog(List<AudioItem> items, List<AudioCheck> checks, Map<Path, Cached> cache) {
        this.items = List.copyOf(items);
        this.checks = List.copyOf(checks);
        this.cache = cache;
        for (AudioItem i : items) {
            byId.put(i.id(), i);
        }
    }

    public static AudioCatalog empty() {
        return new AudioCatalog(List.of(), List.of(), new HashMap<>());
    }

    /**
     * Builds the catalog. {@code previous} (or null) lends its header cache; {@code refs} may be null (no asset
     * users).
     */
    public static AudioCatalog build(Path gameRoot, AssetIndex assets, AssetReferenceIndex refs,
            AudioCatalog previous) {
        Map<Path, Cached> cache = new HashMap<>(previous == null ? Map.of() : previous.cache);
        Map<Path, Cached> used = new HashMap<>();
        Path assetsDir = assets.assetsDir();
        Map<String, Integer> limits = maxInstances(assetsDir);
        List<AssetItem> audio = new ArrayList<>();
        for (AssetItem a : assets.items()) {
            if (a.id() != null && ("sound".equals(a.type()) || "music".equals(a.type()))) {
                audio.add(a);
            }
        }
        List<String> ids = audio.stream().map(AssetItem::id).toList();
        Map<String, List<AudioItem.CodeUse>> code = codeUses(gameRoot, ids);
        Map<String, List<AudioItem.CodeUse>> data = dataUses(assetsDir, ids);
        List<AudioItem> items = new ArrayList<>();
        List<AudioCheck> checks = new ArrayList<>();
        for (AssetItem a : audio) {
            Path file = assetsDir.resolve(a.path()).normalize();
            boolean missing = a.status() == AssetStatus.MISSING_FILE || !Files.isRegularFile(file);
            AudioInfo info = null;
            String error = null;
            if (!missing) {
                Cached c = header(file, cache);
                used.put(file, c);
                info = c.info();
                error = c.error();
            }
            List<AssetRef> users = refs == null ? List.of() : refs.usersOf(a.id());
            List<AudioItem.CodeUse> other = new ArrayList<>(code.getOrDefault(a.id(), List.of()));
            for (AudioItem.CodeUse u : data.getOrDefault(a.id(), List.of())) {
                String rel = assetsDir.relativize(u.file()).toString().replace('\\', '/');
                if (users.stream().noneMatch(r -> r.user().equals(rel))) {
                    other.add(u);   // a data file F-055 does not read as a reference (weather ambience, ...)
                }
            }
            List<String> sceneMusic = sceneMusic(assetsDir, users);
            AudioItem item = new AudioItem(a.id(), a.type(), a.path(), file, missing ? 0 : a.bytes(), info,
                    "music".equals(a.type()) ? AudioCategory.MUSIC : AudioCategory.SFX,
                    limits.getOrDefault(a.id(), 0), users, sceneMusic, other);
            items.add(item);
            checks.addAll(checks(item, missing, error));
        }
        return new AudioCatalog(items, checks, used);
    }

    public List<AudioItem> items() {
        return items;
    }

    public AudioItem item(String id) {
        return byId.get(id);
    }

    public List<AudioCheck> checks() {
        return checks;
    }

    /** The checks of one item. */
    public List<AudioCheck> checks(String id) {
        return checks.stream().filter(c -> c.id().equals(id)).toList();
    }

    /** The music assets' IDs. */
    public List<String> musicIds() {
        return items.stream().filter(AudioItem::music).map(AudioItem::id).toList();
    }

    // ---- checks ----

    static List<AudioCheck> checks(AudioItem item, boolean missing, String headerError) {
        List<AudioCheck> out = new ArrayList<>();
        String lower = item.path().toLowerCase(Locale.ROOT);
        String ext = lower.contains(".") ? lower.substring(lower.lastIndexOf('.') + 1) : "";
        if (missing) {
            out.add(new AudioCheck(AudioCheck.Severity.ERROR, item.id(), "the file " + item.path() + " is missing"));
            return out;
        }
        if (!ext.equals("wav") && !ext.equals("ogg") && !ext.equals("mp3")) {
            out.add(new AudioCheck(AudioCheck.Severity.ERROR, item.id(), "." + ext
                    + " files are not played by libGDX; use WAV, OGG or MP3"));
        } else if (headerError != null) {
            out.add(new AudioCheck(AudioCheck.Severity.ERROR, item.id(), "cannot be read: " + headerError));
        } else if (item.info() != null && !item.info().playableWav()) {
            out.add(new AudioCheck(AudioCheck.Severity.ERROR, item.id(), item.info().format()
                    + (item.info().format().equals("WAV PCM") ? " " + item.info().bits() + "-bit" : "")
                    + " is not played by libGDX; save it as 16-bit PCM WAV or as OGG"));
        }
        if (!item.music()) {
            Long decoded = item.info() == null ? null : item.info().decodedBytes();
            long size = decoded != null ? decoded : item.bytes();
            if (size > SOUNDPOOL_LIMIT) {
                out.add(new AudioCheck(AudioCheck.Severity.WARNING, item.id(), String.format(Locale.ROOT,
                        "Large sound effect (%.1f MB %s; Android's SoundPool limit is about 1 MB): make it music or "
                                + "shorten it", size / (1024.0 * 1024.0), decoded != null ? "decoded" : "file")));
            }
        }
        if (item.assetUsers().isEmpty() && item.codeUsers().isEmpty()) {
            out.add(new AudioCheck(AudioCheck.Severity.INFO, item.id(), "not used by an asset or by code"));
        }
        return out;
    }

    // ---- helpers ----

    private static Cached header(Path file, Map<Path, Cached> cache) {
        long size;
        long modified;
        try {
            size = Files.size(file);
            modified = Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            return new Cached(-1, -1, null, e.getMessage());
        }
        Cached c = cache.get(file);
        if (c != null && c.size() == size && c.modified() == modified) {
            return c;
        }
        try {
            return new Cached(size, modified, AudioHeaders.read(file), null);
        } catch (IOException | RuntimeException e) {
            return new Cached(size, modified, null, e.getMessage());
        }
    }

    /** {@code maxInstances} per sound ID, from the manifest. */
    private static Map<String, Integer> maxInstances(Path assetsDir) {
        Map<String, Integer> out = new HashMap<>();
        try {
            JsonValue m = new JsonReader().parse(Files.readString(assetsDir.resolve("manifest.json")));
            JsonValue list = m.get("assets");
            for (JsonValue e = list == null ? null : list.child; e != null; e = e.next) {
                if (e.has("maxInstances") && e.has("id")) {
                    out.put(e.getString("id"), e.getInt("maxInstances", 0));
                }
            }
        } catch (IOException | RuntimeException e) {
            // no manifest: no limits
        }
        return out;
    }

    /** For each scene file that names the ID as its music: "scenes/main.scene.json - music, fade 1.0 s, loop". */
    private static List<String> sceneMusic(Path assetsDir, List<AssetRef> users) {
        List<String> out = new ArrayList<>();
        for (AssetRef r : users) {
            if (r.pointer().size() < 2 || !r.pointer().get(0).equals("settings") || !r.pointer().get(1).equals("music")) {
                continue;
            }
            try {
                JsonValue scene = new JsonReader().parse(Files.readString(assetsDir.resolve(r.user())));
                JsonValue music = scene.get("settings") == null ? null : scene.get("settings").get("music");
                float fade = music != null && music.isObject() ? music.getFloat("fade", 0f) : 0f;
                boolean loop = music == null || !music.isObject() || music.getBoolean("loop", true);
                out.add(String.format(Locale.ROOT, "%s - music, fade %.1f s%s", r.user(), fade,
                        loop ? ", loop" : ", once"));
            } catch (IOException | RuntimeException e) {
                out.add(r.user() + " - music");
            }
        }
        return out;
    }

    /** The lines in {@code core/src/main} Java files (not tests) that name each ID as a string literal. */
    static Map<String, List<AudioItem.CodeUse>> codeUses(Path gameRoot, List<String> ids) {
        return textUses(gameRoot == null ? null : gameRoot.resolve("core/src/main"), List.of(".java"), ids, true);
    }

    /**
     * The lines in the game's text data files (JSON other than the manifest, ink, Tiled, text) that name each ID as a
     * whole word, such as an ink tag {@code "^sfx: sfx.pop"} or a weather entry's ambient sound.
     */
    static Map<String, List<AudioItem.CodeUse>> dataUses(Path assetsDir, List<String> ids) {
        Map<String, List<AudioItem.CodeUse>> out = textUses(assetsDir,
                List.of(".json", ".ink", ".tmx", ".tsx", ".txt"), ids, false);
        Path manifest = assetsDir.resolve("manifest.json").normalize();
        out.values().forEach(l -> l.removeIf(u -> u.file().normalize().equals(manifest)));
        out.values().removeIf(List::isEmpty);
        return out;
    }

    static final long MAX_TEXT_BYTES = 4L * 1024 * 1024;

    private static Map<String, List<AudioItem.CodeUse>> textUses(Path dir, List<String> suffixes, List<String> ids,
            boolean quoted) {
        Map<String, List<AudioItem.CodeUse>> out = new HashMap<>();
        if (dir == null || !Files.isDirectory(dir) || ids.isEmpty()) {
            return out;
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(dir)) {
            files = walk.filter(f -> suffixes.stream().anyMatch(s -> f.toString().endsWith(s))
                    && Files.isRegularFile(f)).sorted().limit(MAX_JAVA_FILES).toList();
        } catch (IOException | RuntimeException e) {
            return out;
        }
        for (Path f : files) {
            List<String> lines;
            try {
                if (Files.size(f) > MAX_TEXT_BYTES) {
                    continue;
                }
                lines = Files.readAllLines(f, StandardCharsets.UTF_8);
            } catch (IOException | RuntimeException e) {
                continue;
            }
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                for (String id : ids) {
                    int at = quoted ? line.indexOf("\"" + id + "\"") : wordAt(line, id);
                    if (at >= 0) {
                        out.computeIfAbsent(id, k -> new ArrayList<>()).add(new AudioItem.CodeUse(f, i + 1,
                                excerpt(line, at)));
                    }
                }
            }
        }
        return out;
    }

    /** Where {@code id} occurs in {@code line} not as part of a longer ID, or -1. */
    static int wordAt(String line, String id) {
        for (int at = line.indexOf(id); at >= 0; at = line.indexOf(id, at + 1)) {
            int end = at + id.length();
            if ((at == 0 || !idChar(line.charAt(at - 1))) && (end == line.length() || !idChar(line.charAt(end)))) {
                return at;
            }
        }
        return -1;
    }

    private static boolean idChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '.' || c == '-';
    }

    /** The line, stripped, or about 100 characters around the match for long lines. */
    private static String excerpt(String line, int at) {
        String s = line.strip();
        if (s.length() <= 120) {
            return s;
        }
        int from = Math.max(0, at - 50);
        int to = Math.min(line.length(), at + 70);
        return (from > 0 ? "..." : "") + line.substring(from, to).strip() + (to < line.length() ? "..." : "");
    }
}
