package dev.ember2d.editor.uilayout;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

/**
 * File › New UI Layout… (F-062): Blank, Menu and HUD layouts written to {@code <assets>/ui/<name>.ui.json}, where the
 * manifest tool names them {@code ui.<name>}. They use the built-in pixel skin with {@code font.pixel}, which every
 * generated game has.
 */
public final class UiLayoutTemplates {

    /** The folder under the game's assets that new layouts go to. */
    public static final String FOLDER = "ui";
    public static final String SUFFIX = ".ui.json";
    private static final List<String> NAMES = List.of("Blank", "Menu", "HUD");
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_-]*");

    private UiLayoutTemplates() {
    }

    public static List<String> names() {
        return NAMES;
    }

    /** The template's text, as the editor writes it. */
    public static String text(String template) {
        String root = switch (template) {
            case "Blank" -> """
                    {"type": "Table", "name": "root", "children": []}""";
            case "Menu" -> """
                    {"type": "Table", "name": "menu", "children": [
                      {"type": "Label", "name": "title", "style": "title", "text": {"key": "menu.title"},
                       "cell": {"padBottom": 16, "row": true}},
                      {"type": "Menu", "name": "main", "back": "quit", "cell": {"width": 120}, "items": [
                        {"type": "TextButton", "name": "play", "text": "Play", "event": "play"},
                        {"type": "TextButton", "name": "options", "text": "Options", "event": "options"},
                        {"type": "TextButton", "name": "quit", "text": "Quit", "event": "quit"}]}]}""";
            case "HUD" -> """
                    {"type": "Table", "name": "hud", "align": "topLeft", "pad": 4, "children": [
                      {"type": "Label", "name": "score", "text": "Score 0", "cell": {"expandX": true, "align": "left"}},
                      {"type": "ProgressBar", "name": "health", "min": 0, "max": 10, "value": 10,
                       "cell": {"width": 60}}]}""";
            default -> throw new IllegalArgumentException("Not a UI layout template: " + template);
        };
        String file = "{\"version\": 1, \"skin\": {\"pixel\": \"font.pixel\"}, \"root\": " + root + "}";
        try {
            return UiLayoutDocument.parse(file).toJson();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Why {@code name} cannot be a new layout in {@code assetsDir}, or null when it can. */
    public static String nameProblem(String name, Path assetsDir) {
        if (name == null || !NAME.matcher(name).matches()) {
            return "Use lower-case letters, digits, '-' and '_' (for example: main_menu).";
        }
        if (Files.exists(assetsDir.resolve(FOLDER).resolve(name + SUFFIX), LinkOption.NOFOLLOW_LINKS)) {
            return FOLDER + "/" + name + SUFFIX + " already exists.";
        }
        return null;
    }

    /** Writes {@code <assetsDir>/ui/<name>.ui.json} from a template; the new file. */
    public static Path create(String template, String name, Path assetsDir) throws IOException {
        String problem = nameProblem(name, assetsDir);
        if (problem != null) {
            throw new IOException(problem);
        }
        String text = text(template);
        Path folder = assetsDir.resolve(FOLDER);
        Files.createDirectories(folder);
        Path file = folder.resolve(name + SUFFIX);
        Files.writeString(file, text, java.nio.charset.StandardCharsets.UTF_8);
        return file;
    }
}
