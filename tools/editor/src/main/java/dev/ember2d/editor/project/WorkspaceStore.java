package dev.ember2d.editor.project;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import com.badlogic.gdx.utils.SerializationException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class WorkspaceStore {

    private static final int SCHEMA_VERSION = 1;
    private final Path file;

    public WorkspaceStore(Path file) {
        this.file = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
    }

    public static Path defaultFile() {
        return Path.of(System.getProperty("user.home"), ".ember2d", "editor", "workspace.json");
    }

    public Path file() {
        return file;
    }

    public WorkspaceState load() throws IOException {
        if (!Files.exists(file)) {
            return WorkspaceState.empty();
        }

        JsonValue root;
        try {
            root = new JsonReader().parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (SerializationException e) {
            throw new IOException("Invalid workspace JSON in " + file, e);
        }
        if (!root.isObject()) {
            throw new IOException("Workspace file must contain a JSON object: " + file);
        }

        JsonValue version = root.get("schemaVersion");
        if (version == null || !version.isNumber() || version.asInt() != SCHEMA_VERSION) {
            throw new IOException("Unsupported workspace schema version in " + file);
        }
        JsonValue projects = root.get("recentProjects");
        if (projects == null || !projects.isArray()) {
            throw new IOException("Workspace recentProjects must be a JSON array: " + file);
        }

        List<RecentProject> recentProjects = new ArrayList<>();
        for (JsonValue project : projects) {
            if (!project.isObject()) {
                throw new IOException("Workspace project entry must be an object: " + file);
            }
            JsonValue rootPath = project.get("root");
            if (rootPath == null || !rootPath.isString()) {
                throw new IOException("Workspace project entry is missing its root path: " + file);
            }
            JsonValue displayName = project.get("displayName");
            if (displayName != null && !displayName.isString()) {
                throw new IOException("Workspace project displayName must be a string: " + file);
            }
            try {
                Path path = Path.of(rootPath.asString()).toAbsolutePath().normalize();
                String name = displayName == null ? "" : displayName.asString();
                recentProjects.add(new RecentProject(path, name));
            } catch (InvalidPathException e) {
                throw new IOException("Invalid project path in workspace file " + file, e);
            }
        }
        JsonValue tiled = root.get("tiledPath");
        String tiledPath = tiled != null && tiled.isString() && !tiled.asString().isBlank() ? tiled.asString() : null;
        return new WorkspaceState(SCHEMA_VERSION, recentProjects, previewResolutions(root.get("previewResolutions")),
                tiledPath, stringMap(root.get("autotileTilesets")), graphPositions(root.get("asmGraphPositions")),
                ui(root.get("ui")), sceneViewLighting(root.get("sceneViewLighting")),
                uiLayoutPreviews(root.get("uiLayoutPreviews")), stringMap(root.get("lastScenes")));
    }

    /** Optional (F-062): the UI Layout tab's preview settings per game root; bad values use the defaults. */
    private static Map<String, UiLayoutPreview> uiLayoutPreviews(JsonValue value) {
        Map<String, UiLayoutPreview> result = new LinkedHashMap<>();
        if (value == null || !value.isObject()) {
            return result;
        }
        for (JsonValue game = value.child; game != null; game = game.next) {
            if (!game.isObject()) {
                continue;
            }
            UiLayoutPreview d = UiLayoutPreview.DEFAULTS;
            JsonValue profile = game.get("profile");
            JsonValue portrait = game.get("portrait");
            JsonValue language = game.get("language");
            JsonValue width = game.get("freeWidth");
            JsonValue height = game.get("freeHeight");
            result.put(game.name, new UiLayoutPreview(profile != null && profile.isString() ? profile.asString()
                    : d.profile(), portrait != null && portrait.isBoolean() && portrait.asBoolean(),
                    language != null && language.isString() ? language.asString() : d.language(),
                    width != null && width.isNumber() ? width.asInt() : d.freeWidth(),
                    height != null && height.isNumber() ? height.asInt() : d.freeHeight()));
        }
        return result;
    }

    /** Optional (F-068, F-069): theme, scale, open panels and verbose logging; unknown values use the defaults. */
    private static UiSettings ui(JsonValue value) {
        if (value == null || !value.isObject()) {
            return UiSettings.DEFAULTS;
        }
        JsonValue theme = value.get("theme");
        JsonValue scale = value.get("scale");
        JsonValue panels = value.get("panels");
        JsonValue verbose = value.get("verboseLog");
        JsonValue shaderEditor = value.get("externalShaderEditor");
        List<String> open = null;
        if (panels != null && panels.isArray()) {
            open = new ArrayList<>();
            for (JsonValue p = panels.child; p != null; p = p.next) {
                if (p.isString()) {
                    open.add(p.asString());
                }
            }
        }
        return new UiSettings(theme != null && theme.isString() ? theme.asString() : UiSettings.DEFAULTS.theme(),
                scale != null && scale.isNumber() ? scale.asInt() : UiSettings.DEFAULTS.scale(), open,
                verbose != null && verbose.isBoolean() && verbose.asBoolean(),
                shaderEditor != null && shaderEditor.isString() ? shaderEditor.asString() : null);
    }

    /**
     * Optional (F-058): state machine file → state name → [x, y] in the Animation tab's graph; entries that are not
     * two numbers are skipped.
     */
    private static Map<String, Map<String, float[]>> graphPositions(JsonValue value) {
        Map<String, Map<String, float[]>> result = new LinkedHashMap<>();
        if (value == null || !value.isObject()) {
            return result;
        }
        for (JsonValue file = value.child; file != null; file = file.next) {
            if (!file.isObject()) {
                continue;
            }
            Map<String, float[]> states = new LinkedHashMap<>();
            for (JsonValue s = file.child; s != null; s = s.next) {
                if (s.isArray() && s.size == 2 && s.get(0).isNumber() && s.get(1).isNumber()) {
                    states.put(s.name, new float[] {s.get(0).asFloat(), s.get(1).asFloat()});
                }
            }
            result.put(file.name, states);
        }
        return result;
    }

    /** Optional (F-057): table path → tileset path; entries that are not strings are skipped. */
    private static Map<String, String> stringMap(JsonValue value) {
        Map<String, String> result = new LinkedHashMap<>();
        if (value == null || !value.isObject()) {
            return result;
        }
        for (JsonValue e = value.child; e != null; e = e.next) {
            if (e.isString() && !e.asString().isBlank()) {
                result.put(e.name, e.asString());
            }
        }
        return result;
    }

    /** Optional (F-060): the Scene View's lighting toggles and layers per game root; bad values use the defaults. */
    private static Map<String, SceneViewLighting> sceneViewLighting(JsonValue value) {
        Map<String, SceneViewLighting> result = new LinkedHashMap<>();
        if (value == null || !value.isObject()) {
            return result;
        }
        for (JsonValue game = value.child; game != null; game = game.next) {
            if (!game.isObject()) {
                continue;
            }
            JsonValue lit = game.get("sceneViewLighting");
            JsonValue gizmos = game.get("lightGizmos");
            JsonValue layers = game.get("lightingLayers");
            JsonValue particles = game.get("sceneViewParticles");
            List<String> names = null;
            if (layers != null && layers.isArray()) {
                names = new ArrayList<>();
                for (JsonValue l = layers.child; l != null; l = l.next) {
                    if (l.isString() && !l.asString().isBlank()) {
                        names.add(l.asString());
                    }
                }
            }
            result.put(game.name, new SceneViewLighting(lit != null && lit.isBoolean() && lit.asBoolean(),
                    gizmos == null || !gizmos.isBoolean() || gizmos.asBoolean(), names,
                    particles != null && particles.isBoolean() && particles.asBoolean()));
        }
        return result;
    }

    /** Optional (F-050): the Scene View resolution per game root; an unreadable entry is skipped, not an error. */
    private static Map<String, PreviewResolution> previewResolutions(JsonValue value) {
        Map<String, PreviewResolution> result = new LinkedHashMap<>();
        if (value == null || !value.isObject()) {
            return result;
        }
        for (JsonValue game = value.child; game != null; game = game.next) {
            try {
                result.put(game.name, new PreviewResolution(game.getInt("virtualWidth"), game.getInt("virtualHeight"),
                        game.getFloat("pixelsPerUnit")));
            } catch (RuntimeException e) {
                // a hand-edited or partial entry: the game falls back to its sources' values
            }
        }
        return result;
    }

    public void save(WorkspaceState state) throws IOException {
        Objects.requireNonNull(state, "state");
        if (state.schemaVersion() != SCHEMA_VERSION) {
            throw new IOException("Cannot write unsupported workspace schema version: " + state.schemaVersion());
        }

        Path parent = file.getParent();
        Files.createDirectories(parent);
        Path temporaryFile = Files.createTempFile(parent, file.getFileName().toString(), ".tmp");
        boolean moved = false;
        try {
            Files.writeString(temporaryFile, encode(state), StandardCharsets.UTF_8);
            try {
                Files.move(temporaryFile, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                moved = true;
            } catch (AtomicMoveNotSupportedException e) {
                throw new IOException("Cannot atomically replace workspace file " + file, e);
            }
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporaryFile);
            }
        }
    }

    private String encode(WorkspaceState state) {
        JsonValue root = new JsonValue(JsonValue.ValueType.object);
        root.addChild("schemaVersion", new JsonValue(state.schemaVersion()));
        JsonValue projects = new JsonValue(JsonValue.ValueType.array);
        for (RecentProject recent : state.recentProjects()) {
            JsonValue project = new JsonValue(JsonValue.ValueType.object);
            project.addChild("root", new JsonValue(recent.root().toString()));
            project.addChild("displayName", new JsonValue(recent.displayName()));
            projects.addChild(project);
        }
        root.addChild("recentProjects", projects);
        if (!state.previewResolutions().isEmpty()) {
            JsonValue previews = new JsonValue(JsonValue.ValueType.object);
            for (Map.Entry<String, PreviewResolution> e : state.previewResolutions().entrySet()) {
                JsonValue preview = new JsonValue(JsonValue.ValueType.object);
                preview.addChild("virtualWidth", new JsonValue(e.getValue().virtualWidth()));
                preview.addChild("virtualHeight", new JsonValue(e.getValue().virtualHeight()));
                preview.addChild("pixelsPerUnit", new JsonValue(e.getValue().pixelsPerUnit()));
                previews.addChild(e.getKey(), preview);
            }
            root.addChild("previewResolutions", previews);
        }
        if (state.tiledPath() != null) {
            root.addChild("tiledPath", new JsonValue(state.tiledPath()));
        }
        if (!state.autotileTilesets().isEmpty()) {
            JsonValue tables = new JsonValue(JsonValue.ValueType.object);
            for (Map.Entry<String, String> e : state.autotileTilesets().entrySet()) {
                tables.addChild(e.getKey(), new JsonValue(e.getValue()));
            }
            root.addChild("autotileTilesets", tables);
        }
        if (!state.asmGraphPositions().isEmpty()) {
            JsonValue files = new JsonValue(JsonValue.ValueType.object);
            for (Map.Entry<String, Map<String, float[]>> f : state.asmGraphPositions().entrySet()) {
                JsonValue states = new JsonValue(JsonValue.ValueType.object);
                for (Map.Entry<String, float[]> s : f.getValue().entrySet()) {
                    JsonValue xy = new JsonValue(JsonValue.ValueType.array);
                    xy.addChild(new JsonValue(Math.round(s.getValue()[0])));
                    xy.addChild(new JsonValue(Math.round(s.getValue()[1])));
                    states.addChild(s.getKey(), xy);
                }
                files.addChild(f.getKey(), states);
            }
            root.addChild("asmGraphPositions", files);
        }
        if (!state.ui().equals(UiSettings.DEFAULTS)) {
            UiSettings settings = state.ui();
            JsonValue ui = new JsonValue(JsonValue.ValueType.object);
            ui.addChild("theme", new JsonValue(settings.theme()));
            ui.addChild("scale", new JsonValue(settings.scale()));
            if (settings.panels() != null) {
                JsonValue panels = new JsonValue(JsonValue.ValueType.array);
                for (String panel : settings.panels()) {
                    panels.addChild(new JsonValue(panel));
                }
                ui.addChild("panels", panels);
            }
            ui.addChild("verboseLog", new JsonValue(settings.verboseLog()));
            if (settings.externalShaderEditor() != null) {
                ui.addChild("externalShaderEditor", new JsonValue(settings.externalShaderEditor()));
            }
            root.addChild("ui", ui);
        }
        if (!state.sceneViewLighting().isEmpty()) {
            JsonValue games = new JsonValue(JsonValue.ValueType.object);
            for (Map.Entry<String, SceneViewLighting> e : state.sceneViewLighting().entrySet()) {
                JsonValue game = new JsonValue(JsonValue.ValueType.object);
                game.addChild("sceneViewLighting", new JsonValue(e.getValue().lighting()));
                game.addChild("lightGizmos", new JsonValue(e.getValue().gizmos()));
                game.addChild("sceneViewParticles", new JsonValue(e.getValue().particles()));
                if (e.getValue().layers() != null) {
                    JsonValue layers = new JsonValue(JsonValue.ValueType.array);
                    for (String layer : e.getValue().layers()) {
                        layers.addChild(new JsonValue(layer));
                    }
                    game.addChild("lightingLayers", layers);
                }
                games.addChild(e.getKey(), game);
            }
            root.addChild("sceneViewLighting", games);
        }
        if (!state.uiLayoutPreviews().isEmpty()) {
            JsonValue games = new JsonValue(JsonValue.ValueType.object);
            for (Map.Entry<String, UiLayoutPreview> e : state.uiLayoutPreviews().entrySet()) {
                JsonValue game = new JsonValue(JsonValue.ValueType.object);
                game.addChild("profile", new JsonValue(e.getValue().profile()));
                game.addChild("portrait", new JsonValue(e.getValue().portrait()));
                game.addChild("language", new JsonValue(e.getValue().language()));
                game.addChild("freeWidth", new JsonValue(e.getValue().freeWidth()));
                game.addChild("freeHeight", new JsonValue(e.getValue().freeHeight()));
                games.addChild(e.getKey(), game);
            }
            root.addChild("uiLayoutPreviews", games);
        }
        if (!state.lastScenes().isEmpty()) {
            JsonValue games = new JsonValue(JsonValue.ValueType.object);
            state.lastScenes().forEach((k, v) -> games.addChild(k, new JsonValue(v)));
            root.addChild("lastScenes", games);
        }
        return root.prettyPrint(JsonWriter.OutputType.json, 100) + System.lineSeparator();
    }

    public record RecentProject(Path root, String displayName) {
        public RecentProject {
            root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
            displayName = Objects.requireNonNull(displayName, "displayName");
        }
    }

    /**
     * The editor's look and logging (F-068, F-069). {@code theme} is {@code "dark"} or {@code "light"}; {@code scale}
     * a UI scale percent (80–150, other values become 100); {@code panels} the open panels' names, or null for the
     * default set. {@code externalShaderEditor} (F-059): the command that opens a shader file, such as
     * {@code code -g {file}:{line}}, or null for the system's default program.
     */
    public record UiSettings(String theme, int scale, List<String> panels, boolean verboseLog,
                             String externalShaderEditor) {
        /** The UI scales the View menu offers (declared first: {@link #DEFAULTS} uses it). */
        public static final List<Integer> SCALES = List.of(80, 90, 100, 110, 125, 150);
        public static final UiSettings DEFAULTS = new UiSettings("dark", 100, null, false, null);

        public UiSettings {
            theme = "light".equals(theme) ? "light" : "dark";
            scale = SCALES.contains(scale) ? scale : 100;
            panels = panels == null ? null : List.copyOf(panels);
            externalShaderEditor = externalShaderEditor == null || externalShaderEditor.isBlank() ? null
                    : externalShaderEditor.strip();
        }

        public UiSettings withTheme(String value) {
            return new UiSettings(value, scale, panels, verboseLog, externalShaderEditor);
        }

        public UiSettings withScale(int value) {
            return new UiSettings(theme, value, panels, verboseLog, externalShaderEditor);
        }

        public UiSettings withPanels(List<String> value) {
            return new UiSettings(theme, scale, value, verboseLog, externalShaderEditor);
        }

        public UiSettings withVerboseLog(boolean value) {
            return new UiSettings(theme, scale, panels, value, externalShaderEditor);
        }
    }

    /**
     * The Scene View's toggles for one game: Lighting and Light gizmos and the lit preview's render layers, or null for
     * the layers derived from the map and the scene (F-060); and Particles (F-061, key {@code sceneViewParticles}).
     */
    public record SceneViewLighting(boolean lighting, boolean gizmos, List<String> layers, boolean particles) {
        public static final SceneViewLighting DEFAULTS = new SceneViewLighting(false, true, null, false);

        public SceneViewLighting {
            layers = layers == null || layers.isEmpty() ? null : List.copyOf(layers);
        }

        /** Without the Particles toggle (off). */
        public SceneViewLighting(boolean lighting, boolean gizmos, List<String> layers) {
            this(lighting, gizmos, layers, false);
        }
    }

    /**
     * The UI Layout tab's preview for one game (F-062): the screen profile, portrait or landscape, the language of
     * keyed text ("" for the first), and the free size in pixels.
     */
    public record UiLayoutPreview(String profile, boolean portrait, String language, int freeWidth, int freeHeight) {
        public static final UiLayoutPreview DEFAULTS = new UiLayoutPreview("desktop", false, "", 1280, 720);

        public UiLayoutPreview {
            profile = profile == null || profile.isBlank() ? "desktop" : profile;
            language = language == null ? "" : language;
            freeWidth = Math.max(64, Math.min(8192, freeWidth));
            freeHeight = Math.max(64, Math.min(8192, freeHeight));
        }
    }

    /**
     * {@code previewResolutions}: the Scene View resolution per game root path (F-050). {@code tiledPath}: the Tiled
     * executable for "Open in Tiled" (F-056), or null to look for {@code tiled} on the PATH.
     * {@code autotileTilesets}: the tileset each bitmask table's ids refer to (F-057), absolute table path → absolute
     * TSX path. {@code asmGraphPositions}: the Animation tab's graph box positions (F-058), absolute
     * {@code .asm.json} path → state name → [x, y]. {@code ui}: theme, scale, open panels and verbose logging
     * (F-068, F-069). {@code sceneViewLighting}: the Scene View's Lighting and Light gizmos toggles and the lit
     * preview's layers per game root path (F-060). {@code uiLayoutPreviews}: the UI Layout tab's preview settings per
     * game root path (F-062). {@code lastScenes}: the scene file open last per game root path, as a manifest ID
     * (F-070).
     */
    public record WorkspaceState(int schemaVersion, List<RecentProject> recentProjects,
                          Map<String, PreviewResolution> previewResolutions, String tiledPath,
                          Map<String, String> autotileTilesets, Map<String, Map<String, float[]>> asmGraphPositions,
                          UiSettings ui, Map<String, SceneViewLighting> sceneViewLighting,
                          Map<String, UiLayoutPreview> uiLayoutPreviews, Map<String, String> lastScenes) {
        public WorkspaceState {
            lastScenes = Collections.unmodifiableMap(new LinkedHashMap<>(lastScenes == null ? Map.of() : lastScenes));
            uiLayoutPreviews = Collections.unmodifiableMap(new LinkedHashMap<>(
                    uiLayoutPreviews == null ? Map.of() : uiLayoutPreviews));
            ui = ui == null ? UiSettings.DEFAULTS : ui;
            sceneViewLighting = Collections.unmodifiableMap(new LinkedHashMap<>(
                    sceneViewLighting == null ? Map.of() : sceneViewLighting));
            recentProjects = List.copyOf(recentProjects);
            previewResolutions = Collections.unmodifiableMap(new LinkedHashMap<>(previewResolutions));
            tiledPath = tiledPath == null || tiledPath.isBlank() ? null : tiledPath.strip();
            autotileTilesets = Collections.unmodifiableMap(new LinkedHashMap<>(
                    autotileTilesets == null ? Map.of() : autotileTilesets));
            asmGraphPositions = Collections.unmodifiableMap(new LinkedHashMap<>(
                    asmGraphPositions == null ? Map.of() : asmGraphPositions));
        }

        public WorkspaceState(int schemaVersion, List<RecentProject> recentProjects,
                Map<String, PreviewResolution> previewResolutions, String tiledPath,
                Map<String, String> autotileTilesets) {
            this(schemaVersion, recentProjects, previewResolutions, tiledPath, autotileTilesets, Map.of());
        }

        public WorkspaceState(int schemaVersion, List<RecentProject> recentProjects,
                Map<String, PreviewResolution> previewResolutions, String tiledPath,
                Map<String, String> autotileTilesets, Map<String, Map<String, float[]>> asmGraphPositions) {
            this(schemaVersion, recentProjects, previewResolutions, tiledPath, autotileTilesets, asmGraphPositions,
                    UiSettings.DEFAULTS, Map.of());
        }

        public WorkspaceState(int schemaVersion, List<RecentProject> recentProjects,
                Map<String, PreviewResolution> previewResolutions, String tiledPath,
                Map<String, String> autotileTilesets, Map<String, Map<String, float[]>> asmGraphPositions,
                UiSettings ui) {
            this(schemaVersion, recentProjects, previewResolutions, tiledPath, autotileTilesets, asmGraphPositions,
                    ui, Map.of());
        }

        public WorkspaceState(int schemaVersion, List<RecentProject> recentProjects,
                Map<String, PreviewResolution> previewResolutions, String tiledPath,
                Map<String, String> autotileTilesets, Map<String, Map<String, float[]>> asmGraphPositions,
                UiSettings ui, Map<String, SceneViewLighting> sceneViewLighting) {
            this(schemaVersion, recentProjects, previewResolutions, tiledPath, autotileTilesets, asmGraphPositions,
                    ui, sceneViewLighting, Map.of());
        }

        public WorkspaceState(int schemaVersion, List<RecentProject> recentProjects,
                Map<String, PreviewResolution> previewResolutions, String tiledPath,
                Map<String, String> autotileTilesets, Map<String, Map<String, float[]>> asmGraphPositions,
                UiSettings ui, Map<String, SceneViewLighting> sceneViewLighting,
                Map<String, UiLayoutPreview> uiLayoutPreviews) {
            this(schemaVersion, recentProjects, previewResolutions, tiledPath, autotileTilesets, asmGraphPositions,
                    ui, sceneViewLighting, uiLayoutPreviews, Map.of());
        }

        /** Remembers the scene file that was open last in a game (F-070): its manifest ID; null forgets it. */
        public WorkspaceState withLastScene(Path gameRoot, String sceneId) {
            Map<String, String> updated = new LinkedHashMap<>(lastScenes);
            String key = gameRoot.toAbsolutePath().normalize().toString();
            if (sceneId == null || sceneId.isBlank()) {
                updated.remove(key);
            } else {
                updated.put(key, sceneId);
            }
            return new WorkspaceState(schemaVersion, recentProjects, previewResolutions, tiledPath, autotileTilesets,
                    asmGraphPositions, ui, sceneViewLighting, uiLayoutPreviews, updated);
        }

        /** The scene file that was open last in a game, if remembered (F-070). */
        public Optional<String> lastScene(Path gameRoot) {
            return Optional.ofNullable(lastScenes.get(gameRoot.toAbsolutePath().normalize().toString()));
        }

        /** Remembers the UI Layout tab's preview settings for a game (F-062). */
        public WorkspaceState withUiLayoutPreview(Path gameRoot, UiLayoutPreview value) {
            Map<String, UiLayoutPreview> updated = new LinkedHashMap<>(uiLayoutPreviews);
            updated.put(gameRoot.toAbsolutePath().normalize().toString(), value);
            return new WorkspaceState(schemaVersion, recentProjects, previewResolutions, tiledPath, autotileTilesets,
                    asmGraphPositions, ui, sceneViewLighting, updated, lastScenes);
        }

        /** The UI Layout tab's preview settings for a game, or {@link UiLayoutPreview#DEFAULTS}. */
        public UiLayoutPreview uiLayoutPreview(Path gameRoot) {
            UiLayoutPreview p = uiLayoutPreviews.get(gameRoot.toAbsolutePath().normalize().toString());
            return p == null ? UiLayoutPreview.DEFAULTS : p;
        }

        /** Remembers the Scene View's lighting state for a game (F-060). */
        public WorkspaceState withSceneViewLighting(Path gameRoot, SceneViewLighting value) {
            Map<String, SceneViewLighting> updated = new LinkedHashMap<>(sceneViewLighting);
            updated.put(gameRoot.toAbsolutePath().normalize().toString(), value);
            return new WorkspaceState(schemaVersion, recentProjects, previewResolutions, tiledPath, autotileTilesets,
                    asmGraphPositions, ui, updated, uiLayoutPreviews, lastScenes);
        }

        /** The Scene View's lighting state for a game, or {@link SceneViewLighting#DEFAULTS}. */
        public SceneViewLighting sceneViewLighting(Path gameRoot) {
            SceneViewLighting s = sceneViewLighting.get(gameRoot.toAbsolutePath().normalize().toString());
            return s == null ? SceneViewLighting.DEFAULTS : s;
        }

        public WorkspaceState withUi(UiSettings value) {
            return new WorkspaceState(schemaVersion, recentProjects, previewResolutions, tiledPath, autotileTilesets,
                    asmGraphPositions, value, sceneViewLighting, uiLayoutPreviews, lastScenes);
        }

        /** Remembers the graph positions of a state machine's states; an empty map forgets them. */
        public WorkspaceState withAsmGraphPositions(Path asmFile, Map<String, float[]> positions) {
            Map<String, Map<String, float[]>> updated = new LinkedHashMap<>(asmGraphPositions);
            String key = asmFile.toAbsolutePath().normalize().toString();
            if (positions == null || positions.isEmpty()) {
                updated.remove(key);
            } else {
                Map<String, float[]> copy = new LinkedHashMap<>();
                positions.forEach((k, v) -> copy.put(k, new float[] {v[0], v[1]}));
                updated.put(key, copy);
            }
            return new WorkspaceState(schemaVersion, recentProjects, previewResolutions, tiledPath, autotileTilesets,
                    updated, ui, sceneViewLighting, uiLayoutPreviews, lastScenes);
        }

        /** The remembered graph positions of a state machine (empty when none). */
        public Map<String, float[]> asmGraphPositions(Path asmFile) {
            Map<String, float[]> p = asmGraphPositions.get(asmFile.toAbsolutePath().normalize().toString());
            return p == null ? Map.of() : p;
        }

        public WorkspaceState(int schemaVersion, List<RecentProject> recentProjects,
                Map<String, PreviewResolution> previewResolutions, String tiledPath) {
            this(schemaVersion, recentProjects, previewResolutions, tiledPath, Map.of());
        }

        public WorkspaceState(int schemaVersion, List<RecentProject> recentProjects,
                Map<String, PreviewResolution> previewResolutions) {
            this(schemaVersion, recentProjects, previewResolutions, null);
        }

        WorkspaceState(int schemaVersion, List<RecentProject> recentProjects) {
            this(schemaVersion, recentProjects, Map.of());
        }

        public WorkspaceState withTiledPath(String path) {
            return new WorkspaceState(schemaVersion, recentProjects, previewResolutions, path, autotileTilesets,
                    asmGraphPositions, ui, sceneViewLighting, uiLayoutPreviews, lastScenes);
        }

        /** Remembers the tileset of a bitmask table; null forgets it. */
        public WorkspaceState withAutotileTileset(Path table, Path tileset) {
            Map<String, String> updated = new LinkedHashMap<>(autotileTilesets);
            String key = table.toAbsolutePath().normalize().toString();
            if (tileset == null) {
                updated.remove(key);
            } else {
                updated.put(key, tileset.toAbsolutePath().normalize().toString());
            }
            return new WorkspaceState(schemaVersion, recentProjects, previewResolutions, tiledPath, updated,
                    asmGraphPositions, ui, sceneViewLighting, uiLayoutPreviews, lastScenes);
        }

        /** The remembered tileset of a bitmask table, or null. */
        public Path autotileTileset(Path table) {
            String s = autotileTilesets.get(table.toAbsolutePath().normalize().toString());
            try {
                return s == null ? null : Path.of(s);
            } catch (InvalidPathException e) {
                return null;
            }
        }

        public WorkspaceState withPreviewResolution(Path gameRoot, PreviewResolution resolution) {
            Map<String, PreviewResolution> updated = new LinkedHashMap<>(previewResolutions);
            updated.put(gameRoot.toAbsolutePath().normalize().toString(), resolution);
            return new WorkspaceState(schemaVersion, recentProjects, updated, tiledPath, autotileTilesets,
                    asmGraphPositions, ui, sceneViewLighting, uiLayoutPreviews, lastScenes);
        }

        public PreviewResolution previewResolution(Path gameRoot) {
            return previewResolutions.get(gameRoot.toAbsolutePath().normalize().toString());
        }

        public static WorkspaceState empty() {
            return new WorkspaceState(SCHEMA_VERSION, List.of());
        }

        public WorkspaceState addRecent(Path root) {
            Path normalizedRoot = root.toAbsolutePath().normalize();
            List<RecentProject> updated = new ArrayList<>();
            for (RecentProject project : recentProjects) {
                if (!project.root().equals(normalizedRoot)) {
                    updated.add(project);
                }
            }
            Path fileName = normalizedRoot.getFileName();
            String displayName = fileName == null ? normalizedRoot.toString() : fileName.toString();
            updated.add(0, new RecentProject(normalizedRoot, displayName));
            return new WorkspaceState(SCHEMA_VERSION, updated, previewResolutions, tiledPath, autotileTilesets,
                    asmGraphPositions, ui, sceneViewLighting, uiLayoutPreviews, lastScenes);
        }

        public WorkspaceState removeRecent(Path root) {
            Path normalizedRoot = root.toAbsolutePath().normalize();
            return new WorkspaceState(SCHEMA_VERSION,
                    recentProjects.stream().filter(project -> !project.root().equals(normalizedRoot)).toList(),
                    previewResolutions, tiledPath, autotileTilesets, asmGraphPositions, ui, sceneViewLighting,
                    uiLayoutPreviews, lastScenes);
        }
    }
}
