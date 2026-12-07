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
                tiledPath);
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
        return root.prettyPrint(JsonWriter.OutputType.json, 100) + System.lineSeparator();
    }

    public record RecentProject(Path root, String displayName) {
        public RecentProject {
            root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
            displayName = Objects.requireNonNull(displayName, "displayName");
        }
    }

    /**
     * {@code previewResolutions}: the Scene View resolution per game root path (F-050). {@code tiledPath}: the Tiled
     * executable for "Open in Tiled" (F-056), or null to look for {@code tiled} on the PATH.
     */
    public record WorkspaceState(int schemaVersion, List<RecentProject> recentProjects,
                          Map<String, PreviewResolution> previewResolutions, String tiledPath) {
        public WorkspaceState {
            recentProjects = List.copyOf(recentProjects);
            previewResolutions = Collections.unmodifiableMap(new LinkedHashMap<>(previewResolutions));
            tiledPath = tiledPath == null || tiledPath.isBlank() ? null : tiledPath.strip();
        }

        public WorkspaceState(int schemaVersion, List<RecentProject> recentProjects,
                Map<String, PreviewResolution> previewResolutions) {
            this(schemaVersion, recentProjects, previewResolutions, null);
        }

        WorkspaceState(int schemaVersion, List<RecentProject> recentProjects) {
            this(schemaVersion, recentProjects, Map.of());
        }

        public WorkspaceState withTiledPath(String path) {
            return new WorkspaceState(schemaVersion, recentProjects, previewResolutions, path);
        }

        public WorkspaceState withPreviewResolution(Path gameRoot, PreviewResolution resolution) {
            Map<String, PreviewResolution> updated = new LinkedHashMap<>(previewResolutions);
            updated.put(gameRoot.toAbsolutePath().normalize().toString(), resolution);
            return new WorkspaceState(schemaVersion, recentProjects, updated, tiledPath);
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
            return new WorkspaceState(SCHEMA_VERSION, updated, previewResolutions, tiledPath);
        }

        public WorkspaceState removeRecent(Path root) {
            Path normalizedRoot = root.toAbsolutePath().normalize();
            return new WorkspaceState(SCHEMA_VERSION,
                    recentProjects.stream().filter(project -> !project.root().equals(normalizedRoot)).toList(),
                    previewResolutions, tiledPath);
        }
    }
}
