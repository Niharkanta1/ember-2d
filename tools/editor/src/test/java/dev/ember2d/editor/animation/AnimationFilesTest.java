package dev.ember2d.editor.animation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** File helpers, the graph's geometry and the transition reasons of the Animation tab (F-058). */
class AnimationFilesTest {

    @TempDir
    Path temp;

    @Test
    void findsTheGamesAnimationFiles() throws IOException {
        Files.createDirectories(temp.resolve("anim/sub"));
        Files.writeString(temp.resolve("anim/hero.clips.json"), "{}");
        Files.writeString(temp.resolve("anim/sub/hero.asm.json"), "{}");
        Files.writeString(temp.resolve("anim/other.json"), "{}");

        List<Path> found = AnimationFiles.animations(temp);

        assertThat(found).extracting(p -> AnimationFiles.relative(temp, p))
                .containsExactly("anim/hero.clips.json", "anim/sub/hero.asm.json");
        assertThat(AnimationFiles.isAsm(found.get(1))).isTrue();
        assertThat(AnimationFiles.animations(temp.resolve("missing"))).isEmpty();
    }

    @Test
    void newStateMachinesAreWrittenBesideTheirClipSetAndNeverOverwrite() throws IOException {
        Path anim = Files.createDirectories(temp.resolve("anim"));
        assertThat(AnimationFiles.newAsmProblems(temp, anim, "hero", "anim.hero")).isEmpty();
        assertThat(AnimationFiles.newAsmProblems(temp, anim, "Hero!", null)).hasSize(2);

        Path file = AnimationFiles.createAsm(anim, "hero", "anim.hero", List.of("idle", "run"));

        assertThat(AsmDocument.load(file).stateNames()).containsExactly("idle", "run");
        assertThat(AnimationFiles.newAsmProblems(temp, anim, "hero", "anim.hero"))
                .containsExactly("anim/hero.asm.json already exists");
        assertThatThrownBy(() -> AnimationFiles.createAsm(anim, "hero", "anim.hero", List.of("idle")))
                .hasMessageContaining("already exists");
    }

    @Test
    void makeClipsOutputFollowsTheToolsNaming() throws IOException {
        assertThat(AnimationFiles.relative(temp, AnimationFiles.makeClipsOutput(temp, "gfx/Hero Sprites/", "")))
                .isEqualTo("anim/hero_sprites.clips.json");
        assertThat(AnimationFiles.relative(temp, AnimationFiles.makeClipsOutput(temp, "gfx\\hero.json", null)))
                .isEqualTo("anim/hero.clips.json");
        assertThat(AnimationFiles.relative(temp, AnimationFiles.makeClipsOutput(temp, "gfx/hero", "Big-Hero")))
                .isEqualTo("anim/big_hero.clips.json");
        assertThat(AnimationFiles.makeClipsOutput(temp, " ", null)).isNull();

        Files.createDirectories(temp.resolve("gfx/hero"));
        assertThat(AnimationFiles.makeClipsProblems(temp, "gfx/hero", "", "32x32", "0.1")).isEmpty();
        assertThat(AnimationFiles.makeClipsProblems(temp, "gfx/nope", "", "32", "-1")).hasSize(3);
        Files.createDirectories(temp.resolve("anim"));
        Files.writeString(temp.resolve("anim/hero.clips.json"), "{}");
        assertThat(AnimationFiles.makeClipsProblems(temp, "gfx/hero", "", "", ""))
                .singleElement().asString().contains("never overwrites");
    }

    @Test
    void revealUsesEachSystemsFileManager() {
        Path f = temp.resolve("anim/hero.asm.json");
        assertThat(AnimationFiles.revealCommand("Windows 11", f)).containsExactly("explorer.exe", "/select,"
                + f.toAbsolutePath().normalize());
        assertThat(AnimationFiles.revealCommand("Mac OS X", f)).containsExactly("open", "-R",
                f.toAbsolutePath().normalize().toString());
        assertThat(AnimationFiles.revealCommand("Linux", f)).containsExactly("xdg-open",
                f.toAbsolutePath().normalize().getParent().toString());
    }

    @Test
    void graphLayoutKeepsSavedBoxesAndFillsFreeCells() {
        Map<String, float[]> placed = AsmGraph.place(List.of("idle", "run", "jump", "fall", "hit"),
                Map.of("run", new float[] {AsmGraph.MARGIN, AsmGraph.MARGIN + AsmGraph.BOX_H + 22f}));

        assertThat(placed.keySet()).containsExactlyInAnyOrder("idle", "run", "jump", "fall", "hit");
        assertThat(placed.get("run")).containsExactly(AsmGraph.MARGIN, AsmGraph.MARGIN + AsmGraph.BOX_H + 22f);
        assertThat(placed.get("idle")[0]).as("the first cell is taken by run").isEqualTo(AsmGraph.MARGIN
                + AsmGraph.GRID_X);
        for (String a : placed.keySet()) {
            for (String b : placed.keySet()) {
                if (!a.equals(b)) {
                    assertThat(placed.get(a)).as(a + " and " + b + " do not overlap").isNotEqualTo(placed.get(b));
                }
            }
        }
    }

    @Test
    void arrowsMeetTheBoxBordersAndArrowHitsAreMeasured() {
        float[] onRight = AsmGraph.border(0f, 0f, 40f, 14f, 100f, 0f);
        assertThat(onRight).containsExactly(40f, 0f);
        float[] below = AsmGraph.border(0f, 0f, 40f, 14f, 0f, 100f);
        assertThat(below).containsExactly(0f, 14f);

        float[] there = AsmGraph.arrow(0f, 0f, 40f, 14f, 200f, 0f, 40f, 14f, 5f);
        float[] back = AsmGraph.arrow(200f, 0f, 40f, 14f, 0f, 0f, 40f, 14f, 5f);
        assertThat(there[1]).isEqualTo(5f);
        assertThat(back[1]).as("the way back runs on the other side").isEqualTo(-5f);
        assertThat(there[0]).isEqualTo(40f);
        assertThat(there[2]).isEqualTo(160f);

        assertThat(AsmGraph.distanceToSegment(50f, 3f, 0f, 0f, 100f, 0f)).isCloseTo(3f, within(1e-5f));
        assertThat(AsmGraph.distanceToSegment(-4f, 3f, 0f, 0f, 100f, 0f)).isCloseTo(5f, within(1e-5f));
    }

    @Test
    void aDemoAnimationIsEditableButNeverSaved() throws IOException {
        Path anim = Files.createDirectories(temp.resolve("anim"));
        Path file = AnimationFiles.createAsm(anim, "hero", "anim.hero", List.of("idle"));
        String before = Files.readString(file);

        AnimationPanel demo = AnimationPanel.open(file, "Built-in demo: changes are never saved.");

        assertThat(demo.readOnly()).as("demo files can be edited").isFalse();
        assertThat(demo.saveBlockedReason()).contains("never saved");
        assertThat(demo.dirty()).isFalse();
        assertThat(demo.save()).contains("never saved");
        assertThat(Files.readString(file)).isEqualTo(before);
        assertThat(AnimationPanel.open(file, null).save()).isNull();
    }

    @Test
    void theLastTransitionNamesItsIndex() {
        assertThat(AnimationPanel.transitionIndex("idle -> run (transitions[12])")).isEqualTo(12);
        assertThat(AnimationPanel.transitionIndex("hit -> idle (finished)")).isEqualTo(-1);
        assertThat(AnimationPanel.transitionIndex("(start) -> idle (initial)")).isEqualTo(-1);
    }

    @Test
    void previewZoomFitsWholeNumbers() {
        assertThat(ClipPreview.fit(32f, 32f, 300f, 200f)).isEqualTo(6);
        assertThat(ClipPreview.fit(32f, 32f, 20f, 20f)).isEqualTo(1);
        assertThat(ClipPreview.fit(8f, 8f, 1000f, 1000f)).isEqualTo(8);
        assertThat(ClipPreview.ms(0.0625f)).isEqualTo("63ms");
    }
}
