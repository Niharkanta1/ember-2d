package dev.ember2d.editor;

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
import java.util.List;
import java.util.Objects;

final class WorkspaceStore {

    private static final int SCHEMA_VERSION = 1;
    private final Path file;

    WorkspaceStore(Path file) {
        this.file = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
    }

    static Path defaultFile() {
        return Path.of(System.getProperty("user.home"), ".ember2d", "editor", "workspace.json");
    }

    Path file() {
        return file;
    }

    WorkspaceState load() throws IOException {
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
        return new WorkspaceState(SCHEMA_VERSION, recentProjects);
    }

    void save(WorkspaceState state) throws IOException {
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
        return root.prettyPrint(JsonWriter.OutputType.json, 100) + System.lineSeparator();
    }

    record RecentProject(Path root, String displayName) {
        RecentProject {
            root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
            displayName = Objects.requireNonNull(displayName, "displayName");
        }
    }

    record WorkspaceState(int schemaVersion, List<RecentProject> recentProjects) {
        WorkspaceState {
            recentProjects = List.copyOf(recentProjects);
        }

        static WorkspaceState empty() {
            return new WorkspaceState(SCHEMA_VERSION, List.of());
        }

        WorkspaceState addRecent(Path root) {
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
            return new WorkspaceState(SCHEMA_VERSION, updated);
        }

        WorkspaceState removeRecent(Path root) {
            Path normalizedRoot = root.toAbsolutePath().normalize();
            return new WorkspaceState(SCHEMA_VERSION,
                    recentProjects.stream().filter(project -> !project.root().equals(normalizedRoot)).toList());
        }
    }
}
