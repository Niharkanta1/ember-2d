package dev.ember2d.editor.animation;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import dev.ember2d.animation.AnimationException;
import dev.ember2d.animation.AnimationLibrary;
import dev.ember2d.animation.AnimationStateMachine;
import dev.ember2d.animation.AnimationSystem;
import dev.ember2d.animation.Animator;
import dev.ember2d.animation.AsmLibrary;
import dev.ember2d.animation.AsmSystem;
import dev.ember2d.assets.internal.AssetManifest;
import dev.ember2d.assets.internal.GdxAssets;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.editor.animation.AsmDocument.TransitionFields;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.render.Sprite;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Animation tab against the runtime (F-058): validation messages equal the game's loader's, and the simulator
 * steps the frog's state machine and plain clips exactly as a game world with the engine's own asset loader and event
 * bus does. Headless: textures load with a do-nothing GL.
 */
class AnimationRuntimeTest {

    private static final String FROG_ENTRIES = """
            {"id": "tex.frog_idle", "path": "gfx/frog/idle.png", "type": "texture", "group": "anim"},
            {"id": "tex.frog_run", "path": "gfx/frog/run.png", "type": "texture", "group": "anim"},
            {"id": "tex.frog_jump", "path": "gfx/frog/jump.png", "type": "texture", "group": "anim"},
            {"id": "tex.frog_fall", "path": "gfx/frog/fall.png", "type": "texture", "group": "anim"},
            {"id": "tex.frog_hit", "path": "gfx/frog/hit.png", "type": "texture", "group": "anim"},
            {"id": "anim.frog", "path": "anim/frog.clips.json", "type": "clips", "group": "anim"},
            {"id": "asm.frog", "path": "anim/frog.asm.json", "type": "asm", "group": "anim"}
            """;
    private static final String FIXTURE_ENTRIES = """
            {"id": "tex.strip", "path": "anim/strip.png", "type": "texture", "group": "anim"},
            {"id": "tex.grid", "path": "anim/grid.png", "type": "texture", "group": "anim"},
            {"id": "tex.hero", "path": "anim/hero.png", "type": "texture", "group": "anim"},
            {"id": "atlas.test", "path": "anim/test.atlas", "type": "atlas", "group": "anim"},
            {"id": "ase.array", "path": "anim/hero-array.json", "type": "json", "group": "anim"},
            {"id": "ase.hash", "path": "anim/hero-hash.json", "type": "json", "group": "anim"},
            {"id": "anim.good", "path": "anim/good.clips.json", "type": "clips", "group": "anim"},
            {"id": "anim.bad", "path": "anim/bad.clips.json", "type": "clips", "group": "anim"}
            """;

    @TempDir
    Path temp;

    private final List<AutoCloseable> cleanup = new ArrayList<>();

    @BeforeEach
    void setUp() {
        AnimationTestSupport.installGdx();
    }

    @AfterEach
    void tearDown() throws Exception {
        for (AutoCloseable c : cleanup) {
            c.close();
        }
        AnimationTestSupport.clearGdx();
    }

    private AnimationAssets editorAssets(Path assetsDir, String entries) throws IOException {
        GameManifest manifest = AnimationTestSupport.manifest(assetsDir, temp, entries);
        AnimationAssets assets = new AnimationAssets(manifest);
        cleanup.add(assets::dispose);
        return assets;
    }

    /** The engine's own loader, as a game has it. */
    private GdxAssets gameAssets(Path assetsDir, String entries) {
        GdxAssets assets = new GdxAssets(AssetManifest.parse("{ \"version\": 1, \"assets\": [" + entries + "] }",
                "manifest.json"), path -> Gdx.files.absolute(assetsDir.resolve(path).toString()));
        assets.loadGroup("anim").finish();
        cleanup.add(assets::dispose);
        return assets;
    }

    private AnimationAssets frogAssets() throws IOException {
        Path dir = AnimationTestSupport.platformerAssets();
        AnimationAssets assets = editorAssets(dir, FROG_ENTRIES);
        Path clips = dir.resolve("anim/frog.clips.json");
        Path asm = dir.resolve("anim/frog.asm.json");
        assets.put(assets.idFor(clips), clips, ClipsDocument.load(clips));
        assets.put(assets.idFor(asm), asm, AsmDocument.load(asm));
        return assets;
    }

    // ------------------------------------------------------------------ validation

    @Test
    void theValidatorGivesTheGamesMessagesForABrokenClipSet() throws IOException {
        Path dir = AnimationTestSupport.fixtures();
        AnimationAssets assets = editorAssets(dir, FIXTURE_ENTRIES);
        GdxAssets game = gameAssets(dir, FIXTURE_ENTRIES);

        List<AnimationValidator.Problem> problems = new AnimationValidator(assets).clips("anim.bad");

        List<String> expected = new ArrayList<>();
        try {
            new AnimationLibrary(game).clipSet("anim.bad");
        } catch (AnimationException e) {
            expected.addAll(e.problems());
        }
        assertThat(expected).hasSizeGreaterThan(10);
        assertThat(problems).extracting(AnimationValidator.Problem::message).containsExactlyElementsOf(expected);
        assertThat(problems).extracting(AnimationValidator.Problem::path)
                .contains("version", "speed", "clips.none", "clips.range.frames", "clips.event.events.7");
        assertThat(new AnimationValidator(assets).clips("anim.good")).isEmpty();
    }

    @Test
    void unsavedEditsAreWhatIsValidated() throws IOException {
        AnimationAssets assets = frogAssets();
        AnimationValidator validator = new AnimationValidator(assets);
        assertThat(validator.asm("asm.frog")).isEmpty();
        Path asm = AnimationTestSupport.platformerAssets().resolve("anim/frog.asm.json");
        AsmDocument doc = AsmDocument.load(asm);

        AsmDocument typo = doc.withTransition(1, doc.transitions().get(1).withWhen("groundd && speedX > 0.5"))
                .withState("jump", doc.state("jump").withClip("leap"));
        assets.put("asm.frog", asm, typo);

        assertThat(validator.asm("asm.frog")).containsExactly(
                new AnimationValidator.Problem("states.jump.clip", "anim/frog.asm.json: states.jump.clip: unknown clip "
                        + "\"leap\" in clip set \"anim.frog\" [idle, run, jump, fall, hit]"),
                new AnimationValidator.Problem("transitions[1].when",
                        "anim/frog.asm.json: transitions[1].when: unknown parameter \"groundd\""));
        assertThat(AnimationValidator.covers("transitions[1].when", "transitions[1]")).isTrue();
        assertThat(AnimationValidator.covers("states.jumper.clip", "states.jump")).isFalse();
    }

    @Test
    void aBrokenClipSetIsReportedThroughItsStateMachine() throws IOException {
        AnimationAssets assets = frogAssets();
        Path clips = AnimationTestSupport.platformerAssets().resolve("anim/frog.clips.json");
        ClipsDocument doc = ClipsDocument.load(clips);

        assets.put("anim.frog", clips, doc.withClip("run", doc.clip("run").withFrames(0, 99)));

        AnimationValidator validator = new AnimationValidator(assets);
        assertThat(validator.clips("anim.frog")).extracting(AnimationValidator.Problem::message).containsExactly(
                "anim/frog.clips.json: clips.run.frames: [0, 99] is out of range (the sheet has frames 0-11)");
        assertThat(validator.asm("asm.frog")).singleElement().extracting(AnimationValidator.Problem::path)
                .isEqualTo("clipSet");
    }

    @Test
    void assetsServeEditsBumpTheGenerationAndLoadTexturesOnce() throws IOException {
        AnimationAssets assets = frogAssets();
        int before = assets.generation();
        Path clips = AnimationTestSupport.platformerAssets().resolve("anim/frog.clips.json");
        ClipsDocument doc = ClipsDocument.load(clips);

        assets.put("anim.frog", clips, doc.withDefaultFrameDuration(0.2f));

        assertThat(assets.generation()).isGreaterThan(before);
        assertThat(assets.get("anim.frog", com.badlogic.gdx.utils.JsonValue.class).get("defaults")
                .getFloat("frameDuration")).isEqualTo(0.2f);
        Texture t = assets.get("tex.frog_run", Texture.class);
        assertThat(assets.get("tex.frog_run", Texture.class)).isSameAs(t);
        assertThat(t.getWidth()).isEqualTo(32 * 12);
        assertThat(assets.path("anim.frog")).isEqualTo("anim/frog.clips.json");
        assertThat(assets.idFor(clips)).isEqualTo("anim.frog");
        assertThat(assets.idFor(clips.resolveSibling("hero.asm.json"))).isEqualTo("asm.hero");
        assertThat(assets.contains("tex.frog_run")).isTrue();
        assertThat(assets.contains("tex.nope")).isFalse();
        assets.reloadFiles();
        assertThat(assets.get("tex.frog_run", Texture.class)).isNotSameAs(t);
    }

    // ------------------------------------------------------------------ simulation

    /** What one step shows: state, last change, clip, frame and the frame's x in its texture. */
    private record Snapshot(String state, String last, String clip, int frame, int regionX, float speed) {
    }

    /** The same parameter script for the simulator and a game world: idle, run, hit and back, jump, fall, land. */
    private static void script(int step, Consumer<String[]> set) {
        switch (step) {
            case 0 -> set.accept(new String[] {"bool", "grounded", "1"});
            case 2 -> set.accept(new String[] {"float", "speedX", "1"});
            case 40 -> set.accept(new String[] {"float", "speedX", "0"});
            case 41 -> set.accept(new String[] {"trigger", "hit", "1"});
            case 90 -> set.accept(new String[] {"float", "velY", "3"});
            case 91 -> set.accept(new String[] {"bool", "grounded", "0"});
            case 110 -> set.accept(new String[] {"float", "velY", "-2"});
            case 130 -> set.accept(new String[] {"bool", "grounded", "1"});
            case 131 -> set.accept(new String[] {"float", "speedX", "2"});
            default -> {
            }
        }
    }

    private static final int STEPS = 170;

    @Test
    void theSimulatorRunsTheFrogAsAGameWorldDoes() throws IOException {
        AsmSimulator sim = AsmSimulator.machine(frogAssets(), "asm.frog");
        List<Snapshot> simulated = new ArrayList<>();
        for (int i = 0; i < STEPS; i++) {
            script(i, p -> assertThat(sim.set(p[1], p[0], Float.parseFloat(p[2]))).isNull());
            sim.stepOnce();
            assertThat(sim.error()).isNull();
            simulated.add(new Snapshot(sim.state(), sim.lastTransition(), sim.clipName(), sim.frame(),
                    sim.region().getRegionX(), sim.speed()));
        }

        // A game world: the engine's asset loader and event bus, the same systems in the same order.
        GdxAssets game = gameAssets(AnimationTestSupport.platformerAssets(), FROG_ENTRIES);
        World world = new World(false);
        DefaultEventBus events = new DefaultEventBus(false);
        AnimationLibrary clips = new AnimationLibrary(game);
        world.addSystem(new AsmSystem(world, new AsmLibrary(game, clips), events));
        world.addSystem(new AnimationSystem(world, clips, events));
        int e = world.create();
        world.add(e, new Transform());
        Sprite sprite = world.add(e, new Sprite());
        Animator animator = world.add(e, new Animator());
        AnimationStateMachine m = world.add(e, new AnimationStateMachine());
        m.definition = "asm.frog";
        SimClock time = new SimClock();
        List<Snapshot> played = new ArrayList<>();
        for (int i = 0; i < STEPS; i++) {
            script(i, p -> {
                switch (p[0]) {
                    case "bool" -> m.setBool(p[1], !p[2].equals("0"));
                    case "trigger" -> m.trigger(p[1]);
                    default -> m.setFloat(p[1], Float.parseFloat(p[2]));
                }
            });
            world.runPhase(Phase.UPDATE, time);
            events.flush();
            TextureRegion r = sprite.region;
            played.add(new Snapshot(m.currentState(), m.lastTransition(), animator.clip, animator.frame(),
                    r.getRegionX(), animator.speed));
        }

        assertThat(simulated).containsExactlyElementsOf(played);
        assertThat(simulated).extracting(Snapshot::last).contains("(start) -> idle (initial)",
                "idle -> run (transitions[1])", "run -> idle (transitions[2])", "idle -> hit (transitions[0])",
                "hit -> idle (finished)", "idle -> jump (transitions[3])", "jump -> fall (transitions[4])",
                "fall -> idle (transitions[6])");
        Snapshot running = simulated.get(10);
        assertThat(running.state()).isEqualTo("run");
        assertThat(running.speed()).isEqualTo(0.125f);
        assertThat(simulated.get(STEPS - 1).speed()).as("speed 0.125 x speedX 2").isEqualTo(0.25f);
        assertThat(sim.log()).anyMatch(l -> l.endsWith("hit -> idle (finished)"))
                .anyMatch(l -> l.contains("event \"step\" (run frame 2)"));
    }

    @Test
    void editsReachTheRunningMachineAndAnInvalidEditKeepsTheLastValidOne() throws IOException {
        AnimationAssets assets = frogAssets();
        AsmSimulator sim = AsmSimulator.machine(assets, "asm.frog");
        sim.set("grounded", "bool", 1f);
        sim.step(0.1f);
        assertThat(sim.state()).isEqualTo("idle");
        Path asm = AnimationTestSupport.platformerAssets().resolve("anim/frog.asm.json");
        AsmDocument doc = AsmDocument.load(asm);

        // a new transition, as added in the table: picked up on the next step, parameters kept
        assets.put("asm.frog", asm, doc.withNewTransition(TransitionFields.of("idle", "fall", "grounded")));
        sim.stepOnce();
        assertThat(sim.error()).isNull();
        assertThat(sim.lastTransition()).isEqualTo("idle -> fall (transitions[7])");
        assertThat(sim.state()).isEqualTo("fall");

        // an invalid edit: the game keeps the last valid definition (with transitions[7]), and so does the simulator
        assets.put("asm.frog", asm, doc.withState("idle", doc.state("idle").withClip("nope")));
        sim.stepOnce();
        assertThat(sim.error()).isNull();
        assertThat(sim.lastTransition()).isEqualTo("fall -> idle (transitions[6])");
        sim.stepOnce();
        assertThat(sim.lastTransition()).isEqualTo("idle -> fall (transitions[7])");

        sim.restart();
        assertThat(sim.log()).isEmpty();
        sim.set("grounded", "bool", 1f);
        sim.stepOnce();
        assertThat(sim.lastTransition()).as("restarted with the last valid definition")
                .isEqualTo("idle -> fall (transitions[7])");
        assertThat(sim.log()).as("two changes in one update").containsExactly("  0.02s  (start) -> idle",
                "  0.02s  idle -> fall (transitions[7])");
        assertThat(sim.set("nope", "bool", 1f)).contains("has no parameter \"nope\"");
    }

    @Test
    void aMachineThatWasNeverValidSaysWhy() throws IOException {
        AnimationAssets assets = frogAssets();
        Path asm = AnimationTestSupport.platformerAssets().resolve("anim/frog.asm.json");
        AsmDocument doc = AsmDocument.load(asm);
        assets.put("asm.frog", asm, doc.withInitial("nowhere"));

        AsmSimulator sim = AsmSimulator.machine(assets, "asm.frog");
        sim.stepOnce();

        assertThat(sim.error()).contains("initial: unknown state \"nowhere\"");
        assertThat(sim.state()).isNull();
    }

    @Test
    void clipsPlayFrameForFrameAsTheGameDoes() throws IOException {
        Path dir = AnimationTestSupport.fixtures();
        AnimationAssets assets = editorAssets(dir, FIXTURE_ENTRIES);
        GdxAssets game = gameAssets(dir, FIXTURE_ENTRIES);
        for (String clip : List.of("strip", "grid2", "atlasRun", "aseRun", "aseBounce", "aseHit")) {
            AsmSimulator sim = AsmSimulator.clip(assets, "anim.good", clip);
            World world = new World(false);
            DefaultEventBus events = new DefaultEventBus(false);
            world.addSystem(new AnimationSystem(world, new AnimationLibrary(game), events));
            int e = world.create();
            Sprite sprite = world.add(e, new Sprite());
            Animator a = world.add(e, new Animator());
            a.clipSet = "anim.good";
            a.play(clip);
            SimClock time = new SimClock();
            List<String> expected = new ArrayList<>();
            List<String> actual = new ArrayList<>();
            for (int i = 0; i < 120; i++) {
                world.runPhase(Phase.UPDATE, time);
                events.flush();
                expected.add(a.frame() + "@" + sprite.region.getRegionX() + "," + sprite.region.getRegionY()
                        + (a.isFinished() ? " finished" : ""));
                sim.stepOnce();
                actual.add(sim.frame() + "@" + sim.region().getRegionX() + "," + sim.region().getRegionY()
                        + (sim.finished() ? " finished" : ""));
            }
            assertThat(actual).as(clip).containsExactlyElementsOf(expected);
            assertThat(actual.stream().distinct().count()).as(clip + " shows several frames").isGreaterThan(1);
        }
    }

    @Test
    void stepsAreWholeSixtieths() throws IOException {
        AsmSimulator sim = AsmSimulator.machine(frogAssets(), "asm.frog");

        sim.step(0.5f / 60f);
        assertThat(sim.elapsed()).isZero();
        sim.step(0.5f / 60f);
        assertThat(sim.elapsed()).isCloseTo(1 / 60.0, org.assertj.core.api.Assertions.within(1e-6));
        sim.step(10f);
        assertThat(sim.elapsed()).as("at most one second per call").isCloseTo(61 / 60.0,
                org.assertj.core.api.Assertions.within(1e-5));
    }
}
