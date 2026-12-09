package dev.ember2d.editor.project;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class ProjectInspector {

    private static final Pattern GAME_DIRECTORY = Pattern.compile("[a-z][a-z0-9]*(?:-[a-z0-9]+)*");

    public Inspection inspect(Path projectRoot) throws IOException {
        Path root = Objects.requireNonNull(projectRoot, "projectRoot").toAbsolutePath().normalize();
        List<String> problems = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            problems.add("Project root is not a readable directory: " + root);
            return new Inspection(root, false, problems, List.of());
        }

        requireFile(root.resolve("settings.gradle"), root.resolve("settings.gradle.kts"), "Gradle settings file",
                problems);
        requireFile(root.resolve("build.gradle"), root.resolve("build.gradle.kts"), "Gradle build file", problems);
        requireFile(root.resolve("gradle/wrapper/gradle-wrapper.jar"), null, "Gradle wrapper jar", problems);
        requireFile(root.resolve("gradle/wrapper/gradle-wrapper.properties"), null, "Gradle wrapper properties",
                problems);
        requireFile(root.resolve("ember-core/build.gradle"), root.resolve("ember-core/build.gradle.kts"),
                "Ember2D core module", problems);
        requireFile(root.resolve("tools/new-game/build.gradle"), null, "Ember2D project generator", problems);
        if (!Files.isDirectory(root.resolve("demos"))) {
            problems.add("Ember2D demos directory is missing: " + root.resolve("demos"));
        }
        if (!problems.isEmpty()) {
            return new Inspection(root, false, problems, List.of());
        }
        List<GameProject> games = new ArrayList<>(discoverGames(root.resolve("demos")));
        if (Files.isDirectory(root.resolve("projects"))) {   // games made with New Game
            games.addAll(discoverGames(root.resolve("projects")));
        }
        return new Inspection(root, true, List.of(), games);
    }

    private void requireFile(Path first, Path alternative, String description, List<String> problems) {
        if (Files.isRegularFile(first) || alternative != null && Files.isRegularFile(alternative)) {
            return;
        }
        problems.add(description + " is missing: " + first);
    }

    private List<GameProject> discoverGames(Path demosRoot) throws IOException {
        List<GameProject> games = new ArrayList<>();
        Path settingsFile = demosRoot.getParent().resolve("settings.gradle");
        String settings = Files.isRegularFile(settingsFile)
                ? Files.readString(settingsFile, StandardCharsets.UTF_8)
                : "";
        try (Stream<Path> entries = Files.list(demosRoot)) {
            for (Path entry : entries.filter(path -> Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS))
                    .sorted(Comparator.comparing(Path::toString)).toList()) {
                if (!GAME_DIRECTORY.matcher(entry.getFileName().toString()).matches()
                        || !Files.isRegularFile(entry.resolve("core/build.gradle"))
                        || !Files.isRegularFile(entry.resolve("desktop/build.gradle"))) {
                    continue;
                }
                String name = entry.getFileName().toString();
                boolean generatedByNewGame = !name.startsWith("demo-") && !Files.isSymbolicLink(entry)
                        && settings.lines()
                        .anyMatch(line -> line.equals("// " + name + " (created by newGame, F-027)"));
                games.add(new GameProject(name, entry, generatedByNewGame));
            }
        }
        return List.copyOf(games);
    }

    public record GameProject(String name, Path root, boolean generatedByNewGame) {
        public GameProject(String name, Path root) {
            this(name, root, false);
        }

        public GameProject {
            Objects.requireNonNull(name, "name");
            root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
        }

        /** The Gradle project path prefix, for example {@code :projects:my-game} or {@code :demos:demo-rpg}. */
        public String gradlePath() {
            return ":" + root.getParent().getFileName() + ":" + name;
        }

        /** Built-in {@code demo-*} games are shown read-only in the editor (F-045 / demo policy). */
        public boolean builtInDemo() {
            return name.startsWith("demo-");
        }
    }

    public record Inspection(Path root, boolean supported, List<String> problems, List<GameProject> games) {
        public Inspection {
            root = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
            problems = List.copyOf(problems);
            games = List.copyOf(games);
        }
    }
}
