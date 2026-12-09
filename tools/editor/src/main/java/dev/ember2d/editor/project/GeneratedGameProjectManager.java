package dev.ember2d.editor.project;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

public final class GeneratedGameProjectManager {

    private static final Pattern GAME_NAME = Pattern.compile("[a-z][a-z0-9]*(?:-[a-z0-9]+)*");
    private static final Set<String> REQUIRED_MODULES = Set.of("core", "desktop", "android");

    private final RecycleBin recycleBin;

    public GeneratedGameProjectManager() {
        this(new DesktopRecycleBin());
    }

    public GeneratedGameProjectManager(RecycleBin recycleBin) {
        this.recycleBin = Objects.requireNonNull(recycleBin, "recycleBin");
    }

    public void delete(ProjectInspector.Inspection project, ProjectInspector.GameProject game) throws IOException {
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(game, "game");
        if (!project.supported() || !project.games().contains(game)) {
            throw new IllegalArgumentException("The selected game is not in the supported open repository.");
        }
        if (!game.generatedByNewGame()) {
            throw new IllegalArgumentException("Only projects created by newGame can be deleted here.");
        }
        if (game.name().startsWith("demo-")) {
            throw new IllegalArgumentException("Built-in demo projects cannot be deleted here.");
        }
        if (!GAME_NAME.matcher(game.name()).matches()) {
            throw new IOException("Generated project has an invalid directory name: " + game.name());
        }

        Path repository = project.root().toRealPath();
        // New Game games are in projects/ (older ones in demos/); any other place fails the path checks below
        String folder = "projects".equals(String.valueOf(game.root().getParent().getFileName())) ? "projects" : "demos";
        Path demosPath = project.root().resolve(folder);
        if (Files.isSymbolicLink(demosPath)) {
            throw new IOException("Refusing to delete a project through a symbolic-link " + folder + " directory: "
                    + demosPath);
        }
        Path demos = demosPath.toRealPath();
        if (!repository.equals(demos.getParent())) {
            throw new IOException("The " + folder + " directory is not a direct child of the repository: " + demos);
        }

        Path expectedGame = project.root().resolve(folder).resolve(game.name()).toAbsolutePath().normalize();
        if (!expectedGame.equals(game.root()) || Files.isSymbolicLink(expectedGame)
                || !Files.isDirectory(expectedGame, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Generated project path is missing or unsafe: " + expectedGame);
        }
        Path gameDirectory = expectedGame.toRealPath();
        if (!demos.equals(gameDirectory.getParent())) {
            throw new IOException("Generated project is not a direct child of the repository " + folder
                    + " directory: "
                    + gameDirectory);
        }

        Path settingsFile = repository.resolve("settings.gradle");
        if (Files.isSymbolicLink(settingsFile) || !Files.isRegularFile(settingsFile, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("The generated project requires a regular settings.gradle file: " + settingsFile);
        }
        String originalSettings = Files.readString(settingsFile, StandardCharsets.UTF_8);
        String updatedSettings = removeGeneratedBlock(originalSettings, folder, game.name());
        if (updatedSettings.equals(originalSettings)) {
            throw new IOException("No generated settings block was removed for " + game.name());
        }

        writeAtomically(settingsFile, updatedSettings);
        try {
            recycleBin.moveToTrash(gameDirectory);
        } catch (IOException e) {
            try {
                writeAtomically(settingsFile, originalSettings);
            } catch (IOException rollbackFailure) {
                e.addSuppressed(rollbackFailure);
            }
            throw e;
        }
    }

    private String removeGeneratedBlock(String settings, String folder, String gameName) throws IOException {
        List<Line> lines = splitLines(settings);
        String marker = "// " + gameName + " (created by newGame, F-027)";
        List<Integer> markerIndexes = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).text().equals(marker)) {
                markerIndexes.add(i);
            }
        }
        if (markerIndexes.size() != 1) {
            throw new IOException("Expected one exact newGame marker for " + gameName + " in settings.gradle.");
        }

        int markerIndex = markerIndexes.get(0);
        int nextIndex = markerIndex + 1;
        int blockEnd = lines.get(markerIndex).end();
        Set<String> modules = new HashSet<>();
        while (nextIndex < lines.size()) {
            String module = moduleInInclude(lines.get(nextIndex).text(), folder, gameName);
            if (module == null) {
                break;
            }
            if (!modules.add(module)) {
                throw new IOException("Duplicate generated module include for " + gameName + ": " + module);
            }
            blockEnd = lines.get(nextIndex).end();
            nextIndex++;
        }
        if (!modules.containsAll(REQUIRED_MODULES)) {
            throw new IOException("The generated settings block for " + gameName
                    + " is incomplete; expected core, desktop and android includes.");
        }

        String gameReference = folder + ":" + gameName + ":";
        for (int i = 0; i < lines.size(); i++) {
            if (i < markerIndex || i >= nextIndex) {
                if (lines.get(i).text().contains(gameReference)) {
                    throw new IOException("Found an additional settings.gradle reference to " + gameName
                            + " outside its generated block.");
                }
            }
        }
        return settings.substring(0, lines.get(markerIndex).start()) + settings.substring(blockEnd);
    }

    private String moduleInInclude(String line, String folder, String gameName) {
        String prefix = "include '" + folder + ":" + gameName + ":";
        if (!line.startsWith(prefix) || !line.endsWith("'")) {
            return null;
        }
        String module = line.substring(prefix.length(), line.length() - 1);
        return module.matches("[a-z][a-z0-9-]*") ? module : null;
    }

    private List<Line> splitLines(String text) {
        List<Line> lines = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int textEnd = start;
            while (textEnd < text.length() && text.charAt(textEnd) != '\r' && text.charAt(textEnd) != '\n') {
                textEnd++;
            }
            int end = textEnd;
            if (end < text.length() && text.charAt(end) == '\r') {
                end++;
            }
            if (end < text.length() && text.charAt(end) == '\n') {
                end++;
            }
            lines.add(new Line(text.substring(start, textEnd), start, end));
            start = end;
        }
        return lines;
    }

    private void writeAtomically(Path file, String content) throws IOException {
        Path parent = file.getParent();
        Path temporaryFile = Files.createTempFile(parent, file.getFileName().toString(), ".tmp");
        boolean moved = false;
        try {
            Files.writeString(temporaryFile, content, StandardCharsets.UTF_8);
            try {
                Files.move(temporaryFile, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                moved = true;
            } catch (AtomicMoveNotSupportedException e) {
                throw new IOException("Cannot atomically replace " + file, e);
            }
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporaryFile);
            }
        }
    }

    private record Line(String text, int start, int end) {}

    /** Moves a file or folder to the system Recycle Bin (also used for prefab files, F-053). */
    @FunctionalInterface
    public interface RecycleBin {
        void moveToTrash(Path directory) throws IOException;

        /** The desktop's Recycle Bin. */
        static RecycleBin desktop() {
            return new DesktopRecycleBin();
        }
    }

    private static final class DesktopRecycleBin implements RecycleBin {

        @Override
        public void moveToTrash(Path directory) throws IOException {
            if (!Desktop.isDesktopSupported()) {
                throw new IOException("This desktop does not support moving projects to the Recycle Bin.");
            }
            try {
                Desktop desktop = Desktop.getDesktop();
                if (!desktop.isSupported(Desktop.Action.MOVE_TO_TRASH)) {
                    throw new IOException("This desktop does not support moving projects to the Recycle Bin.");
                }
                if (!desktop.moveToTrash(directory.toFile())) {
                    throw new IOException("The operating system did not move the project to the Recycle Bin: "
                            + directory);
                }
            } catch (UnsupportedOperationException | SecurityException e) {
                throw new IOException("Could not access the system Recycle Bin for " + directory, e);
            }
        }
    }
}
