package dev.ember2d.editor.animation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.editor.animation.ClipsDocument.ClipFields;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Animation tab's clip sets (F-058): lossless files in their own layout, and edits that touch only their target. */
class ClipsDocumentTest {

    @TempDir
    Path temp;

    static Path frog() {
        return AnimationTestSupport.platformerAssets().resolve("anim/frog.clips.json");
    }

    static Path goldPlayer() {
        return AnimationTestSupport.repoRoot().resolve("demos/demo-gold-in-shadows/core/assets/anim/player.clips.json");
    }

    @Test
    void everyAnimationFileInTheRepositoryRoundTripsByteForByte() throws IOException {
        List<Path> files = AnimationTestSupport.repositoryFiles();
        assertThat(files).hasSizeGreaterThan(10);
        for (Path f : files) {
            String text = Files.readString(f, StandardCharsets.UTF_8);
            AnimationDocument doc = f.toString().endsWith(".asm.json") ? AsmDocument.load(f) : ClipsDocument.load(f);
            assertThat(doc.toJson()).as(f.toString()).isEqualTo(text);
            Path copy = temp.resolve(f.getFileName());
            doc.save(copy);
            assertThat(Files.readAllBytes(copy)).as(f.toString()).isEqualTo(Files.readAllBytes(f));
            String crlf = text.replace("\n", "\r\n");
            AnimationDocument crlfDoc = f.toString().endsWith(".asm.json") ? AsmDocument.parse(crlf, "x")
                    : ClipsDocument.parse(crlf, "x");
            assertThat(crlfDoc.toJson()).as(f + " with CRLF").isEqualTo(crlf);
        }
    }

    @Test
    void readsTheFrogsClips() throws IOException {
        ClipsDocument doc = ClipsDocument.load(frog());

        assertThat(doc.clipNames()).containsExactly("idle", "run", "jump", "fall", "hit");
        assertThat(doc.defaultFrameDuration()).isEqualTo(0.05f);
        ClipFields run = doc.clip("run");
        assertThat(run.source()).isEqualTo(ClipFields.Source.SHEET);
        assertThat(run.sheet()).isEqualTo("tex.frog_run");
        assertThat(run.frameWidth()).isEqualTo(32);
        assertThat(run.first()).isZero();
        assertThat(run.last()).isEqualTo(11);
        assertThat(run.events()).containsEntry(2, "step").containsEntry(8, "step");
        assertThat(run.frameDuration()).isNaN();
        assertThat(doc.clip("hit").mode()).isEqualTo("once");
        assertThat(doc.clip("hit").frameDuration()).isEqualTo(0.06f);
        assertThat(doc.clip("nope")).isNull();
    }

    @Test
    void anEditChangesOnlyItsFieldAndKeepsTheLayout() throws IOException {
        String text = Files.readString(frog(), StandardCharsets.UTF_8);
        ClipsDocument doc = ClipsDocument.load(frog());

        ClipsDocument edited = doc.withClip("run", doc.clip("run").withFrameDuration(0.08f));

        String expected = text.replace(
                "   \"events\": {\n    \"2\": \"step\",\n    \"8\": \"step\"\n   }\n  },\n",
                "   \"events\": {\n    \"2\": \"step\",\n    \"8\": \"step\"\n   },\n"
                        + "   \"frameDuration\": 0.08\n  },\n");
        assertThat(expected).isNotEqualTo(text);
        assertThat(edited.toJson()).isEqualTo(expected);
        assertThat(edited.withClip("run", doc.clip("run")).toJson()).isEqualTo(text);
    }

    @Test
    void framesEventsAndModeAreWrittenInTheFilesStyle() throws IOException {
        ClipsDocument doc = ClipsDocument.load(frog());
        TreeMap<Integer, String> events = new TreeMap<>();
        events.put(1, "land");

        ClipsDocument edited = doc.withClip("jump", doc.clip("jump").withFrames(0, 0).withMode("pingpong")
                .withEvents(events));

        assertThat(edited.toJson()).contains("  \"jump\": {\n   \"sheet\": \"tex.frog_jump\",\n"
                + "   \"frameWidth\": 32,\n   \"frameHeight\": 32,\n   \"frames\": [\n    0,\n    0\n   ],\n"
                + "   \"mode\": \"pingpong\",\n   \"events\": {\n    \"1\": \"land\"\n   }\n  },\n");
        ClipsDocument noRange = edited.withClip("jump", edited.clip("jump").withFrames(-1, -1).withMode(null)
                .withEvents(new TreeMap<>()));
        assertThat(noRange.clip("jump").first()).isEqualTo(-1);
        assertThat(noRange.toJson()).doesNotContain("pingpong").doesNotContain("land");
    }

    @Test
    void oneLineClipsStayOnOneLineAndNewOnesFollowThem() throws IOException {
        String text = Files.readString(goldPlayer(), StandardCharsets.UTF_8);
        ClipsDocument doc = ClipsDocument.load(goldPlayer());

        ClipsDocument edited = doc.withClip("walk", doc.clip("walk").withFrames(8, 10))
                .withNewClip("dash", ClipFields.sheet("tex.character", 16, 16).withFrames(20, 23));

        assertThat(edited.toJson()).contains(
                "    \"walk\": {\"sheet\": \"tex.character\", \"frameWidth\": 16, \"frameHeight\": 16, "
                        + "\"frames\": [8, 10]},\n");
        assertThat(edited.toJson()).endsWith(
                "    \"dash\": {\"sheet\": \"tex.character\", \"frameWidth\": 16, \"frameHeight\": 16, "
                        + "\"frames\": [20, 23]}\n  }\n}\n");
        assertThat(edited.toJson().lines().count()).isEqualTo(text.lines().count() + 1);
    }

    @Test
    void aNewClipInAMultiLineFileIsMultiLine() throws IOException {
        ClipsDocument doc = ClipsDocument.load(frog());

        ClipsDocument edited = doc.withNewClip("blink", ClipFields.sheet("tex.frog_idle", 32, 32).withFrames(3, 4));

        assertThat(edited.toJson()).endsWith("  \"blink\": {\n   \"sheet\": \"tex.frog_idle\",\n"
                + "   \"frameWidth\": 32,\n   \"frameHeight\": 32,\n   \"frames\": [\n    3,\n    4\n   ]\n"
                + "  }\n }\n}\n");
    }

    @Test
    void clipsAreAddedRenamedDuplicatedMovedAndRemovedInPlace() throws IOException {
        ClipsDocument doc = ClipsDocument.load(frog());

        assertThat(doc.withRenamed("run", "walk").clipNames()).containsExactly("idle", "walk", "jump", "fall", "hit");
        assertThat(doc.withDuplicate("run", "run_2").clipNames())
                .containsExactly("idle", "run", "run_2", "jump", "fall", "hit");
        assertThat(doc.withDuplicate("run", "run_2").clip("run_2")).isEqualTo(doc.clip("run"));
        assertThat(doc.withMoved("hit", 0).clipNames()).containsExactly("hit", "idle", "run", "jump", "fall");
        assertThat(doc.withMoved("idle", 4).clipNames()).containsExactly("run", "jump", "fall", "hit", "idle");
        assertThat(doc.withoutClip("jump").clipNames()).containsExactly("idle", "run", "fall", "hit");
        assertThatThrownBy(() -> doc.withRenamed("run", "idle")).hasMessageContaining("already a clip \"idle\"");
        assertThatThrownBy(() -> doc.withNewClip(" ", ClipFields.sheet("t", 1, 1))).hasMessageContaining("name");
        assertThat(AnimationDocument.unique(doc.clipNames(), "run")).isEqualTo("run_2");
    }

    @Test
    void changingTheSourceReplacesTheSourceFields() throws IOException {
        ClipsDocument doc = ClipsDocument.load(frog());

        ClipFields atlas = doc.clip("idle").withSource(ClipFields.Source.ATLAS).withAtlas("atlas.frog", "frog/idle");
        ClipsDocument edited = doc.withClip("idle", atlas);

        assertThat(edited.toJson()).contains("  \"idle\": {\n   \"atlas\": \"atlas.frog\",\n"
                + "   \"regions\": \"frog/idle\"\n  },\n");
        ClipFields ase = edited.clip("idle").withSource(ClipFields.Source.ASEPRITE)
                .withAseprite("ase.frog", "tex.frog", "idle");
        assertThat(edited.withClip("idle", ase).clip("idle"))
                .extracting(ClipFields::aseprite, ClipFields::texture, ClipFields::tag, ClipFields::atlas)
                .containsExactly("ase.frog", "tex.frog", "idle", null);
    }

    @Test
    void theDefaultFrameDurationIsAddedBeforeClipsAndRemovedWithItsObject() throws IOException {
        ClipsDocument doc = ClipsDocument.parse("{\n \"version\": 1,\n \"clips\": {\n  \"a\": {\n   \"sheet\": \"t\"\n"
                + "  }\n }\n}\n", "a.clips.json");

        ClipsDocument withDefault = doc.withDefaultFrameDuration(0.1f);

        assertThat(withDefault.toJson()).startsWith("{\n \"version\": 1,\n \"defaults\": {\n  \"frameDuration\": 0.1\n"
                + " },\n \"clips\"");
        assertThat(withDefault.withDefaultFrameDuration(Float.NaN).toJson()).isEqualTo(doc.toJson());
    }

    @Test
    void unknownFieldsAreKept() throws IOException {
        ClipsDocument doc = ClipsDocument.parse("{\"version\": 1, \"author\": \"me\", \"clips\": {\"a\": "
                + "{\"sheet\": \"t\", \"frameWidth\": 8, \"frameHeight\": 8, \"note\": 3}}}\n", "a.clips.json");

        ClipsDocument edited = doc.withClip("a", doc.clip("a").withMode("once"));

        assertThat(edited.toJson()).isEqualTo("{\"version\": 1, \"author\": \"me\", \"clips\": {\"a\": "
                + "{\"sheet\": \"t\", \"frameWidth\": 8, \"frameHeight\": 8, \"note\": 3, \"mode\": \"once\"}}}\n");
    }

    @Test
    void invalidJsonNamesTheLine() {
        assertThatThrownBy(() -> ClipsDocument.parse("{\n \"version\": 1,\n \"clips\": {\n", "bad.clips.json"))
                .hasMessageContaining("bad.clips.json, line 4");
        assertThatThrownBy(() -> ClipsDocument.parse("[]", "list.clips.json")).hasMessageContaining("JSON object");
    }

    @Test
    void historyUndoesBackToTheOriginalBytes() throws IOException {
        String text = Files.readString(frog(), StandardCharsets.UTF_8);
        ClipsDocument doc = ClipsDocument.load(frog());
        AnimationHistory<ClipsDocument> history = new AnimationHistory<>(doc);

        history.record(doc.withRenamed("run", "walk"), "Rename clip");
        history.record(history.current().withoutClip("hit"), "Delete clip");
        history.record(history.current(), "nothing");

        assertThat(history.dirty()).isTrue();
        assertThat(history.undoLabel()).isEqualTo("Delete clip");
        history.undo();
        history.undo();
        assertThat(history.canUndo()).isFalse();
        assertThat(history.dirty()).isFalse();
        assertThat(history.current().toJson()).isEqualTo(text);
        history.redo();
        assertThat(history.current().clipNames()).contains("walk");
        history.markSaved();
        assertThat(history.dirty()).isFalse();
    }
}
