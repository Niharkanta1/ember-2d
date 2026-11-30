package dev.ember2d.demo.ai;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.collision.Collision;
import dev.ember2d.collision.CollisionSystem;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Time;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.input.Input;
import dev.ember2d.kit.ai.AiLibrary;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.DamageSense;
import dev.ember2d.kit.ai.HearingSense;
import dev.ember2d.kit.ai.Noise;
import dev.ember2d.kit.ai.SightSense;
import dev.ember2d.kit.ai.ThinkSystem;
import dev.ember2d.kit.ai.TileLineOfSight;
import dev.ember2d.kit.ai.squad.SquadSense;
import dev.ember2d.kit.ai.squad.Squads;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import dev.ember2d.kit.ai.tree.AiSignal;
import dev.ember2d.kit.ai.tree.BehaviourSystem;
import dev.ember2d.kit.ai.tree.TreeLibrary;
import dev.ember2d.kit.ai.utility.OptionLibrary;
import dev.ember2d.kit.ai.utility.UtilitySystem;
import dev.ember2d.kit.bullets.BulletPatterns;
import dev.ember2d.kit.bullets.BulletSystem;
import dev.ember2d.kit.bullets.BulletTypes;
import dev.ember2d.kit.bullets.BulletWorld;
import dev.ember2d.kit.common.Despawn;
import dev.ember2d.kit.common.Died;
import dev.ember2d.kit.common.HealthSystem;
import dev.ember2d.kit.common.Team;
import dev.ember2d.kit.topdown.TopDownSystem;
import dev.ember2d.kit.topdown.ai.AiSystem;
import dev.ember2d.kit.topdown.ai.PathPlanner;
import dev.ember2d.kit.topdown.rpg.Inventory;
import dev.ember2d.kit.topdown.rpg.ItemCatalog;
import dev.ember2d.kit.topdown.shooter.ShotEvents;
import dev.ember2d.kit.topdown.shooter.ThrowSystem;
import dev.ember2d.kit.topdown.shooter.WeaponLibrary;
import dev.ember2d.kit.topdown.shooter.WeaponSystem;
import dev.ember2d.kit.topdown.tactics.CoverPoints;
import dev.ember2d.kit.topdown.tactics.DangerSense;
import dev.ember2d.kit.topdown.tactics.FacingSense;
import dev.ember2d.kit.topdown.tactics.Tactics;
import dev.ember2d.kit.topdown.tactics.TacticalInputs;
import dev.ember2d.kit.topdown.tactics.TopDownActions;
import dev.ember2d.kit.topdown.tactics.TopDownMover;
import java.util.Objects;

/**
 * The squad room's gameplay without drawing (F-038, I-1050), shared by {@link SquadScene} and the headless scenario
 * tests: collision, movement, weapons and grenades from the kits, and the soldiers' AI, whose behaviour is all data in
 * {@code assets/ai} (the soldier option set and its trees) on top of kit-ai and the kit-topdown tactics.
 *
 * <p>The fixed-step order: squads, thinking (senses, then the utility AI), the utility clocks, behaviour trees, path
 * steering, movement, weapons, grenades, health, bullets, collision.
 */
final class SquadRoom implements Disposable {

    static final int PLAYER_TEAM = 1;
    static final String SQUAD = "room";
    /** Soldiers start with this many of each. */
    static final int MEDKITS = 1;
    static final int GRENADES = 1;

    final World world;
    final EventBus events;
    final TileGrid grid;
    final Collision collision;
    final HealthSystem health;
    final BulletWorld bulletWorld;
    final BulletSystem bullets;
    final WeaponLibrary weaponDefs;
    final ThrowSystem throwing;
    final CoverPoints cover;
    final Tactics tactics;
    final AiLibrary layouts;
    final OptionLibrary options;
    final ThinkSystem think;
    final UtilitySystem utility;
    final Squads squads;
    final BehaviourSystem behaviours;
    final ItemCatalog items;
    private final HearingSense hearing;
    private final DamageSense damage;
    private final Noise noise = new Noise();
    private final Vector2 exit = new Vector2();
    /** Soldiers that reached the exit. */
    int escaped;

    /**
     * Builds the systems into the world. {@code input} drives the player (a no-input stand-in in the tests); the exit
     * is where fleeing soldiers run to.
     */
    SquadRoom(World world, Assets assets, EventBus events, Time time, TileGrid grid, Input input, float exitX,
            float exitY) {
        this.world = Objects.requireNonNull(world, "world");
        this.events = Objects.requireNonNull(events, "events");
        this.grid = Objects.requireNonNull(grid, "grid");
        exit.set(exitX, exitY);
        collision = new Collision(world, events);
        collision.addTileGrid(grid, 0);
        PathPlanner paths = new PathPlanner(grid);

        BulletTypes types = BulletTypes.parse(assets.get("bullets", JsonValue.class), assets.path("bullets"));
        bulletWorld = new BulletWorld(2048, types);
        health = new HealthSystem(world, events);
        bullets = new BulletSystem(world, bulletWorld, new BulletPatterns(assets, types), events, health, time);
        bullets.setWallMask(1, collision);
        weaponDefs = new WeaponLibrary(assets, types);
        throwing = new ThrowSystem(world, health, events);
        throwing.setGrid(grid);
        items = ItemCatalog.parse(assets.get("items", JsonValue.class), assets.path("items"));

        cover = new CoverPoints(grid, null);
        tactics = new Tactics(cover);
        tactics.paths = paths;
        tactics.weaponDefs = weaponDefs;
        tactics.throwing = throwing;

        ActionRegistry actions = new ActionRegistry();
        TopDownActions.register(actions, tactics);
        layouts = new AiLibrary(assets);
        TreeLibrary trees = new TreeLibrary(assets, actions);
        options = new OptionLibrary(assets, actions, layouts);
        TacticalInputs.register(options, tactics, world);

        squads = new Squads(world, time);
        squads.define("attack", 2, 0f).define("grenade", 1, 6f);
        think = new ThinkSystem(world, layouts, time, events);
        hearing = new HearingSense(world, events);
        damage = new DamageSense(world, events);
        think.addSense(new FacingSense())
                .addSense(new SightSense(new TileLineOfSight(grid)))
                .addSense(hearing)
                .addSense(damage)
                .addSense(new SquadSense(squads))
                .addSense(new DangerSense(world));
        utility = new UtilitySystem(world, options, events);
        utility.setTokenGate(squads);
        think.addThinker(utility);
        behaviours = new BehaviourSystem(world, trees, layouts, time, events);
        behaviours.setMover(new TopDownMover(world));

        WeaponSystem weapons = new WeaponSystem(world, bullets, weaponDefs, events, input);
        weapons.setThrowSystem(throwing);
        tactics.weapons = weapons;

        world.addSystem(squads);
        world.addSystem(think);
        world.addSystem(utility);
        world.addSystem(behaviours);
        world.addSystem(new AiSystem(world, paths));
        world.addSystem(new TopDownSystem(world, collision, input, events));
        world.addSystem(weapons);
        world.addSystem(throwing);
        world.addSystem(health);
        world.addSystem(bullets);
        world.addSystem(new CollisionSystem(world, collision));

        events.on(ShotEvents.Fired.class, e -> {
            Team team = world.get(e.entity, Team.class);
            if (team != null && team.id == PLAYER_TEAM) {
                noise(e.x, e.y, 1f, "shot", e.entity);   // the player's shots are heard across the room
            }
        });
        events.on(ShotEvents.Exploded.class, e -> noise(e.x, e.y, 1.5f, "explosion", e.thrower));
        events.on(Died.class, e -> {
            cover.release(e.entity());
            if (world.has(e.entity(), dev.ember2d.kit.ai.Brain.class)) {
                Despawn.despawn(world, e.entity());   // a fallen soldier stops thinking at once
            }
        });
        events.on(AiSignal.class, e -> {
            if ("escaped".equals(e.name()) && world.isAlive(e.agent())) {
                escaped++;
                cover.release(e.agent());
                world.destroy(e.agent());
            }
        });
    }

    private void noise(float x, float y, float loudness, String kind, int source) {
        noise.x = x;
        noise.y = y;
        noise.loudness = loudness;
        noise.kind = kind;
        noise.source = source;
        events.publish(noise);
    }

    /** Equips a spawned soldier: its medkit and grenade, and where the exit is. */
    void soldier(int e) {
        Inventory inv = world.get(e, Inventory.class);
        inv.add(items, "medkit", MEDKITS);
        inv.add(items, "grenade", GRENADES);
        Blackboard board = world.get(e, Blackboard.class);
        layouts.bind(board);
        board.setPoint(board.key("exit_point"), exit.x, exit.y);
    }

    /** Where the exit is. */
    Vector2 exit() {
        return exit;
    }

    /** The soldier's position. */
    static Vector2 position(World world, int e) {
        return world.get(e, Transform.class).position;
    }

    @Override
    public void dispose() {
        hearing.dispose();
        damage.dispose();
    }
}
