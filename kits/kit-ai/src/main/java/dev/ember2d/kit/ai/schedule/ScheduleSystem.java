package dev.ember2d.kit.ai.schedule;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector2;
import dev.ember2d.core.Log;
import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.BlackboardLayout;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.kit.ai.SlotType;
import dev.ember2d.kit.ai.Thinker;
import dev.ember2d.kit.ai.tree.AiContext;
import dev.ember2d.kit.ai.tree.Behaviour;
import dev.ember2d.kit.ai.tree.Mover;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Runs scheduled characters (F-038): agents whose {@link Brain#schedule} names a routine file. Add it twice, like the
 * utility AI: as a {@link dev.ember2d.kit.ai.Thinker} to the {@code ThinkSystem} (picks the routine and entry at the
 * think rate) and as a system to the world (every fixed step: arrivals and interrupts ending).
 *
 * <p>When an entry starts, the character walks to its place through the {@link Mover} (the blackboard gets
 * {@code place_point} and {@code place_radius} where its layout has them); on arrival it runs the entry's tree on its
 * {@link Behaviour} (looping until the next entry) and {@link RoutineActivity} is published. A place on another map
 * sends it to this map's door and out ({@link ResidentLeft}; the entity is destroyed). An interrupt, from the routine
 * file or {@link #interrupt}, suspends the routine until its tree ends; then the routine resumes with the entry the
 * clock says.
 */
@PublicApi
public final class ScheduleSystem extends EntitySystem implements Thinker {

    public static final String PLACE_POINT = "place_point";
    public static final String PLACE_RADIUS = "place_radius";
    private static final Log LOG = Log.get("ai");

    private final ScheduleLibrary routines;
    private final Places places;
    private final ScheduleClock day;
    private final EventBus events;
    private final AiContext context = new AiContext();
    private final RandomXS128 random = new RandomXS128(1);
    private final Vector2 point = new Vector2();
    private final Set<String> warned = new HashSet<>();
    private Mover mover;
    private Residents residents;
    private String map;

    public ScheduleSystem(World world, ScheduleLibrary routines, Places places, ScheduleClock day, EventBus events) {
        super(Phase.FIXED, world.family(Brain.class, Schedule.class, Behaviour.class));
        this.routines = Objects.requireNonNull(routines, "routines");
        this.places = Objects.requireNonNull(places, "places");
        this.day = Objects.requireNonNull(day, "day");
        this.events = Objects.requireNonNull(events, "events");
    }

    /** Walks characters to their places (the same mover as the {@code BehaviourSystem}'s). */
    public void setMover(Mover mover) {
        this.mover = mover;
    }

    /** The residents service, told when a character walks out of the map; may be null. */
    public void setResidents(Residents residents) {
        this.residents = residents;
    }

    /** The loaded map's ID: places on other maps are reached through its door. Null: every place is here. */
    public void setMap(String mapId) {
        this.map = mapId;
    }

    /** Suspends an agent's routine and runs a tree until it ends (talking to the player, fleeing a monster). */
    public void interrupt(int agent, String tree) {
        Schedule s = world().get(agent, Schedule.class);
        Behaviour b = world().get(agent, Behaviour.class);
        if (s == null || b == null) {
            return;
        }
        if (mover != null) {
            mover.stop(agent);
        }
        s.phase = Schedule.Phase.INTERRUPTED;
        s.interrupt = Objects.requireNonNull(tree, "tree");
        b.tree = tree;
        b.loop = false;
        b.restart();
    }

    /** Ends an interrupt at once; the routine resumes with the entry the clock says. */
    public void resume(int agent) {
        Schedule s = world().get(agent, Schedule.class);
        if (s != null && s.phase == Schedule.Phase.INTERRUPTED) {
            s.phase = Schedule.Phase.IDLE;
            s.interrupt = null;
            s.entry = -1;
            Behaviour b = world().get(agent, Behaviour.class);
            if (b != null) {
                b.tree = null;
            }
        }
    }

    // ---- the think rate --------------------------------------------------------------------------

    @Override
    public void think(World world, int agent, Brain brain, Blackboard board, float delta) {
        if (brain.schedule == null) {
            return;
        }
        Schedule s = world.has(agent, Schedule.class) ? world.get(agent, Schedule.class) : world.add(agent, new Schedule());
        Behaviour b = world.has(agent, Behaviour.class) ? world.get(agent, Behaviour.class)
                : world.add(agent, new Behaviour());
        RoutineSet set = routines.routine(brain.schedule);
        if (s.character == null) {
            s.character = set.character();
        }
        if (s.phase == Schedule.Phase.INTERRUPTED) {
            if (!b.isDone() && s.interrupt.equals(b.tree)) {
                return;
            }
            resume(agent);
        }
        if (s.phase != Schedule.Phase.LEAVING) {
            context.set(world, agent, board, events, random);
            for (int i = 0; i < set.interruptWhen.length; i++) {
                if (set.interruptWhen[i].test(context.withParams(set.interruptParams[i]))) {
                    interrupt(agent, set.interruptTrees[i]);
                    return;
                }
            }
        }
        int r = set.pick(day);
        if (r < 0) {
            return;
        }
        int e = set.routine(r).entryAt(day.minuteOfDay());
        if (r != s.routine || e != s.entry) {
            enter(world, agent, board, b, s, set, r, e);
        }
    }

    private void enter(World world, int agent, Blackboard board, Behaviour b, Schedule s, RoutineSet set, int r,
            int e) {
        RoutineEntry entry = set.routine(r).entry(e);
        s.routine = r;
        s.entry = e;
        s.activity = entry.activity;
        b.tree = null;
        String placeMap = places.mapOf(entry.place);
        if (placeMap == null || places.find(entry.place, point) == null) {
            if (warned.add(set.id() + "/" + entry.place)) {
                LOG.warn(set.id() + ": unknown place \"" + entry.place + "\"; " + s.character + " stays where it is");
            }
            s.phase = Schedule.Phase.IDLE;
            return;
        }
        if (map != null && !map.equals(placeMap)) {
            String door = places.door(map);
            if (door == null || mover == null) {
                leave(agent, s, placeMap);
                return;
            }
            s.phase = Schedule.Phase.LEAVING;
            s.walkPending = true;
            s.activity = entry.activity + " (" + placeMap + ")";
            return;
        }
        write(board, entry);
        if (mover == null) {
            activity(agent, b, s, entry);
            return;
        }
        s.phase = Schedule.Phase.GOING;
        s.walkPending = true;   // the old tree is aborted (and may stop the mover) before the walk starts
    }

    private void write(Blackboard board, RoutineEntry entry) {
        int key = board.key(PLACE_POINT);
        if (key != BlackboardLayout.NO_KEY && BlackboardLayout.type(key) == SlotType.POINT) {
            board.setPoint(key, point.x, point.y);
        }
        key = board.key(PLACE_RADIUS);
        if (key != BlackboardLayout.NO_KEY && BlackboardLayout.type(key) == SlotType.FLOAT) {
            board.set(key, entry.radius > 0f ? entry.radius : places.radius(entry.place));
        }
    }

    private void activity(int agent, Behaviour b, Schedule s, RoutineEntry entry) {
        s.phase = Schedule.Phase.ACTIVITY;
        if (entry.tree != null) {
            b.tree = entry.tree;
            b.loop = true;
            b.restart();
        }
        events.publish(new RoutineActivity(agent, s.character, entry.activity, entry.place, entry.anim));
    }

    private void leave(int agent, Schedule s, String toMap) {
        if (residents != null) {
            residents.left(s.character, s.routine, s.entry);
        }
        events.publish(new ResidentLeft(agent, s.character, toMap));
        world().destroy(agent);
    }

    // ---- every fixed step ------------------------------------------------------------------------

    @Override
    protected void begin() {
        routines.checkReload();
    }

    @Override
    protected void process(int agent, float delta) {
        Schedule s = world().get(agent, Schedule.class);
        if (mover == null || (s.phase != Schedule.Phase.GOING && s.phase != Schedule.Phase.LEAVING)) {
            return;
        }
        Brain brain = world().get(agent, Brain.class);
        if (brain.schedule == null) {
            return;
        }
        RoutineSet set = routines.routine(brain.schedule);
        RoutineEntry entry = set.routine(s.routine).entry(s.entry);
        if (s.walkPending) {
            if (world().get(agent, Behaviour.class).running() != null) {
                return;   // the previous tree is still bound: its abort could stop this walk
            }
            s.walkPending = false;
            String target = s.phase == Schedule.Phase.LEAVING ? places.door(map) : entry.place;
            places.find(target, point);
            mover.moveTo(agent, point.x, point.y, 1f);
            return;
        }
        if (!mover.arrived(agent)) {
            return;
        }
        mover.stop(agent);
        if (s.phase == Schedule.Phase.LEAVING) {
            leave(agent, s, places.mapOf(entry.place));
        } else {
            activity(agent, world().get(agent, Behaviour.class), s, entry);
        }
    }
}
