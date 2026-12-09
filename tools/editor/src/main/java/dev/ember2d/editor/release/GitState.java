package dev.ember2d.editor.release;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The repository's commit for a release record (F-066): {@code git rev-parse --short HEAD} and whether tracked files
 * have uncommitted changes ({@code git status --porcelain --untracked-files=no}).
 *
 * @param commit the short commit, or null when the folder is not a git repository or git is not installed
 * @param dirty tracked files differ from the commit
 */
public record GitState(String commit, boolean dirty) {

    static final long TIMEOUT_SECONDS = 10;

    public static final GitState UNKNOWN = new GitState(null, false);

    /** Reads the state of the repository at {@code root}; {@link #UNKNOWN} when it cannot. */
    public static GitState read(Path root) {
        if (!Files.exists(root.resolve(".git"))) {
            return UNKNOWN;
        }
        String head = run(root, List.of("git", "rev-parse", "--short", "HEAD"));
        if (head == null || head.isBlank()) {
            return UNKNOWN;
        }
        String status = run(root, List.of("git", "status", "--porcelain", "--untracked-files=no"));
        return new GitState(head.strip(), status != null && !status.isBlank());
    }

    private static String run(Path root, List<String> command) {
        try {
            Process p = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true).start();
            byte[] out;
            try (InputStream in = p.getInputStream()) {
                out = in.readAllBytes();
            }
            if (!p.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return null;
            }
            return p.exitValue() == 0 ? new String(out, StandardCharsets.UTF_8) : null;
        } catch (IOException e) {
            return null;   // git is not installed
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /** "7f3b80e", "7f3b80e (uncommitted changes)" or "unknown". */
    public String describe() {
        return commit == null ? "unknown" : commit + (dirty ? " (uncommitted changes)" : "");
    }
}
