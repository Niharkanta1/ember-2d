package dev.ember2d.editor.animation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.editor.animation.AsmDocument.StateFields;
import dev.ember2d.editor.animation.AsmDocument.TransitionFields;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The Animation tab's state machines (F-058): reading, edits, renames that follow every reference, removal. */
class AsmDocumentTest {

    static Path frog() {
        return AnimationTestSupport.platformerAssets().resolve("anim/frog.asm.json");
    }

    @Test
    void readsTheFrogsMachine() throws IOException {
        AsmDocument doc = AsmDocument.load(frog());

        assertThat(doc.clipSet()).isEqualTo("anim.frog");
        assertThat(doc.initial()).isEqualTo("idle");
        assertThat(doc.parameters()).containsExactly(java.util.Map.entry("grounded", "bool"),
                java.util.Map.entry("speedX", "float"), java.util.Map.entry("velY", "float"),
                java.util.Map.entry("hit", "trigger"));
        assertThat(doc.stateNames()).containsExactly("idle", "run", "jump", "fall", "hit");
        assertThat(doc.state("run")).isEqualTo(new StateFields("run", 0.125f, "speedX", false));
        assertThat(doc.state("hit").exitOnFinish()).isTrue();
        assertThat(doc.state("idle").speed()).isNaN();
        List<TransitionFields> t = doc.transitions();
        assertThat(t).hasSize(7);
        assertThat(t.get(0)).isEqualTo(new TransitionFields("*", "hit", "hit", 10, Float.NaN, Float.NaN));
        assertThat(t.get(1).when()).isEqualTo("grounded && speedX > 0.5");
        assertThat(t.get(1).priority()).isNull();
    }

    @Test
    void renamingAParameterRewritesConditionsAndSpeedParams() throws IOException {
        AsmDocument doc = AsmDocument.load(frog());

        AsmDocument renamed = doc.withRenamedParameter("speedX", "speed");

        assertThat(renamed.parameters().keySet()).containsExactly("grounded", "speed", "velY", "hit");
        assertThat(renamed.state("run").speedParam()).isEqualTo("speed");
        assertThat(renamed.transitions().get(1).when()).isEqualTo("grounded && speed > 0.5");
        assertThat(renamed.transitions().get(2).when()).isEqualTo("grounded && speed <= 0.5");
        assertThat(renamed.withRenamedParameter("speed", "speedX").toJson()).isEqualTo(doc.toJson());
        assertThatThrownBy(() -> doc.withRenamedParameter("speedX", "velY")).hasMessageContaining("already");
        assertThatThrownBy(() -> doc.withRenamedParameter("speedX", "2fast")).hasMessageContaining("not a valid");
    }

    @Test
    void conditionRenamesMatchWholeNamesOnly() {
        assertThat(AsmDocument.renameInCondition("hit && !hitBox && a.hit > 1 && hit.x", "hit", "struck"))
                .isEqualTo("struck && !hitBox && a.hit > 1 && hit.x");
        assertThat(AsmDocument.renameInCondition("!hit&&x>0", "hit", "struck")).isEqualTo("!struck&&x>0");
    }

    @Test
    void renamingAStateRewritesInitialFromAndTo() throws IOException {
        AsmDocument doc = AsmDocument.load(frog());

        AsmDocument renamed = doc.withRenamedState("idle", "rest");

        assertThat(renamed.stateNames()).containsExactly("rest", "run", "jump", "fall", "hit");
        assertThat(renamed.initial()).isEqualTo("rest");
        assertThat(renamed.transitions().get(1).from()).isEqualTo("rest");
        assertThat(renamed.transitions().get(2).to()).isEqualTo("rest");
        assertThat(renamed.transitions().get(0).from()).isEqualTo("*");
        assertThat(renamed.withRenamedState("rest", "idle").toJson()).isEqualTo(doc.toJson());
        assertThatThrownBy(() -> doc.withRenamedState("idle", "*")).hasMessageContaining("any state");
        assertThatThrownBy(() -> doc.withRenamedState("idle", "run")).hasMessageContaining("already");
    }

    @Test
    void removingAStateRemovesItsTransitionsAndMovesInitial() throws IOException {
        AsmDocument doc = AsmDocument.load(frog());

        AsmDocument without = doc.withoutState("idle");

        assertThat(without.stateNames()).containsExactly("run", "jump", "fall", "hit");
        assertThat(without.initial()).isEqualTo("run");
        assertThat(without.transitions()).noneMatch(t -> "idle".equals(t.from()) || "idle".equals(t.to()));
        assertThat(without.transitions()).extracting(TransitionFields::to).containsExactly("hit", "jump", "fall");
        assertThat(doc.withoutState("jump").initial()).isEqualTo("idle");
    }

    @Test
    void stateEditsWriteOnlyWhatChanged() throws IOException {
        String text = Files.readString(frog(), StandardCharsets.UTF_8);
        AsmDocument doc = AsmDocument.load(frog());

        AsmDocument edited = doc.withState("idle", doc.state("idle").withSpeed(0.5f).withExitOnFinish(true));

        assertThat(edited.toJson()).isEqualTo(text.replace("  \"idle\": {\n   \"clip\": \"idle\"\n  },",
                "  \"idle\": {\n   \"clip\": \"idle\",\n   \"speed\": 0.5,\n   \"exitOnFinish\": true\n  },"));
        assertThat(edited.withState("idle", doc.state("idle")).toJson()).isEqualTo(text);
    }

    @Test
    void transitionsAreAddedEditedMovedAndRemoved() throws IOException {
        AsmDocument doc = AsmDocument.load(frog());

        AsmDocument added = doc.withNewTransition(TransitionFields.of("fall", "idle", "grounded").withMinTime(0.1f));
        assertThat(added.transitions()).hasSize(8);
        assertThat(added.transitions().get(7)).isEqualTo(new TransitionFields("fall", "idle", "grounded", null, 0.1f,
                Float.NaN));
        assertThat(added.toJson()).endsWith("  {\n   \"from\": \"fall\",\n   \"to\": \"idle\",\n"
                + "   \"when\": \"grounded\",\n   \"minTime\": 0.1\n  }\n ]\n}\n");

        AsmDocument edited = added.withTransition(7, added.transitions().get(7).withPriority(3).withExitTime(0.9f)
                .withWhen(""));
        assertThat(edited.transitions().get(7)).isEqualTo(new TransitionFields("fall", "idle", null, 3, 0.1f, 0.9f));

        AsmDocument moved = doc.withMovedTransition(0, 6);
        assertThat(moved.transitions().get(6).to()).isEqualTo("hit");
        assertThat(moved.transitions().get(0).to()).isEqualTo("run");
        assertThat(doc.withoutTransition(0).transitions()).hasSize(6);
    }

    @Test
    void parametersAreAddedRetypedAndRemoved() throws IOException {
        AsmDocument doc = AsmDocument.load(frog());

        AsmDocument edited = doc.withNewParameter("dash", "trigger").withParameterType("velY", "int")
                .withoutParameter("grounded");

        assertThat(edited.parameters()).containsExactly(java.util.Map.entry("speedX", "float"),
                java.util.Map.entry("velY", "int"), java.util.Map.entry("hit", "trigger"),
                java.util.Map.entry("dash", "trigger"));
        assertThatThrownBy(() -> doc.withNewParameter("hit", "bool")).hasMessageContaining("already");
    }

    @Test
    void aMissingParametersObjectIsCreatedBeforeInitial() throws IOException {
        AsmDocument doc = AsmDocument.parse("{\n \"version\": 1,\n \"clipSet\": \"anim.a\",\n \"initial\": \"s\",\n"
                + " \"states\": {\n  \"s\": {\n   \"clip\": \"a\"\n  }\n }\n}\n", "a.asm.json");

        assertThat(doc.withNewParameter("go", "bool").toJson()).startsWith("{\n \"version\": 1,\n"
                + " \"clipSet\": \"anim.a\",\n \"parameters\": {\n  \"go\": \"bool\"\n },\n \"initial\": \"s\"");
    }

    @Test
    void newAnimationHasAStatePerClip() {
        AsmDocument doc = AsmDocument.create("anim.hero", List.of("idle", "run"), "hero.asm.json");

        assertThat(doc.toJson()).isEqualTo("{\n \"version\": 1,\n \"clipSet\": \"anim.hero\",\n \"parameters\": {},\n"
                + " \"initial\": \"idle\",\n \"states\": {\n  \"idle\": {\n   \"clip\": \"idle\"\n  },\n"
                + "  \"run\": {\n   \"clip\": \"run\"\n  }\n },\n \"transitions\": []\n}\n");
        assertThat(doc.withNewParameter("speedX", "float").toJson()).contains(" \"parameters\": {\n"
                + "  \"speedX\": \"float\"\n },\n");
        assertThatThrownBy(() -> AsmDocument.create("anim.x", List.of(), "x.asm.json")).hasMessageContaining("no clips");
    }
}
