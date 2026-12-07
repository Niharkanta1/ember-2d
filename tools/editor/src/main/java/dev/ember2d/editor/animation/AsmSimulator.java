package dev.ember2d.editor.animation;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import dev.ember2d.animation.AnimationEvent;
import dev.ember2d.animation.AnimationException;
import dev.ember2d.animation.AnimationLibrary;
import dev.ember2d.animation.AnimationStateEntered;
import dev.ember2d.animation.AnimationStateExited;
import dev.ember2d.animation.AnimationStateMachine;
import dev.ember2d.animation.AnimationSystem;
import dev.ember2d.animation.Animator;
import dev.ember2d.animation.AsmLibrary;
import dev.ember2d.animation.AsmSystem;
import dev.ember2d.animation.Clip;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.render.Sprite;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Runs the edited files exactly as the game does (F-058): a private {@link World} with one entity carrying
 * {@link Transform}, {@link Sprite}, {@link Animator} and (for a state machine) {@link AnimationStateMachine}, updated by
 * the runtime's own {@link AsmSystem} and {@link AnimationSystem} in the game's order, in fixed 1/60 s steps. The
 * libraries read {@link AnimationAssets}, so an edit is picked up as a hot reload is in the game: the running machine
 * keeps its state and parameters, and a definition that became invalid keeps running its last valid version.
 */
public final class AsmSimulator {

    static final int LOG_LIMIT = 200;

    private final AnimationAssets assets;
    private final String asmId;
    private final String clipSetId;
    private final String clipName;
    private final AnimationLibrary clips;
    private final World world = new World(false);
    private final SimClock clock = new SimClock();
    private final SimEvents events = new SimEvents();
    private final List<String> log = new ArrayList<>();
    private int entity = -1;
    private float pending;
    private String error;

    private AsmSimulator(AnimationAssets assets, String asmId, String clipSetId, String clipName) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.asmId = asmId;
        this.clipSetId = clipSetId;
        this.clipName = clipName;
        clips = new AnimationLibrary(assets);
        if (asmId != null) {
            world.addSystem(new AsmSystem(world, new AsmLibrary(assets, clips), events));
        }
        world.addSystem(new AnimationSystem(world, clips, events));
        restart();
    }

    /** Runs a state machine (manifest ID). */
    public static AsmSimulator machine(AnimationAssets assets, String asmId) {
        return new AsmSimulator(assets, Objects.requireNonNull(asmId, "asmId"), null, null);
    }

    /** Plays one clip of a clip set on its own animator. */
    public static AsmSimulator clip(AnimationAssets assets, String clipSetId, String clip) {
        return new AsmSimulator(assets, null, Objects.requireNonNull(clipSetId, "clipSetId"),
                Objects.requireNonNull(clip, "clip"));
    }

    /** Starts again: a new entity, from {@code initial} (or the clip's first frame), parameters cleared. */
    public void restart() {
        if (entity >= 0) {
            world.destroy(entity);
        }
        entity = world.create();
        world.add(entity, new Transform());
        world.add(entity, new Sprite());
        Animator a = world.add(entity, new Animator());
        if (asmId != null) {
            world.add(entity, new AnimationStateMachine()).definition = asmId;
        } else {
            a.clipSet = clipSetId;
            a.play(clipName);
        }
        clock.reset();
        pending = 0f;
        log.clear();
        error = null;
        events.drain();
    }

    /** Advances by {@code seconds} of game time, in whole 1/60 s steps (the remainder waits for the next call). */
    public void step(float seconds) {
        pending += Math.max(0f, seconds);
        int steps = 0;
        while (pending >= SimClock.STEP - 1e-6f && steps < 60) {
            pending -= SimClock.STEP;
            stepOnce();
            steps++;
        }
        if (pending < 0f) {
            pending = 0f;
        }
    }

    /** Exactly one 1/60 s update. */
    public void stepOnce() {
        clock.tick();
        try {
            world.runPhase(Phase.UPDATE, clock);
            error = null;
        } catch (AnimationException e) {
            error = String.join("; ", e.problems());
        } catch (RuntimeException e) {
            error = String.valueOf(e.getMessage());
        }
        List<Object> drained = events.drain();
        int lastEntered = -1;
        for (int i = 0; i < drained.size(); i++) {
            if (drained.get(i) instanceof AnimationStateEntered) {
                lastEntered = i;
            }
        }
        String exited = null;
        String time = String.format(Locale.ROOT, "%6.2fs  ", clock.elapsed());
        for (int i = 0; i < drained.size(); i++) {
            Object e = drained.get(i);
            if (e instanceof AnimationStateExited ex) {
                exited = ex.state();
            } else if (e instanceof AnimationStateEntered entered) {
                // the machine keeps only the last change's reason; an earlier one in the same update has none
                String why = i == lastEntered && machine() != null ? machine().lastTransition() : null;
                add(time + (why != null ? why : (exited == null ? "(start)" : exited) + " -> " + entered.state()));
                exited = null;
            } else if (e instanceof AnimationEvent ev) {
                add(time + "event \"" + ev.name() + "\" (" + ev.clip() + " frame " + animator().frame() + ")");
            }
        }
    }

    private void add(String line) {
        log.add(line);
        if (log.size() > LOG_LIMIT) {
            log.remove(0);
        }
    }

    private Animator animator() {
        return world.get(entity, Animator.class);
    }

    private AnimationStateMachine machine() {
        return asmId == null ? null : world.get(entity, AnimationStateMachine.class);
    }

    // ------------------------------------------------------------------ parameters

    /**
     * Sets a parameter by its type in the file ({@code bool}, {@code float}, {@code int}); returns null, or why the
     * runtime refused it (an unknown parameter or another type).
     */
    public String set(String param, String type, float value) {
        AnimationStateMachine m = machine();
        if (m == null) {
            return "no state machine";
        }
        try {
            switch (type) {
                case "bool" -> m.setBool(param, value != 0f);
                case "int" -> m.setInt(param, Math.round(value));
                case "trigger" -> {
                    if (value != 0f) {
                        m.trigger(param);
                    }
                }
                default -> m.setFloat(param, value);
            }
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    public String trigger(String param) {
        return set(param, "trigger", 1f);
    }

    /** A parameter's value as the runtime holds it (0 when unknown). */
    public float value(String param, String type) {
        AnimationStateMachine m = machine();
        if (m == null) {
            return 0f;
        }
        try {
            return switch (type) {
                case "bool" -> m.getBool(param) ? 1f : 0f;
                case "int" -> m.getInt(param);
                case "float" -> m.getFloat(param);
                default -> 0f;
            };
        } catch (IllegalArgumentException e) {
            return 0f;
        }
    }

    /** The bound definition's parameter names and types (empty before the first update). */
    public Map<String, String> parameterTypes() {
        AnimationStateMachine m = machine();
        return m == null ? Map.of() : m.parameterTypes();
    }

    // ------------------------------------------------------------------ what the game would show

    /** The current state, or null (before the first update, or for a clip). */
    public String state() {
        AnimationStateMachine m = machine();
        return m == null ? null : m.currentState();
    }

    public float timeInState() {
        AnimationStateMachine m = machine();
        return m == null ? 0f : m.timeInState();
    }

    /** The last change as {@code from -> to (reason)}, or null. */
    public String lastTransition() {
        AnimationStateMachine m = machine();
        return m == null ? null : m.lastTransition();
    }

    /** The clip the animator plays, or null. */
    public String clipName() {
        return animator().clip;
    }

    public int frame() {
        return animator().frame();
    }

    public float clipTime() {
        return animator().time();
    }

    public float speed() {
        return animator().speed;
    }

    public boolean finished() {
        return animator().isFinished();
    }

    /** The region the game would draw this frame, or null before the first update. */
    public TextureRegion region() {
        return world.get(entity, Sprite.class).region;
    }

    /** The clip being played as the runtime built it, or null. */
    public Clip clip() {
        Animator a = animator();
        if (a.clipSet == null || a.clip == null) {
            return null;
        }
        try {
            return clips.clipSet(a.clipSet).clip(a.clip);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Game seconds simulated since the start. */
    public double elapsed() {
        return clock.elapsed();
    }

    /** State changes and frame events, oldest first (at most {@value #LOG_LIMIT}). */
    public List<String> log() {
        return List.copyOf(log);
    }

    /** Why the last update failed (no valid definition yet), or null while running. */
    public String error() {
        return error;
    }

    public AnimationAssets assets() {
        return assets;
    }
}
