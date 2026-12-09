package dev.ember2d.editor.input;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A game's input.json in the Input tab (F-063): lossless round trips, edits, conflicts and the runtime's checks. */
class InputDocumentTest {

    /** Demo files whose lines were wrapped by hand inside one-line values; the writer cannot keep those breaks. */
    static final List<String> HAND_WRAPPED = List.of("demo-gold-in-shadows", "demo-physics-platformer",
            "demo-platformer", "demo-tile-shapes");
    static final Path DEMOS = Path.of("../../demos").toAbsolutePath().normalize();

    @TempDir
    Path temp;

    static List<Path> demoFiles() throws IOException {
        try (Stream<Path> s = Files.list(DEMOS)) {
            return s.map(d -> d.resolve("core/assets/input.json")).filter(Files::isRegularFile).sorted().toList();
        }
    }

    static InputDocument shooter() throws IOException {
        return InputDocument.load(DEMOS.resolve("demo-shooter/core/assets/input.json"));
    }

    @Test
    void everyDemoFileWritesBackTheSameBytesAndIsValid() throws IOException {
        List<Path> files = demoFiles();
        assertThat(files).hasSizeGreaterThan(10);
        List<String> differ = new ArrayList<>();
        for (Path f : files) {
            String text = Files.readString(f, StandardCharsets.UTF_8);
            InputDocument d = InputDocument.parse(text, "input.json");
            assertThat(d.runtimeProblems()).as(f.toString()).isEmpty();
            if (!d.toJson().equals(text)) {
                differ.add(f.getParent().getParent().getParent().getFileName().toString());
                // only whitespace differs: the same text without spaces and line breaks
                assertThat(d.toJson().replaceAll("\\s+", "")).as(f.toString())
                        .isEqualTo(text.replaceAll("\\s+", ""));
            }
        }
        assertThat(differ).as("files with hand-wrapped lines, written back unwrapped").containsExactlyElementsOf(
                HAND_WRAPPED);
    }

    @Test
    void readsContextsActionsAxesAndTouchControls() throws IOException {
        InputDocument d = shooter();
        assertThat(d.contexts()).containsExactly("gameplay", "ui");
        assertThat(d.actions("gameplay")).containsExactly("fire", "reload", "pause", "menu");
        assertThat(d.bindings("gameplay", "fire")).containsExactly("MOUSE_LEFT", "SPACE");
        assertThat(d.axes("gameplay")).containsExactly("move", "aim");
        assertThat(d.axis2D("gameplay", "move")).isTrue();
        assertThat(d.axisBindings("gameplay", "aim", "up")).containsExactly("UP");
        assertThat(d.hasTouchControls()).isTrue();
        assertThat(d.touchValue("aimStick", "x")).isEqualTo(150f);
        assertThat(d.touchValue("buttons", 1, "label")).isEqualTo("II");
        assertThat(d.buttonCount()).isEqualTo(2);
        assertThat(d.touchConfig().aimStick().fireAction()).isEqualTo("fire");
    }

    @Test
    void anEditChangesOnlyItsOwnLinesInTheFilesLayout() throws IOException {
        InputDocument d = shooter();
        String before = d.toJson();
        String after = d.withBindings("gameplay", "reload", List.of("R", "F")).toJson();
        List<String> a = new ArrayList<>(before.lines().toList());
        List<String> b = new ArrayList<>(after.lines().toList());
        assertThat(b).hasSize(a.size() + 1);
        assertThat(b.removeAll(a)).isTrue();
        assertThat(b).containsExactly("     \"R\",", "     \"F\"");   // the expanded demo layout is kept
        assertThat(d.toJson()).as("immutable").isEqualTo(before);
    }

    @Test
    void conflictsAreBindingsUsedTwiceInOneContext() throws IOException {
        InputDocument d = shooter();
        assertThat(d.conflicts()).isEmpty();   // ESCAPE in gameplay and in ui is fine
        InputDocument both = d.withBindings("gameplay", "fire", List.of("MOUSE_LEFT", "SPACE", "R"));
        assertThat(both.conflicts()).singleElement().satisfies(c -> {
            assertThat(c.context()).isEqualTo("gameplay");
            assertThat(c.message()).isEqualTo("R is bound to fire and reload in gameplay");
        });
        InputDocument axis = d.withBindings("gameplay", "pause", List.of("P", "W"));
        assertThat(axis.conflicts()).extracting(InputDocument.Conflict::message)
                .containsExactly("W is bound to pause and move up in gameplay");
    }

    @Test
    void renamesFollowIntoTheTouchControls() throws IOException {
        InputDocument d = shooter().withActionRenamed("gameplay", "reload", "load").withAxisRenamed("gameplay", "aim",
                "look").withActionRenamed("gameplay", "fire", "shoot");
        assertThat(d.actions("gameplay")).containsExactly("shoot", "load", "pause", "menu");
        assertThat(d.touchValue("buttons", 0, "action")).isEqualTo("load");
        assertThat(d.touchValue("aimStick", "axis")).isEqualTo("look");
        assertThat(d.touchValue("aimStick", "fire")).isEqualTo("shoot");
        assertThat(d.runtimeProblems()).isEmpty();
    }

    @Test
    void contextsActionsAndAxesCanBeAddedMovedAndRemoved() throws IOException {
        InputDocument d = InputDocument.empty("input.json")
                .withAction("gameplay", "dash").withBindings("gameplay", "dash", List.of("L_SHIFT", "PAD_X"))
                .withAxis("gameplay", "move", true)
                .withAxisBindings("gameplay", "move", "left", List.of("A"))
                .withAxis("gameplay", "zoom", false)
                .withContext("menu").withAction("gameplay", "back").withActionMoved("gameplay", "back", "menu");
        assertThat(d.actions("gameplay")).containsExactly("dash");
        assertThat(d.actions("menu")).containsExactly("back");
        assertThat(d.directions("gameplay", "zoom")).containsExactly("negative", "positive");
        assertThat(d.nameUsed("move")).isTrue();
        assertThat(d.runtimeProblems()).isEmpty();
        assertThat(d.withNormalize("gameplay", "move", false).normalize("gameplay", "move")).isFalse();
        InputDocument fewer = d.withoutAxis("gameplay", "zoom").withoutContext("menu");
        assertThat(fewer.axes("gameplay")).containsExactly("move");
        assertThat(fewer.contexts()).containsExactly("gameplay");
        assertThat(d.withContextRenamed("menu", "pause").contexts()).containsExactly("gameplay", "pause");
    }

    @Test
    void theRuntimesMessagesAreTheProblems() throws IOException {
        InputDocument bad = InputDocument.empty("input.json").withAction("gameplay", "jump")
                .withBindings("gameplay", "jump", List.of("NOT_A_KEY"));
        assertThat(bad.runtimeProblems()).singleElement().asString().contains("NOT_A_KEY");
        InputDocument button = InputDocument.empty("input.json").withTouchControls(true).withButtonAdded();
        assertThat(button.runtimeProblems()).as("a button needs an action").isNotEmpty();
    }

    @Test
    void touchControlsAreAddedAndEditedWithTheRuntimesRules() throws IOException {
        InputDocument d = InputDocument.empty("input.json").withAxis("gameplay", "move", true)
                .withAxis("gameplay", "aim", true).withAction("gameplay", "jump")
                .withTouchControls(true).withStick("joystick").withAimStick(true).withButtonAdded()
                .withTouchValue("J", "buttons", 0, "label").withTouchValue(150, "buttons", 0, "y")
                .withTouch("tapTime", 0.25f);
        assertThat(d.runtimeProblems()).isEmpty();
        assertThat(d.touchConfig().joystick().axis()).isEqualTo("move");
        assertThat(d.touchConfig().aimStick().axis()).isEqualTo("aim");
        assertThat(d.touchConfig().buttons()).singleElement().satisfies(b -> {
            assertThat(b.action()).isEqualTo("jump");
            assertThat(b.label()).isEqualTo("J");
            assertThat(b.y()).isEqualTo(150f);
        });
        assertThat(d.touch("tapTime")).isEqualTo(0.25f);
        assertThat(d.withTouch("tapTime", null).toJson()).doesNotContain("\"touch\"");
        InputDocument dpad = d.withStick("dpad");
        assertThat(dpad.hasControl("joystick")).isFalse();
        assertThat(dpad.touchConfig().dpad()).isNotNull();
        assertThat(d.withButtonRemoved(0).buttonCount()).isZero();
        assertThat(d.withTouchControls(false).hasTouchControls()).isFalse();
    }

    @Test
    void savesAtomicallyAndKeepsCrlf() throws IOException {
        Path f = temp.resolve("input.json");
        Files.writeString(f, "{\r\n  \"version\": 1,\r\n  \"contexts\": {\r\n    \"gameplay\": {\r\n"
                + "      \"actions\": {\r\n        \"quit\": [\"ESCAPE\"]\r\n      },\r\n      \"axes\": {}\r\n"
                + "    }\r\n  }\r\n}\r\n");
        InputDocument d = InputDocument.load(f).withBindings("gameplay", "quit", List.of("ESCAPE", "BACK"));
        d.save(f);
        assertThat(Files.readString(f)).contains("\"quit\": [\"ESCAPE\", \"BACK\"]\r\n").doesNotContain("\n\n");
        try (Stream<Path> s = Files.list(temp)) {
            assertThat(s).hasSize(1);
        }
    }
}
