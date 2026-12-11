package dev.ember2d.editor.project;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Tags on the games of the Workspace panel, for filtering. The preset tags are {@link #PRESETS}; any other text is a
 * custom tag. Kept in the editor's own folder ({@code ~/.ember2d/editor/game-tags.json}), keyed by game folder, so
 * games (and the built-in demos, which the editor never writes) stay unchanged.
 * <p>
 * A game without saved tags gets defaults: built-in demos {@code Demo} plus the genre their name shows
 * ({@code demo-platformer} gives {@code Platformer}), games made with New Game {@code Custom}.
 */
public final class GameTags {

    public static final String DEMO = "Demo";
    public static final String CUSTOM = "Custom";
    public static final List<String> PRESETS = List.of(DEMO, "Platformer", "Shooter", "RPG", CUSTOM);
    public static final int MAX_LENGTH = 24;

    private static final int SCHEMA_VERSION = 1;
    private final Path file;
    private final Map<Path, List<String>> saved = new LinkedHashMap<>();

    public GameTags(Path file) {
        this.file = file == null ? null : file.toAbsolutePath().normalize();
    }

    /** The file next to the workspace state. */
    public static Path defaultFile(WorkspaceStore store) {
        return store.file().resolveSibling("game-tags.json");
    }

    /** Reads the file; a missing file is no tags saved, an unreadable one is reported and ignored. */
    public GameTags load() throws IOException {
        saved.clear();
        if (file == null || !Files.exists(file)) {
            return this;
        }
        JsonValue root;
        try {
            root = new JsonReader().parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new IOException(file + ": not valid JSON (" + e.getMessage() + ")", e);
        }
        JsonValue games = root == null ? null : root.get("games");
        if (games != null) {
            for (JsonValue g = games.child; g != null; g = g.next) {
                List<String> tags = new ArrayList<>();
                if (g.isArray()) {
                    for (JsonValue t = g.child; t != null; t = t.next) {
                        String tag = clean(t.asString());
                        if (tag != null && !contains(tags, tag)) {
                            tags.add(tag);
                        }
                    }
                }
                saved.put(key(Path.of(g.name)), tags);
            }
        }
        return this;
    }

    /** Writes the file (through a temporary file, so a crash never leaves half a file). */
    public void save() throws IOException {
        if (file == null) {
            return;
        }
        JsonValue root = new JsonValue(JsonValue.ValueType.object);
        root.addChild("schemaVersion", new JsonValue(SCHEMA_VERSION));
        JsonValue games = new JsonValue(JsonValue.ValueType.object);
        for (Map.Entry<Path, List<String>> e : saved.entrySet()) {
            JsonValue tags = new JsonValue(JsonValue.ValueType.array);
            for (String t : e.getValue()) {
                tags.addChild(new JsonValue(t));
            }
            games.addChild(e.getKey().toString(), tags);
        }
        root.addChild("games", games);
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, root.prettyPrint(JsonWriter.OutputType.json, 100) + "\n", StandardCharsets.UTF_8);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** A game's tags: saved ones, else the defaults. */
    public List<String> tags(ProjectInspector.GameProject game) {
        List<String> s = saved.get(key(game.root()));
        return s != null ? List.copyOf(s) : defaults(game);
    }

    /** Whether the game's tags were set by the user (not defaults). */
    public boolean edited(ProjectInspector.GameProject game) {
        return saved.containsKey(key(game.root()));
    }

    public static List<String> defaults(ProjectInspector.GameProject game) {
        if (!game.builtInDemo()) {
            return List.of(CUSTOM);
        }
        List<String> tags = new ArrayList<>();
        tags.add(DEMO);
        String name = game.name().toLowerCase(Locale.ROOT);
        if (name.contains("platformer")) {
            tags.add("Platformer");
        }
        if (name.contains("shooter")) {
            tags.add("Shooter");
        }
        if (name.contains("rpg")) {
            tags.add("RPG");
        }
        return List.copyOf(tags);
    }

    /** Sets a game's tags (cleaned, duplicates ignored case-insensitively). */
    public void set(ProjectInspector.GameProject game, Collection<String> tags) {
        List<String> out = new ArrayList<>();
        for (String t : tags) {
            String c = clean(t);
            if (c != null && !contains(out, c)) {
                out.add(c);
            }
        }
        saved.put(key(game.root()), out);
    }

    /** Adds a tag; false if it is blank or already there. */
    public boolean add(ProjectInspector.GameProject game, String tag) {
        String c = clean(tag);
        List<String> current = new ArrayList<>(tags(game));
        if (c == null || contains(current, c)) {
            return false;
        }
        current.add(c);
        set(game, current);
        return true;
    }

    public boolean remove(ProjectInspector.GameProject game, String tag) {
        List<String> current = new ArrayList<>(tags(game));
        if (!current.removeIf(t -> t.equalsIgnoreCase(tag))) {
            return false;
        }
        set(game, current);
        return true;
    }

    /** Back to the defaults. */
    public void reset(ProjectInspector.GameProject game) {
        saved.remove(key(game.root()));
    }

    /** The tags to offer in menus and the filter: the presets, then custom tags the games use, by name. */
    public List<String> known(Collection<ProjectInspector.GameProject> games) {
        Set<String> out = new LinkedHashSet<>(PRESETS);
        List<String> custom = new ArrayList<>();
        for (ProjectInspector.GameProject g : games) {
            for (String t : tags(g)) {
                if (!contains(out, t) && !contains(custom, t)) {
                    custom.add(t);
                }
            }
        }
        custom.sort(String.CASE_INSENSITIVE_ORDER);
        out.addAll(custom);
        return List.copyOf(out);
    }

    /**
     * Whether a game passes the filter: it has any of the {@code selected} tags (none selected: every game), and its
     * name contains {@code search} (case ignored; blank: every name).
     */
    public boolean matches(ProjectInspector.GameProject game, Collection<String> selected, String search) {
        if (search != null && !search.isBlank()
                && !game.name().toLowerCase(Locale.ROOT).contains(search.trim().toLowerCase(Locale.ROOT))) {
            return false;
        }
        if (selected == null || selected.isEmpty()) {
            return true;
        }
        for (String t : tags(game)) {
            if (contains(selected, t)) {
                return true;
            }
        }
        return false;
    }

    /** The games passing the filter, in their order. */
    public List<ProjectInspector.GameProject> filter(Collection<ProjectInspector.GameProject> games,
            Collection<String> selected, String search) {
        List<ProjectInspector.GameProject> out = new ArrayList<>();
        for (ProjectInspector.GameProject g : games) {
            if (matches(g, selected, search)) {
                out.add(g);
            }
        }
        return out;
    }

    /** A tag as stored: trimmed, inner spaces collapsed, at most {@value #MAX_LENGTH} characters; null if blank. */
    static String clean(String tag) {
        if (tag == null) {
            return null;
        }
        String t = tag.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) {
            return null;
        }
        // the preset's spelling wins ("rpg" is "RPG")
        for (String p : PRESETS) {
            if (p.equalsIgnoreCase(t)) {
                return p;
            }
        }
        return t.length() > MAX_LENGTH ? t.substring(0, MAX_LENGTH).trim() : t;
    }

    static boolean contains(Collection<String> tags, String tag) {
        for (String t : tags) {
            if (t.equalsIgnoreCase(tag)) {
                return true;
            }
        }
        return false;
    }

    private static Path key(Path root) {
        return Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
    }
}
