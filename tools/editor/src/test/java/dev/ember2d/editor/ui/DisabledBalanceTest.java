package dev.ember2d.editor.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every editor source file calls {@code ImGui.endDisabled()} as often as {@code ImGui.beginDisabled(...)}.
 * A stray {@code endDisabled()} (left behind when a {@code beginDisabled} was removed) makes ImGui report
 * "Calling EndDisabled() too many times!" and abort with asserts on; the Inspector had one.
 */
class DisabledBalanceTest {

    private static final Pattern BEGIN = Pattern.compile("ImGui\\.beginDisabled\\(");
    private static final Pattern END = Pattern.compile("ImGui\\.endDisabled\\(");

    @Test
    void beginAndEndDisabledBalanceInEverySourceFile() throws IOException {
        Path root = Path.of("src/main/java");
        assertThat(root.resolve("dev/ember2d/editor/app/EditorApplication.java")).isRegularFile();
        List<String> unbalanced = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                int begins = count(BEGIN, text);
                int ends = count(END, text);
                if (begins != ends) {
                    unbalanced.add(root.relativize(file) + ": " + begins + " begin, " + ends + " end");
                }
            }
        }
        assertThat(unbalanced).isEmpty();
    }

    private static int count(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }
}
