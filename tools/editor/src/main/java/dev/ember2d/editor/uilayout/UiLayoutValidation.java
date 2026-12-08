package dev.ember2d.editor.uilayout;

import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The UI Layout tab's checks (F-062): the runtime's problems ({@code UiLayouts.check}, one line each with its JSON
 * path), plus what only the editor can see: a string key missing in one of the game's languages and an empty event
 * name. Shown in the tab and, for open tabs, in Problems.
 */
final class UiLayoutValidation {

    /** One finding: the widget path it belongs to (or "" for the file), and the message. */
    record Finding(String path, String message, boolean error) {
        String text(String layoutId) {
            return "Layout " + layoutId + (path.isEmpty() ? "" : ", " + path) + ": " + message;
        }

        /** The widget the finding is on: its path without a property ({@code root/children/0/style} → the widget). */
        String widgetPath(UiLayoutDocument doc) {
            String p = path;
            while (!p.isEmpty() && !doc.exists(p)) {
                int slash = p.lastIndexOf('/');
                p = slash < 0 ? "" : p.substring(0, slash);
            }
            return p;
        }
    }

    private static final Pattern RUNTIME = Pattern.compile("^Layout [^,:]+(?:, ([^:]*))?: (.*)$", Pattern.DOTALL);

    private UiLayoutValidation() {
    }

    /**
     * @param runtimeProblems the lines {@code UiLayouts.check} returned
     * @param languages       each language's string keys ({@code strings.<code>}); empty when the game has none
     */
    static List<Finding> check(List<String> runtimeProblems, UiLayoutDocument doc, Map<String, Set<String>> languages) {
        List<Finding> out = new ArrayList<>();
        for (String line : runtimeProblems) {
            Matcher m = RUNTIME.matcher(line);
            out.add(m.matches() ? new Finding(m.group(1) == null ? "" : m.group(1), m.group(2), true)
                    : new Finding("", line, true));
        }
        for (String path : doc.paths()) {
            JsonValue w = doc.node(path);
            keys(out, w.get("text"), path + "/text", languages);
            for (String key : List.of("event", "back")) {
                JsonValue e = w.get(key);
                if (e != null && e.isString() && e.asString().isBlank()) {
                    out.add(new Finding(path + "/" + key, "the " + key + " name is empty (leave it out for none)",
                            false));
                }
            }
            if (path.endsWith("/page")) {
                String tab = path.substring(0, path.length() - "/page".length());
                keys(out, doc.node(tab).get("title"), tab + "/title", languages);
            }
        }
        return out;
    }

    private static void keys(List<Finding> out, JsonValue text, String path, Map<String, Set<String>> languages) {
        if (text == null || !text.isObject() || !text.has("key") || !text.get("key").isString()) {
            return;
        }
        String key = text.getString("key");
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, Set<String>> e : languages.entrySet()) {
            if (!e.getValue().contains(key)) {
                missing.add(e.getKey());
            }
        }
        if (!missing.isEmpty()) {
            out.add(new Finding(path, "string key \"" + key + "\" is missing in " + String.join(", ", missing)
                    + " (the game shows [" + key + "])", false));
        }
    }
}
