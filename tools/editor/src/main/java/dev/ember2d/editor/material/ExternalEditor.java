package dev.ember2d.editor.material;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Opens a shader file outside the editor (F-059, decision 1A): with the configured command
 * ({@code workspace.json} {@code ui.externalShaderEditor}, such as {@code code -g {file}:{line}}), else with the
 * system's default program for the file.
 */
public final class ExternalEditor {

    private ExternalEditor() {
    }

    /**
     * The command line for a template: split on spaces, {@code {file}} and {@code {line}} replaced (line 0 becomes
     * 1); the file is appended when the template does not name it.
     */
    public static List<String> command(String template, Path file, int line) {
        List<String> out = new ArrayList<>();
        String abs = file.toAbsolutePath().normalize().toString();
        boolean named = false;
        for (String part : template.strip().split("\s+")) {
            if (part.contains("{file}")) {
                named = true;
            }
            out.add(part.replace("{file}", abs).replace("{line}", Integer.toString(Math.max(1, line))));
        }
        if (!named) {
            out.add(abs);
        }
        return out;
    }

    /** Opens the file; returns null, or why it could not. */
    public static String open(String template, Path file, int line) {
        try {
            if (template != null && !template.isBlank()) {
                new ProcessBuilder(command(template, file, line))
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
                return null;
            }
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                return "This desktop cannot open files from Java; set ui.externalShaderEditor in workspace.json.";
            }
            Desktop.getDesktop().open(file.toFile());
            return null;
        } catch (IOException | RuntimeException e) {
            return "Could not open " + file.getFileName() + ": " + e.getMessage();
        }
    }
}
