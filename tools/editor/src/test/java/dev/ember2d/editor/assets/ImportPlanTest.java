package dev.ember2d.editor.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Copying files into the assets folder (F-054). */
class ImportPlanTest {

    @TempDir
    Path dir;

    private Path assets;
    private Path outside;

    @BeforeEach
    void setUp() throws IOException {
        assets = Files.createDirectories(dir.resolve("assets"));
        outside = Files.createDirectories(dir.resolve("downloads"));
    }

    private static Path write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    private String read(String path) throws IOException {
        return Files.readString(assets.resolve(path), StandardCharsets.UTF_8);
    }

    @Test
    void plansTargetsInTheFolderAndMarksClashes() throws IOException {
        write(assets.resolve("gfx/boss.png"), "old");
        Path boss = write(outside.resolve("boss.png"), "new");
        Path hero = write(outside.resolve("hero.png"), "hero");

        List<ImportPlan.ImportStep> steps = ImportPlan.plan(assets, List.of(boss, hero), "gfx");

        assertThat(steps).extracting(ImportPlan.ImportStep::target).containsExactly("gfx/boss.png", "gfx/hero.png");
        assertThat(steps).extracting(ImportPlan.ImportStep::clash).containsExactly(true, false);
        assertThat(ImportPlan.plan(assets, List.of(hero), "")).extracting(ImportPlan.ImportStep::target)
                .containsExactly("hero.png");
        assertThat(ImportPlan.plan(assets, List.of(hero), "sfx//")).extracting(ImportPlan.ImportStep::target)
                .containsExactly("sfx/hero.png");
    }

    @Test
    void aFolderKeepsItsNameAndSubFolders() throws IOException {
        write(outside.resolve("pack/a.png"), "a");
        write(outside.resolve("pack/sub/b.png"), "b");

        List<ImportPlan.ImportStep> steps = ImportPlan.plan(assets, List.of(outside.resolve("pack")), "gfx/");

        assertThat(steps).extracting(ImportPlan.ImportStep::target)
                .containsExactly("gfx/pack/a.png", "gfx/pack/sub/b.png");
    }

    @Test
    void theSameTargetTwiceClashes() throws IOException {
        Path a = write(outside.resolve("one/boss.png"), "1");
        Path b = write(outside.resolve("two/boss.png"), "2");

        List<ImportPlan.ImportStep> steps = ImportPlan.plan(assets, List.of(a, b), "gfx");

        assertThat(steps).extracting(ImportPlan.ImportStep::clash).containsExactly(false, true);
        ImportPlan.Result result = ImportPlan.execute(assets, steps,
                Map.of("gfx/boss.png", ImportPlan.Choice.KEEP_BOTH));
        assertThat(result.copied()).containsExactly("gfx/boss.png", "gfx/boss (2).png");
        assertThat(read("gfx/boss.png")).isEqualTo("1");
        assertThat(read("gfx/boss (2).png")).isEqualTo("2");
    }

    @Test
    void foldersOutsideTheAssetsAreRefused() throws IOException {
        Path hero = write(outside.resolve("hero.png"), "hero");
        assertThat(ImportPlan.folderProblem("gfx/ui")).isNull();
        assertThat(ImportPlan.folderProblem("")).isNull();
        for (String bad : List.of("../x", "gfx/../..", "/abs", "C:/x", "./.")) {
            assertThat(ImportPlan.folderProblem(bad)).as(bad).isNotNull();
        }
        assertThatThrownBy(() -> ImportPlan.plan(assets, List.of(hero), "../core"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ImportPlan.plan(assets, List.of(outside.resolve("nope.png")), "gfx"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void choicesReplaceKeepBothOrSkip() throws IOException {
        write(assets.resolve("gfx/a.png"), "old a");
        write(assets.resolve("gfx/b.png"), "old b");
        write(assets.resolve("gfx/c.png"), "old c");
        write(assets.resolve("gfx/c (2).png"), "older c");
        List<Path> sources = List.of(write(outside.resolve("a.png"), "new a"), write(outside.resolve("b.png"), "new b"),
                write(outside.resolve("c.png"), "new c"), write(outside.resolve("d.png"), "new d"));
        List<ImportPlan.ImportStep> steps = ImportPlan.plan(assets, sources, "gfx");

        ImportPlan.Result result = ImportPlan.execute(assets, steps, Map.of(
                "gfx/a.png", ImportPlan.Choice.REPLACE,
                "gfx/c.png", ImportPlan.Choice.KEEP_BOTH));   // b has no choice: skipped

        assertThat(result.failure()).isNull();
        assertThat(result.copied()).containsExactly("gfx/a.png", "gfx/c (3).png", "gfx/d.png");
        assertThat(result.skipped()).containsExactly("gfx/b.png");
        assertThat(read("gfx/a.png")).isEqualTo("new a");
        assertThat(read("gfx/b.png")).isEqualTo("old b");
        assertThat(read("gfx/c.png")).isEqualTo("old c");
        assertThat(read("gfx/c (3).png")).isEqualTo("new c");
        assertThat(read("gfx/d.png")).isEqualTo("new d");
    }

    @Test
    void keepBothNamesSkipTakenNames() throws IOException {
        write(assets.resolve("gfx/boss (2).png"), "x");
        assertThat(ImportPlan.keepBothName(assets, "gfx/boss.png", Set.of())).isEqualTo("gfx/boss (3).png");
        assertThat(ImportPlan.keepBothName(assets, "gfx/boss.png", Set.of("gfx/boss (3).png")))
                .isEqualTo("gfx/boss (4).png");
        assertThat(ImportPlan.keepBothName(assets, "README", Set.of())).isEqualTo("README (2)");
    }

    @Test
    void stopsAtTheFirstFailureAndKeepsWhatWasCopied() throws IOException {
        Path a = write(outside.resolve("a.png"), "a");
        Path b = write(outside.resolve("b.png"), "b");
        Path c = write(outside.resolve("c.png"), "c");
        List<ImportPlan.ImportStep> steps = ImportPlan.plan(assets, List.of(a, b, c), "gfx");
        Files.delete(b);   // vanished between planning and importing

        ImportPlan.Result result = ImportPlan.execute(assets, steps, Map.of());

        assertThat(result.copied()).containsExactly("gfx/a.png");
        assertThat(result.failure()).contains("b.png");
        assertThat(Files.exists(assets.resolve("gfx/c.png"))).isFalse();
    }
}
