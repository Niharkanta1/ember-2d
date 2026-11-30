package dev.ember2d.kit.ai.tree;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.animation.AnimationStateMachine;
import dev.ember2d.animation.Animator;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.BlackboardLayout;
import dev.ember2d.kit.ai.Sight;
import dev.ember2d.kit.ai.SlotType;
import java.util.List;

/**
 * The built-in leaves (F-038):
 * <ul>
 *   <li>{@code wait} {@code seconds}: running until that much tree time has passed;</li>
 *   <li>{@code set} {@code slot} to {@code value} (float, int, bool), to {@code x, y} (point), or for an entity slot
 *       to the entity in slot {@code from} (without {@code from}: none);</li>
 *   <li>{@code move_to} a {@code target} slot (point or entity; an entity is followed) or {@code x, y}, at
 *       {@code speed} (default 1), through the system's {@link Mover}: success on arrival, failure without a mover or
 *       target;</li>
 *   <li>{@code wander} around the point in slot {@code around} (default {@code place_point}) within {@code radius}
 *       (or the float slot {@code place_radius}; default 2): walks to a random point there at {@code speed} (default
 *       0.6), then pauses 1 to {@code pause} seconds (default 3); succeeds after the pause;</li>
 *   <li>{@code face} a {@code target} slot (point or entity): turns {@link Sight#facing};</li>
 *   <li>{@code emit} {@code name}: queues an {@link AiSignal};</li>
 *   <li>{@code say} {@code text} for {@code seconds} (default 2): queues a {@link Say};</li>
 *   <li>{@code play} a {@code clip} (on the {@link Animator}), or a {@code trigger}, or {@code param} to
 *       {@code value} (on the {@link AnimationStateMachine});</li>
 *   <li>condition {@code check} a {@code slot}: {@code above} or {@code below} a number (float, int), {@code is}
 *       true or false (bool; for an entity, whether it is set), or {@code equals} a number.</li>
 * </ul>
 */
final class BuiltIns {

    private BuiltIns() {
    }

    static void register(ActionRegistry r) {
        r.action("wait", Wait::new);
        r.action("set", SetSlot::new);
        r.action("move_to", MoveTo::new);
        r.action("wander", Wander::new);
        r.action("face", Face::new);
        r.action("emit", Emit::new);
        r.action("say", SayAction::new);
        r.action("play", Play::new);
        r.condition("check", Check::new);
    }

    static void require(Params p, String name, boolean string, List<String> problems) {
        if (string ? !p.hasString(name) : !p.hasNumber(name)) {
            problems.add("needs a " + (string ? "string" : "number") + " parameter \"" + name + "\"");
        }
    }

    /** Where a target slot points (point, or entity position); false if it names nothing usable. */
    static boolean target(AiContext c, int key, Vector2 out) {
        if (key == BlackboardLayout.NO_KEY) {
            return false;
        }
        Blackboard b = c.board();
        SlotType t = BlackboardLayout.type(key);
        if (t == SlotType.POINT) {
            b.getPoint(key, out);
            return true;
        }
        if (t == SlotType.ENTITY) {
            int e = b.getEntity(key);
            World w = c.world();
            if (e == World.NONE || !w.isAlive(e) || !w.has(e, Transform.class)) {
                return false;
            }
            out.set(w.get(e, Transform.class).position);
            return true;
        }
        return false;
    }

    static final class Wait implements Action {
        @Override
        public int floatSlots() {
            return 1;
        }

        @Override
        public void start(AiContext c) {
            c.setFloatState(0, 0f);
        }

        @Override
        public Status update(AiContext c, float delta) {
            float t = c.floatState(0) + delta;
            c.setFloatState(0, t);
            return t >= c.param("seconds") ? Status.SUCCESS : Status.RUNNING;
        }

        @Override
        public void validate(Params p, List<String> problems) {
            require(p, "seconds", false, problems);
        }
    }

    static final class SetSlot implements Action {
        @Override
        public Status update(AiContext c, float delta) {
            int key = c.paramKey("slot");
            if (key == BlackboardLayout.NO_KEY) {
                return Status.FAILURE;
            }
            Blackboard b = c.board();
            switch (BlackboardLayout.type(key)) {
                case FLOAT -> b.set(key, c.param("value"));
                case INT -> b.set(key, Math.round(c.param("value")));
                case BOOL -> b.set(key, c.param("value") != 0f);
                case POINT -> b.setPoint(key, c.param("x"), c.param("y"));
                case ENTITY -> {
                    int from = c.paramKey("from");
                    b.setEntity(key, from != BlackboardLayout.NO_KEY && BlackboardLayout.type(from) == SlotType.ENTITY
                            ? b.getEntity(from) : World.NONE);
                }
            }
            return Status.SUCCESS;
        }

        @Override
        public void validate(Params p, List<String> problems) {
            require(p, "slot", true, problems);
        }
    }

    static final class Wander implements Action {
        private final Vector2 point = new Vector2();

        @Override
        public int intSlots() {
            return 1;   // 0 nothing, 1 walking, 2 pausing
        }

        @Override
        public int floatSlots() {
            return 1;   // pause left
        }

        @Override
        public void start(AiContext c) {
            c.setIntState(0, 0);
            String around = c.paramString("around");
            int key = c.board().key(around != null ? around : "place_point");
            if (c.mover() == null || !target(c, key, point)) {
                return;
            }
            float radius = c.param("radius", -1f);
            if (radius < 0f) {
                int r = c.board().key("place_radius");
                radius = r != BlackboardLayout.NO_KEY && BlackboardLayout.type(r) == SlotType.FLOAT
                        && c.board().getFloat(r) > 0f ? c.board().getFloat(r) : 2f;
            }
            float angle = c.random().nextFloat() * 360f;
            float d = (float) Math.sqrt(c.random().nextFloat()) * radius;
            c.mover().moveTo(c.agent(), point.x + com.badlogic.gdx.math.MathUtils.cosDeg(angle) * d,
                    point.y + com.badlogic.gdx.math.MathUtils.sinDeg(angle) * d, c.param("speed", 0.6f));
            c.setIntState(0, 1);
            c.setFloatState(0, 1f + c.random().nextFloat() * Math.max(0f, c.param("pause", 3f) - 1f));
        }

        @Override
        public Status update(AiContext c, float delta) {
            int s = c.intState(0);
            if (s == 0) {
                return Status.FAILURE;
            }
            if (s == 1) {
                if (c.mover().arrived(c.agent())) {
                    c.mover().stop(c.agent());
                    c.setIntState(0, 2);
                }
                return Status.RUNNING;
            }
            float left = c.floatState(0) - delta;
            c.setFloatState(0, left);
            return left <= 0f ? Status.SUCCESS : Status.RUNNING;
        }

        @Override
        public void abort(AiContext c) {
            if (c.intState(0) == 1 && c.mover() != null) {
                c.mover().stop(c.agent());
            }
            c.setIntState(0, 0);
        }
    }

    static final class MoveTo implements Action {
        private final Vector2 point = new Vector2();

        /** Seconds between retargets while following an entity. */
        static final float RETARGET = 0.25f;

        @Override
        public int intSlots() {
            return 1;   // 1 = moving
        }

        @Override
        public int floatSlots() {
            return 1;   // time to the next retarget
        }

        private boolean where(AiContext c) {
            if (c.paramString("target") != null) {
                return target(c, c.paramKey("target"), point);
            }
            point.set(c.param("x"), c.param("y"));
            return true;
        }

        @Override
        public void start(AiContext c) {
            c.setIntState(0, 0);
            c.setFloatState(0, RETARGET);
            if (c.mover() != null && where(c)) {
                c.mover().moveTo(c.agent(), point.x, point.y, c.param("speed", 1f));
                c.setIntState(0, 1);
            }
        }

        @Override
        public Status update(AiContext c, float delta) {
            if (c.intState(0) == 0) {
                return Status.FAILURE;
            }
            if (c.mover().arrived(c.agent())) {
                c.setIntState(0, 0);
                return Status.SUCCESS;
            }
            float left = c.floatState(0) - delta;
            if (left <= 0f && c.paramString("target") != null) {
                left = RETARGET;
                int key = c.paramKey("target");
                if (key != BlackboardLayout.NO_KEY && BlackboardLayout.type(key) == SlotType.ENTITY) {
                    if (!where(c)) {
                        c.mover().stop(c.agent());
                        c.setIntState(0, 0);
                        return Status.FAILURE;
                    }
                    c.mover().moveTo(c.agent(), point.x, point.y, c.param("speed", 1f));
                }
            }
            c.setFloatState(0, left);
            return Status.RUNNING;
        }

        @Override
        public void abort(AiContext c) {
            if (c.intState(0) != 0 && c.mover() != null) {
                c.mover().stop(c.agent());
            }
            c.setIntState(0, 0);
        }

        @Override
        public void validate(Params p, List<String> problems) {
            if (!p.hasString("target") && !(p.hasNumber("x") && p.hasNumber("y"))) {
                problems.add("needs \"target\" (a point or entity slot) or \"x\" and \"y\"");
            }
        }
    }

    static final class Face implements Action {
        private final Vector2 point = new Vector2();

        @Override
        public Status update(AiContext c, float delta) {
            World w = c.world();
            if (!w.has(c.agent(), Sight.class) || !w.has(c.agent(), Transform.class)
                    || !target(c, c.paramKey("target"), point)) {
                return Status.FAILURE;
            }
            Vector2 at = w.get(c.agent(), Transform.class).position;
            if (point.dst2(at) > 1e-8f) {
                w.get(c.agent(), Sight.class).facing.set(point).sub(at).nor();
            }
            return Status.SUCCESS;
        }

        @Override
        public void validate(Params p, List<String> problems) {
            require(p, "target", true, problems);
        }
    }

    static final class Emit implements Action {
        @Override
        public Status update(AiContext c, float delta) {
            c.events().queue(new AiSignal(c.agent(), c.paramString("name")));
            return Status.SUCCESS;
        }

        @Override
        public void validate(Params p, List<String> problems) {
            require(p, "name", true, problems);
        }
    }

    static final class SayAction implements Action {
        @Override
        public Status update(AiContext c, float delta) {
            c.events().queue(new Say(c.agent(), c.paramString("text"), c.param("seconds", 2f)));
            return Status.SUCCESS;
        }

        @Override
        public void validate(Params p, List<String> problems) {
            require(p, "text", true, problems);
        }
    }

    static final class Play implements Action {
        @Override
        public Status update(AiContext c, float delta) {
            World w = c.world();
            String clip = c.paramString("clip");
            if (clip != null) {
                if (!w.has(c.agent(), Animator.class)) {
                    return Status.FAILURE;
                }
                w.get(c.agent(), Animator.class).playIfNotPlaying(clip);
                return Status.SUCCESS;
            }
            if (!w.has(c.agent(), AnimationStateMachine.class)) {
                return Status.FAILURE;
            }
            AnimationStateMachine sm = w.get(c.agent(), AnimationStateMachine.class);
            String trigger = c.paramString("trigger");
            if (trigger != null) {
                sm.trigger(trigger);
            } else {
                sm.setFloat(c.paramString("param"), c.param("value"));
            }
            return Status.SUCCESS;
        }

        @Override
        public void validate(Params p, List<String> problems) {
            if (!p.hasString("clip") && !p.hasString("trigger") && !p.hasString("param")) {
                problems.add("needs \"clip\", \"trigger\" or \"param\"");
            }
        }
    }

    static final class Check implements Condition {
        @Override
        public boolean test(AiContext c) {
            int key = c.paramKey("slot");
            if (key == BlackboardLayout.NO_KEY) {
                return false;
            }
            Blackboard b = c.board();
            SlotType t = BlackboardLayout.type(key);
            Params p = c.params();
            if (p.hasNumber("is")) {
                boolean want = p.number("is", 1f) != 0f;
                boolean have = t == SlotType.ENTITY ? b.getEntity(key) != World.NONE : b.number(key) != 0f;
                return have == want;
            }
            float v = b.number(key);
            if (p.hasNumber("above") && !(v > p.number("above", 0f))) {
                return false;
            }
            if (p.hasNumber("below") && !(v < p.number("below", 0f))) {
                return false;
            }
            return !p.hasNumber("equals") || v == p.number("equals", 0f);
        }

        @Override
        public void validate(Params p, List<String> problems) {
            require(p, "slot", true, problems);
            if (!p.hasNumber("is") && !p.hasNumber("above") && !p.hasNumber("below") && !p.hasNumber("equals")) {
                problems.add("needs \"is\", \"above\", \"below\" or \"equals\"");
            }
        }
    }
}
