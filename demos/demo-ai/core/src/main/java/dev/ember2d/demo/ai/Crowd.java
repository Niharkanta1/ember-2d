package dev.ember2d.demo.ai;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.assets.Assets;
import dev.ember2d.collision.Collision;
import dev.ember2d.collision.CollisionSystem;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Time;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.input.Input;
import dev.ember2d.kit.ai.AiLibrary;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.HearingSense;
import dev.ember2d.kit.ai.Noise;
import dev.ember2d.kit.ai.ThinkSystem;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import dev.ember2d.kit.ai.tree.BehaviourSystem;
import dev.ember2d.kit.ai.tree.TreeLibrary;
import dev.ember2d.kit.ai.utility.OptionLibrary;
import dev.ember2d.kit.ai.utility.UtilitySystem;
import dev.ember2d.kit.topdown.TopDownSystem;
import dev.ember2d.kit.topdown.ai.AiSystem;
import dev.ember2d.kit.topdown.ai.PathPlanner;
import dev.ember2d.kit.topdown.tactics.CoverPoints;
import dev.ember2d.kit.topdown.tactics.Tactics;
import dev.ember2d.kit.topdown.tactics.TopDownActions;
import dev.ember2d.kit.topdown.tactics.TopDownMover;
import java.util.Objects;

/**
 * The AI crowd (F-038, I-1080), without drawing: many thinking agents with behaviour trees, for measuring. Each agent
 * has the crowd option set ({@code ai/crowd.options}: wander around its home, rest, scatter from a bang it hears) and
 * runs its trees through the top-down mover; steering seeks straight to points (no paths), so the cost measured is
 * the AI's. A bang every few seconds somewhere in the room sends the agents who hear it running.
 */
final class Crowd implements Disposable {

    static final String[] LOOKS = {"robin", "eve", "cora", "dan", "gus", "ada", "ben", "finn", "soldier"};
    /** Seconds between bangs. */
    static final float BANG_SECONDS = 3f;

    final World world;
    final ThinkSystem think;
    final UtilitySystem utility;
    private final EventBus events;
    private final PrefabLibrary prefabs;
    private final TileGrid grid;
    private final AiLibrary layouts;
    private final HearingSense hearing;
    private final RandomXS128 random = new RandomXS128(1080);
    private final Noise bang = new Noise();
    private final IntArray agents = new IntArray();
    private float bangIn = BANG_SECONDS;

    Crowd(World world, Assets assets, PrefabLibrary prefabs, EventBus events, Time time, TileGrid grid, Input input) {
        this.world = Objects.requireNonNull(world, "world");
        this.events = Objects.requireNonNull(events, "events");
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.grid = Objects.requireNonNull(grid, "grid");
        Collision collision = new Collision(world, events);
        collision.addTileGrid(grid, 0);
        Tactics tactics = new Tactics(new CoverPoints(grid, null));
        tactics.paths = new PathPlanner(grid);
        ActionRegistry actions = new ActionRegistry();
        TopDownActions.register(actions, tactics);
        layouts = new AiLibrary(assets);
        think = new ThinkSystem(world, layouts, time, events);
        hearing = new HearingSense(world, events);
        think.addSense(hearing);
        utility = new UtilitySystem(world, new OptionLibrary(assets, actions, layouts), events);
        think.addThinker(utility);
        BehaviourSystem behaviours = new BehaviourSystem(world, new TreeLibrary(assets, actions), layouts, time,
                events);
        behaviours.setMover(new TopDownMover(world));
        world.addSystem(think);
        world.addSystem(utility);
        world.addSystem(behaviours);
        world.addSystem(new AiSystem(world, null));   // straight seeking: the AI is what is measured
        world.addSystem(new TopDownSystem(world, collision, input, events));
        world.addSystem(new CollisionSystem(world, collision));
        bang.kind = "bang";
        bang.loudness = 0.6f;
    }

    int size() {
        return agents.size;
    }

    /** Adds or removes agents until there are {@code count}; new ones stand on random free cells. */
    void resize(int count) {
        while (agents.size > count) {
            world.destroy(agents.pop());
        }
        while (agents.size < count) {
            int x;
            int y;
            do {
                x = random.nextInt(grid.width());
                y = random.nextInt(grid.height());
            } while (grid.solid(x, y));
            float px = x + 0.5f;
            float py = y + 0.5f;
            int e = prefabs.spawn(world, "crowd", px, py);
            world.get(e, dev.ember2d.render.Sprite.class).regionId = "atlas.ai/" + LOOKS[agents.size % LOOKS.length];
            Blackboard board = world.get(e, Blackboard.class);
            layouts.bind(board);
            board.setPoint(board.key("place_point"), px, py);
            board.set(board.key("place_radius"), 4f);
            agents.add(e);
        }
    }

    /** Every frame: a bang now and then. Returns true when one went off. */
    boolean update(float delta) {
        if ((bangIn -= delta) > 0f) {
            return false;
        }
        bangIn = BANG_SECONDS;
        int x;
        int y;
        do {
            x = random.nextInt(grid.width());
            y = random.nextInt(grid.height());
        } while (grid.solid(x, y));
        bang.x = x + 0.5f;
        bang.y = y + 0.5f;
        events.publish(bang);
        return true;
    }

    float bangX() {
        return bang.x;
    }

    float bangY() {
        return bang.y;
    }

    @Override
    public void dispose() {
        hearing.dispose();
    }
}
