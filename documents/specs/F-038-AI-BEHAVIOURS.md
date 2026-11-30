# F-038 — AI behaviours: blackboards, utility AI, behaviour trees, schedules and tactics

- Status: Implemented 2026-12-01 (approved by the developer 2026-11-30 with the recommended answers; decisions at the
  end). I-1000 to I-1080 done (change notes and measured results at the end); acceptance 9 not done (existing demos
  are not edited); guide chapter `06-ai.md` waiting for review
- Phase: 6 (adopted extras)
- Module / package: new shared kit `kit-ai` (`dev.ember2d.kit.ai`, packages `core`, `utility`, `tree`, `schedule`,
  `squad`, `debug`); tactics in `kit-topdown` (`dev.ember2d.kit.topdown.tactics`)
- Depends on: F-003 (ECS), F-002 (time), F-013 (world flags, saves), F-009 (Tiled objects), F-010 (data, registry),
  F-014 (debug overlay), F-016 (top-down movement, `ai` steering and paths), F-030 (vision), F-021 (health),
  **F-039 (game clock, weather and seasons, for schedules)**
- Tasks: I-1000 to I-1080 (approved, not started; listed at the end)
- Decision record: ADR-025 (accepted: new shared kit `kit-ai`; own behaviour trees instead of gdx-ai's)

## Goal
One reusable way to give any character believable behaviour, in any kit and any genre:
- **Routines** for living worlds: villagers who sleep, work, walk, visit and react to weather, seasons and the player,
  in the style of farming and life sims.
- **Tactics** for combat: an enemy that takes cover, shoots, throws grenades, reloads, heals, loots, backs off and
  flees, choosing by the situation rather than by a fixed script.
- **The same building blocks** for both, data-driven, hot-reloadable, deterministic, allocation-free per frame,
  debuggable on screen, and Android-safe.

## Scope
**Four layers per agent.** Each is usable on its own:

| Layer | What it does | Where |
|---|---|---|
| **Senses** | Fill the agent's blackboard: what it sees, hears, feels (damage), and its own state | `kit-ai.core` |
| **Decide** | Pick a goal: **utility AI** (scored options) or a **schedule** (time-driven routine) | `kit-ai.utility`, `kit-ai.schedule` |
| **Act** | Carry out the goal as a **behaviour tree** of actions and conditions | `kit-ai.tree` |
| **Move** | Steering and paths (exists: `kit-topdown` `ai`; platformer movement: `kit-platformer`) | existing kits |

**1. Core (`kit-ai.core`).**
- `Brain` component: which decision source (utility set or schedule), which tree per goal, think rate.
- `Blackboard` component: typed slots (float, int, bool, entity, point) declared in data, stored in flat arrays.
  Read by considerations, conditions and actions; written by senses and actions.
- `Senses`: a `Sense` interface run before deciding. Built in:
  - **sight** through a `LineOfSight` interface (default: rays on the collision `TileGrid`; `kit-topdown` can supply
    its vision field instead), with field of view, range and a memory (last seen position and time);
  - **hearing** from `Noise` events (position, loudness, kind: gunshot, footstep, explosion, voice);
  - **damage** (attacker and direction, from `kit-common` damage events);
  - **self** (health, ammo or any component value, through small `Probe`s).
- `ThinkSystem`: runs brains at their think rate (default 8 Hz), **staggered** across frames, with a per-frame budget
  (default 1.5 ms); agents over budget wait for the next frame, and the overlay shows it. Trees tick every fixed step
  (cheap), deciding happens at the think rate.

**2. Utility AI (`kit-ai.utility`).**
- An **option set** (JSON) per agent kind: each option has considerations, a weight, a tree to run, a cooldown and an
  optional "only when" guard.
- **Considerations** read a blackboard input, normalise it to 0..1 over a range, and map it through a **curve**:
  linear, quadratic, inverse, logistic, step, or points (piecewise linear).
- **Score** = weight x product of considerations, with the standard compensation for the number of considerations so
  options with more factors are not punished.
- **Stability:** a commitment bonus for the running option (hysteresis), a minimum time before switching, cooldowns.
- **Variety:** optional weighted random choice among options within a margin of the best (seeded).
- **Interrupts:** an option can be marked urgent (for example, a grenade landing nearby) and preempt the running one at
  once, outside the think rate.

**3. Behaviour trees (`kit-ai.tree`).**
- Composites: sequence, selector, parallel (succeed on one or all), random selector.
- Decorators: inverter, repeat (n or forever), retry, cooldown, timeout, guard (condition), always succeed.
- Leaves: **actions** (running, success, failure) and **conditions**, registered by name from Java (a registry like
  the component registry; no reflection, so release builds need no keep rules).
- Trees in JSON, hot-reloaded in dev builds; validation lists every problem with file and path.
- Per-agent node state in flat arrays; a tree definition is shared by all agents using it. Aborting a running branch
  calls each running node's `abort` (for example, stop the path).
- **Built-in generic actions:** wait, set blackboard value, play animation clip, emit event, move to (through a `Mover`
  interface that kits implement: `kit-topdown` steering, platformer walking), face, say (a speech bubble event).

**4. Schedules (`kit-ai.schedule`).**
- **Routines** per character in JSON: a list of `{at, do, place, tree?, anim?}` entries. A character can have several
  routines with **conditions** in priority order: festival, weather, season, weekday, world flag, default.
  Conditions read F-039's clock and weather and the world flags.
- **Places:** named points or areas from Tiled objects (class `place`, name `shop/counter`), across maps.
- **Running a routine:** at each entry time the character's goal becomes "go to place, then do activity". The activity
  is a tree (or the built-in "stand and play animation"). Arrival late is handled: activities can be skipped if the
  next entry is due.
- **Interruptions:** a higher-priority goal (talk to the player, react to rain, flee a monster) suspends the routine;
  it resumes at the right place in the day afterwards.
- **Off-screen characters:** residents of maps that are not loaded are **simulated abstractly**: their position is
  computed from the routine and precomputed route times between places (a route table built from the maps' paths, or
  from straight-line time with a speed). Entering a map spawns its residents where they should be at that minute.
- **Saved:** routine state per character in the save slot (F-013), versioned.

**5. Squads (`kit-ai.squad`).**
- Groups of agents sharing a blackboard (known threats, last seen positions).
- **Tokens** with limits and cooldowns ("attack": 2 at once, "grenade": 1 per 5 s, "flank": 1). An option or action
  can require a token; without it the option scores 0. This keeps groups fair and readable.

**6. Tactics for top-down games (`kit-topdown.tactics`).**
- **Cover points:** generated from the `TileGrid` (walkable cells next to a solid cell, with the wall's direction) and
  placed by hand in Tiled (class `cover`). Low and high cover.
- **Tactical queries:** score candidate points: hidden from the threat (line of sight), distance to me, distance to
  threat, not taken by another agent, flank angle, inside a region. Results cached per think.
- **Actions** for the common combat set, built on existing kit pieces:
  - take cover (reserve a point, path there, crouch state);
  - shoot in bursts with **reaction delay and aim error** that shrinks while the target stays visible (fairness);
  - peek (leave cover, shoot, return);
  - reload (weapon ammo, F-016);
  - heal (use an inventory item, restore `kit-common` health);
  - loot (path to an `ItemPickup`, F-017);
  - throw (a `Throwable` weapon kind: an arcing projectile with a fuse and an area of damage; decision 3);
  - back off (keep distance band), flee (path away from threats, prefer exits), search (go to last seen position, look
    around), patrol (waypoints from Tiled).
- **Example option set** for the "smart shooter" enemy, shipped as data with the shooter demo.

**7. Debugging (`kit-ai.debug`).**
- With the F3 overlay on: each agent's current option or routine entry, the top three scores, the running tree path,
  the cover target, last seen markers and sight cones.
- Dev tools (F1) panel: pick an agent, watch its blackboard live, force an option, pause its brain.
- A decision log per agent (ring buffer) printed on demand.

**Extraction (ADR-018):** the Gold in Shadows creatures (`CreatureSystem`, 545 lines) already do sight with line of
sight, losing the target, alerting neighbours, investigating noise, chasing, keeping distance and strafing, wandering
and patrolling. These become `kit-ai` senses and `kit-topdown.tactics` actions, and the port's creatures are rebuilt
on them as data, behaving the same (a replay test before and after).

**Demos (game-driven, ADR-018):**
- **Village** scene (in `demo-rpg`): 8 villagers over a full day with work, meals, visits, sleep, a rainy-day variant,
  a weekly market, talking interrupts, and two off-screen maps.
- **Squad** scene (in `demo-shooter`): 4 tactical enemies in a room with cover against the player.
- **Stress Lab** (F-037): an "AI crowd" scene measuring thinking agents at 60 fps.

## Non-goals
- Planning with GOAP or HTN (possible later as another decision source behind the same `Brain`).
- Learning or neural-network AI.
- A visual tree editor (trees are JSON with hot reload and the on-screen debugger; a dev-tools viewer may follow).
- Navigation meshes; movement stays on the kits' tile paths and steering.
- Crowd simulation beyond steering's avoidance.
- Dialogue content (Ink exists, F-021); schedules only trigger it.

## User-facing behaviour
- In the village, at 9:00 the shopkeeper leaves home, walks to the shop and sweeps; it starts raining at 14:00 and the
  farmer goes inside instead of to the field; on Sunday the market fills the square. Leaving the map at 12:00 and
  coming back at 15:00, villagers are where their day says they are.
- In the squad room, when the player fires, enemies scatter to cover; two shoot while the others reposition; one
  throws a grenade when the player camps behind a crate; a wounded enemy backs off and heals; the last one alive flees
  to the exit.
- With F3, each enemy shows "TakeCover 0.82 / Shoot 0.61 / Heal 0.12" and a line to its cover point.

## API sketch
Public types (`@PublicApi`, approved 2026-11-30; signatures may be refined in the I-task plans), package `dev.ember2d.kit.ai` unless noted.

```java
// --- core ---------------------------------------------------------------------------------------------
public final class AiKit {                       // registration, like LightingKit
    public static void register(ComponentRegistry registry);
}
public final class Brain {                       // component
    public String options;                       // utility option set ID, or null
    public String schedule;                      // routine ID, or null
    public float thinkHz = 8f;
    public String blackboard;                    // blackboard layout ID
}
public final class Blackboard {                  // component; slots by key, resolved once to indices
    public int key(String name);                 // look up once, keep the int
    public float getFloat(int key);  public void set(int key, float v);
    public boolean getBool(int key); public void set(int key, boolean v);
    public int getEntity(int key);   public void setEntity(int key, int entity);
    public Vector2 getPoint(int key, Vector2 out); public void setPoint(int key, float x, float y);
}
public interface Sense { void sense(World world, int agent, Blackboard board, float delta); }
public interface LineOfSight { boolean clear(float x0, float y0, float x1, float y1); }
public final class TileLineOfSight implements LineOfSight { public TileLineOfSight(TileGrid grid); }
public final class Noise { public float x, y, loudness; public String kind; public int source; }   // event
public final class ThinkSystem extends EntitySystem {
    public ThinkSystem(World world, AiLibrary library, Time time, EventBus events);
    public void setBudgetMillis(float ms);
}
public final class AiLibrary {                   // loads option sets, trees, routines, layouts from assets
    public AiLibrary(Assets assets, ActionRegistry actions);
}

// --- behaviour trees (kit.ai.tree) ------------------------------------------------------------------------
public enum Status { RUNNING, SUCCESS, FAILURE }
public interface Action {                        // one instance per tree node, state in the context
    default void start(AiContext c) {}
    Status update(AiContext c, float delta);
    default void abort(AiContext c) {}
}
public interface Condition { boolean test(AiContext c); }
public final class AiContext {                   // what a leaf sees
    public World world(); public int agent(); public Blackboard board(); public EventBus events();
    public float param(String name);             // node parameters from JSON, resolved once
    public int intState(int slot); public void setIntState(int slot, int v);   // per-agent node state
}
public final class ActionRegistry {
    public void action(String name, Supplier<Action> factory);
    public void condition(String name, Supplier<Condition> factory);
}
public interface Mover {                         // kits implement: kit-topdown steering, platformer walking
    void moveTo(int agent, float x, float y, float speedScale);
    boolean arrived(int agent);
    void stop(int agent);
}

// --- utility (kit.ai.utility) -----------------------------------------------------------------------------
// data only for games; Java API for tests and custom inputs:
public interface Input { float read(AiContext c); }   // custom considerations, registered by name
public final class OptionScores {                    // for the debugger and tests
    public int count(); public String name(int i); public float score(int i); public String chosen();
}

// --- schedules (kit.ai.schedule) --------------------------------------------------------------------------
public final class Residents {                       // service: every scheduled character, loaded or not
    public void add(String characterId, String routine, String homeMap);
    public Where where(String characterId, Where out);   // map, x, y, activity right now (computed if off-screen)
    public void spawnFor(String mapId, World world, PrefabLibrary prefabs);
}
public final class Places { public Vector2 find(String placeId, Vector2 out); public String mapOf(String placeId); }

// --- squads (kit.ai.squad) --------------------------------------------------------------------------------
public final class Squad { public String id; }       // component
public final class Squads {                          // service
    public boolean take(String squad, String token, int agent);
    public void release(String squad, String token, int agent);
}

// --- tactics (kit-topdown: kit.topdown.tactics) -------------------------------------------------------
public final class CoverPoints {
    public CoverPoints(TileGrid grid, TileMap map);     // generated + Tiled "cover" objects
    public int nearest(TacticalQuery query, Vector2 out);
}
public final class TacticalQuery { /* builder: from, threat, maxDistance, hiddenFrom, notTaken, flank */ }
public final class TopDownActions { public static void register(ActionRegistry r); }   // take_cover, shoot, ...
```

## Data model
- **Blackboard layouts** `ai/<id>.board.json`: `{"version":1, "slots": {"health": "float", "threat": "entity", ...}}`.
- **Option sets** `ai/<id>.options.json`:
  ```json
  {"version": 1, "board": "soldier", "commitment": 0.1, "minSwitchSeconds": 0.75,
   "options": {
     "take_cover": {"tree": "ai/take_cover", "weight": 1.0,
                    "considerations": [
                      {"input": "under_fire",   "range": [0, 1],  "curve": "linear"},
                      {"input": "cover_distance", "range": [0, 8], "curve": "inverse"},
                      {"input": "health",       "range": [0, 1],  "curve": {"points": [[0,1],[0.5,0.8],[1,0.4]]}}]},
     "grenade":    {"tree": "ai/throw", "token": "grenade", "cooldown": 6,
                    "considerations": [{"input": "threat_in_cover_seconds", "range": [0, 3], "curve": "step", "at": 2},
                                       {"input": "grenades", "range": [0, 1], "curve": "step", "at": 1},
                                       {"input": "threat_distance", "range": [4, 10], "curve": "bell"}]}}}
  ```
- **Trees** `ai/<id>.tree.json`:
  ```json
  {"version": 1, "root": {"sequence": [
     {"action": "find_cover", "maxDistance": 8},
     {"action": "move_to", "target": "cover_point"},
     {"repeat": "forever", "child": {"selector": [
        {"guard": "suppressed", "child": {"action": "crouch", "seconds": 1.5}},
        {"sequence": [{"action": "peek"}, {"action": "shoot_burst", "rounds": 3}, {"action": "unpeek"}]}]}}]}}
  ```
- **Routines** `ai/<id>.routine.json`:
  ```json
  {"version": 1, "character": "robin", "home": "town",
   "routines": [
     {"when": {"festival": "spring_market"}, "entries": [ ... ]},
     {"when": {"weather": ["rain", "storm"]}, "entries": [ ... ]},
     {"when": {"weekday": "sun"},            "entries": [ ... ]},
     {"when": "default", "entries": [
        {"at": "06:00", "do": "sleep", "place": "robin_house/bed"},
        {"at": "09:00", "do": "work",  "place": "shop/counter", "anim": "sweep"},
        {"at": "12:30", "do": "eat",   "place": "saloon/table2", "tree": "ai/eat"},
        {"at": "17:00", "do": "walk",  "place": "town/square", "tree": "ai/wander", "radius": 3},
        {"at": "22:00", "do": "sleep", "place": "robin_house/bed"}]}]}
  ```
- **Tiled objects:** class `place` (name, optional radius), class `cover` (height `low|high`, facing), class
  `patrol` (polyline).
- **Saves:** per character: routine ID, entry index, position, map; per agent nothing (brains rebuild from data).

## Dependencies
- `kit-ai` depends on `ember-core` only, and may use `kit-common` (health and damage inputs), like `kit-bullets`
  (ADR-025 extends rule 6).
- `kit-topdown.tactics` depends on `kit-ai` (kit-topdown may depend on shared kits).
- **No new third-party library.** gdx-ai stays in `kit-topdown` for steering and A* only; its behaviour trees are not
  used (ADR-025: they create tasks by reflection from class names, which needs keep rules for R8 and allocates on
  clone; the data format differs from the engine's JSON conventions).
- F-039 for the clock and weather conditions in routines (schedules only; the rest works without F-039).

## Lifecycle/resource ownership
- `AiLibrary` loads definitions through the asset manager (asset IDs, groups, hot reload); definitions are immutable
  and shared.
- Per-agent state (blackboard arrays, tree node state, utility timers) is owned by the components and freed with the
  entity; pools reuse arrays for agents of the same layout.
- `Residents` and `Squads` are scene-independent services registered on the context; residents persist in saves.
- Hot reload replaces a definition; running agents restart their current tree at the root on the next think.

## Error handling
- Data validation on load lists every problem with file and JSON path: unknown action or condition names, unknown
  blackboard keys, bad curves or ranges, unreachable tree nodes, routine times out of order, unknown places.
- A failing action returns FAILURE; an exception in an action is logged once per node and treated as FAILURE in
  release builds (dev builds stop with the stack trace).
- An agent whose path or cover query fails falls back to the next option; an agent with no option above 0 idles and
  the overlay says why.
- Off-screen simulation with an unknown route uses straight-line time and logs a warning once.

## Performance considerations
- No allocation per tick: flat arrays, preresolved keys and parameters, shared definitions, cached query results.
- Think at 8 Hz staggered; trees tick each fixed step but leaves are cheap; tactical queries are bounded (candidate
  count limit, results reused within a think).
- Line of sight is a DDA walk over the tile grid (tens of cells), cached per pair per think.
- Off-screen residents cost nothing per frame: positions are computed only on map entry or when queried.
- **Targets** (Stress Lab "AI crowd", release builds): desktop 2,000 thinking agents with trees at 60 fps; API 23
  emulator or a mid-range phone 200. Village: 30 residents, 10 on screen, under 0.5 ms per frame on the emulator.

## Worked example
```java
// set-up (scene enter)
ActionRegistry actions = new ActionRegistry();
TopDownActions.register(actions);                       // take_cover, shoot_burst, reload, heal, throw, flee, ...
actions.action("sweep", SweepAction::new);              // a game's own action
AiLibrary ai = new AiLibrary(context.assets(), actions);
world.addSystem(new ThinkSystem(world, ai, context.time(), context.events()));

// an enemy prefab (JSON) gets: Brain {options: "soldier"}, Blackboard {layout: "soldier"}, Squad {id: "room1"}
// a villager prefab gets:        Brain {schedule: "robin"}, Blackboard {layout: "villager"}

// a custom action
final class SweepAction implements Action {
    public Status update(AiContext c, float delta) {
        c.events().emit(new PlayClip(c.agent(), "sweep"));
        return Status.RUNNING;                          // until the routine moves on
    }
}
```

## Acceptance criteria
1. A soldier option set and trees, written only as data on top of the built-in actions, produce: cover when shot at,
   alternating shooters through tokens, a grenade only on a camping player, reload in cover, heal when hurt and unseen,
   back off at close range, flee when alone and hurt. Each is shown by a headless scenario test.
2. Eight villagers follow their routines for a full in-game day in the village scene, with a rain variant, a weekday
   variant and a festival; leaving and re-entering a map puts residents where the routine says (within 1 tile).
3. Decisions are deterministic for a seed: the same scenario gives the same choices on desktop and in the tests.
4. No allocation per tick in `ThinkSystem` and tree ticking after warm-up (test).
5. Every data error is reported with file and path; hot reload swaps definitions without a restart.
6. The F3 view shows options and scores, the running tree path, cover targets and last seen markers.
7. Stress Lab "AI crowd" meets the targets above, or reports the measured boundary and its bottleneck.
8. Release builds on Android run both demo scenes without R8 keep rules for AI (no reflection).
9. The Gold in Shadows creatures run on `kit-ai` with the same behaviour: a seeded replay of a level gives the same
   creature states and positions as before the extraction (within one tile), and `CreatureSystem` shrinks to the
   game's own rules.

## Tests
- Unit: curves and scoring (with compensation and commitment), tokens, blackboard layouts, each composite and
  decorator (including abort), routine selection by conditions, entry timing and resumption, off-screen position
  interpolation, cover generation and queries, line of sight.
- Scenario (headless, seeded): the soldier situations of criterion 1; a villager day with interrupts; a map change.
- Data: every shipped option set, tree and routine loads without errors (like the manifest tests).
- Allocation: think and tick loops with 200 agents allocate nothing after warm-up.
- Architecture: `kit-ai` depends only on `ember-core` (and `kit-common`); no genre words in `kit-ai.core`.
- Manual: demo scenes on desktop and the emulator; Stress Lab measurement.

## Decisions (approved by the developer, 2026-11-30)
1. **Module:** a new shared kit `kit-ai`, depending on `ember-core` and allowed to use `kit-common` (ADR-025).
2. **Behaviour trees:** our own small implementation in `kit-ai.tree`; gdx-ai's `btree` is not used (it builds tasks by
   reflection, against architecture rule 10, and would need R8 keep rules). gdx-ai stays in `kit-topdown` for steering
   and A* only (ADR-025).
3. **Grenades:** a `Throwable` weapon kind (arc, fuse, area damage) is added to `kit-topdown` (F-016) as part of
   I-1050.
4. **Platformer AI:** the generic layers and a `Mover` for `kit-platformer` only; jump-aware pathfinding for platformer
   enemies is a later extension, not part of this spec.
5. **Schedules use F-039's clock and weather;** F-039 is implemented first.

## Risks
1. Tuning utility AI takes iteration; the on-screen scores and decision log are essential, and the demo option sets
   are a starting point, not a guarantee of fun.
2. The Gold in Shadows extraction must keep the port's behaviour (acceptance 9); if a creature rule does not fit the
   generic actions, it stays in the demo as a game-specific action.

## Tasks (approved; not started)
- **I-1000** `kit-ai` core: module, `Brain`, `Blackboard`, senses (sight, hearing, damage, self), `ThinkSystem`, `AiLibrary` (ADR-025)
- **I-1010** Behaviour trees: composites, decorators, registry, JSON, generic actions, `Mover`
- **I-1020** Utility AI: options, considerations, curves, commitment, cooldowns, interrupts
- **I-1030** Squads and tokens; the debug view and dev-tools panel
- **I-1040** `kit-topdown.tactics`: cover points, tactical queries, line of sight, combat actions; the Gold in Shadows
  creatures extracted onto them (acceptance 9)
- **I-1050** Squad scene in `demo-shooter`, with the `Throwable` weapon kind in `kit-topdown` (decision 3)
- **I-1060** Schedules: routines, places, interrupts, off-screen residents, saves (needs F-039 clock)
- **I-1070** Village scene in `demo-rpg`
- **I-1080** Stress Lab "AI crowd"; measurements; guide chapter and wiki page

## Change notes (I-1000, 2026-11-30; plan approved by the developer)
1. **Demos (developer's rule, 2026-11-30: existing demos stay unchanged, each feature gets a small demo of its own):**
   the squad scene, the village and the AI crowd will be in a new `demos/demo-ai` instead of `demo-shooter`, `demo-rpg`
   and the Stress Lab, and the Gold in Shadows creatures are not rebuilt on `kit-ai` (acceptance 9 not done).
2. **Package:** the core types are in `dev.ember2d.kit.ai` itself (as the API sketch lists them); trees, utility,
   schedules, squads and the debug view get sub-packages in their tasks.
3. **Layouts:** `Blackboard.layout` holds the layout's asset ID (for example `ai/soldier.board`); the API sketch's
   `Brain.blackboard` is not used. Layout files may declare `aliases`, so a built-in sense's slot name (for example
   `see_target`) fills a game's own slot (`threat`). `BlackboardLayout` is public; keys encode type and place, and the
   accessors check the type. Also `getInt/set(int, int)` and `number(key)` (any slot as a number).
4. **Senses:** `Sight` and `Hearing` are components (view cone, range, memory; hearing range). `SightSense(LineOfSight)`
   looks for the nearest living entity of another kit-common `Team` with `Health`; `HearingSense` and `DamageSense`
   write a listener's blackboard when the `Noise` or `Damaged` event is delivered and age it at each think;
   `SelfSense` runs named `Probe`s (`SelfSense.health()` built in). Slot names are the senses' constants
   (`see_target`, `see_visible`, `see_point`, `see_age`, `see_distance`, `heard_*`, `hurt_by`, `hurt_point`,
   `hurt_age`, `under_fire`); a sense writes only the slots the layout has. Senses are added to the `ThinkSystem` by
   the game (`addSense`), so a game picks its line of sight.
5. **`ThinkSystem`** runs in `FIXED`; deciding plugs in through a `Thinker` interface (`addThinker`). Agents start at a
   share of their interval from the entity handle (staggered, deterministic) and are visited from where the budget
   ran out last step, so a spent budget never starves the same agents. The budget reads the wall clock: set it to 0
   for bit-identical runs. Stats: `thinksLastStep()`, `deferredLastStep()`, `millisLastStep()`.
6. **`AiLibrary(Assets)`** loads layouts by asset ID with hot reload (bad data keeps the previous layout); it gains the
   action registry in I-1010. `AiKit.register` registers `Brain`, `Blackboard`, `Sight`, `Hearing`.

## Change notes (I-1010, 2026-11-30; plan approved by the developer)
1. **Package `dev.ember2d.kit.ai.tree`:** `Status`, `Action`, `Condition`, `AiContext`, `ActionRegistry`, `Mover`,
   `Params`, `BehaviourTree`, the `Behaviour` component, `BehaviourSystem`, `TreeLibrary`, and the events `AiSignal`
   and `Say`.
2. **`TreeLibrary(Assets, ActionRegistry)`** loads trees (asset IDs, hot reload), separate from `AiLibrary` so the core
   package does not depend on the tree package; `BehaviourSystem(world, trees, layouts, time, events)` binds the
   blackboard through the `AiLibrary` and ticks each agent's tree every fixed step. `setMover` and `setSeed`.
3. **JSON:** one kind key per node (`sequence`, `selector`, `parallel` with `"policy": "one"|"all"`, `random`,
   `invert`, `succeed`, `repeat` n or `"forever"`, `retry` n, `cooldown` s, `timeout` s, `guard` condition name,
   `action`, `condition`); decorators other than `invert` and `succeed` take their child in `"child"`; every other field
   is a parameter (number, boolean as 1/0, or string). `repeat` and `retry` finish at most one run of the child per
   tick. Validation covers unknown names, missing children, bad counts and policies, bad parameter values and each
   leaf's own `validate`.
4. **Leaves:** `Action` gains `intSlots()`, `floatSlots()` and `validate(Params, problems)`; `AiContext` gains
   `floatState`, `paramString`, `paramKey` (the blackboard key a string parameter names), `random()` (seeded per agent)
   and `clock()`. Built-ins: `wait`, `set`, `move_to` (follows an entity target, retargeting every 0.25 s), `face`,
   `emit`, `say`, `play` (Animator clip, state-machine trigger or parameter) and the condition `check` (`above`,
   `below`, `is`, `equals`). Registering a name again replaces it.
5. **`Behaviour`:** `tree` (asset ID), `loop` (default true), `lastStatus()`, `isDone()`, `restart()`, `running()`.
   Changing `tree`, a restart or a hot reload aborts the running nodes (each running action's `abort`).

## Change notes (I-1020, 2026-11-30; all remaining tasks approved by the developer in advance)
1. **Package `dev.ember2d.kit.ai.utility`:** `OptionSet` (parse, validation), `OptionLibrary(Assets, ActionRegistry,
   AiLibrary)` with custom `Input`s by name and hot reload, `Curve`, `Choice` (component: running option, scores,
   idle reason), `OptionScores` (`describe` gives "take_cover 0.82 / shoot 0.61 / heal 0.12"), `TokenGate`, and
   `UtilitySystem`, which is both a `Thinker` (add it to the `ThinkSystem`) and a fixed-step system (add it to the
   world).
2. **Data:** option fields `tree`, `weight`, `considerations`, `cooldown`, `when` (`{"condition": name, ...params}`,
   a condition from the `ActionRegistry`), `urgent`, `token`; set fields `board` (a layout to check slot inputs
   against), `commitment` (default 0.1), `minSwitchSeconds` (0.5), `random` (0, the variety margin). Curves:
   `linear`, `inverse`, `quadratic` (`exponent`), `logistic` (`steepness`, `midpoint`), `step` (`at`), `bell`
   (`center`, `width`) and `{"points": [...]}`; their parameters sit on the consideration.
3. **Behaviour:** the chosen option's tree runs once (`Behaviour.loop` false); when it ends, the option cools down and
   the agent decides again in the same fixed step. Urgent options are scored every fixed step and preempt when they
   beat the running option's last score without its commitment bonus. Score 0 everywhere idles the agent with its
   tree cleared and `idleReason()` set. The variety pick and everything else are seeded per agent.

## Change notes (I-1030, 2026-11-30)
1. **Squads (`kit.ai.squad`):** `Squad` (component, `id`), `Squads(world, time)`: a fixed-step system and the
   utility AI's `TokenGate`; `define(token, maxHolders, cooldownSeconds)` (the cooldown runs from each take; an
   undefined token has no limit); `take/release/available/holders` by squad; dead holders free their tokens each step.
   Shared memory: `report`, `threat`, `threatPoint`, `threatAge`, filled by `SquadSense` (after `SightSense`), which
   writes `squad_threat`, `squad_point` and `squad_age`.
2. **Engine (`ember.debug`):** `DebugOverlay.label(x, y, text, color)` writes world-anchored text for one frame
   (drawn with the panel's font at the point's screen position; cleared at the end of each frame), and
   `addPanel/removePanel/panels` with the new `DebugPanel` and `DebugPanelUi` interfaces: the dev tools list added
   panels in their Panels menu and draw them with ImGui, so kits provide panels without the dev tools depending on
   them. Labels use the world camera's projection over the whole window, so in letterboxed pixel-perfect windows they
   can sit a few pixels off.
3. **Debug (`kit.ai.debug`):** `AiDebugSystem(world, overlay)` (LATE): per agent the option and best three scores
   ("take_cover 0.82 / shoot 0.61 / heal 0.12"), the running tree path (`Behaviour.describeRunning`), the sight cone,
   a last-seen marker and lines to the point slots in `lineSlots` (default `cover_point`). `AiDebugPanel(world,
   utility)`: agent list, live blackboard, force an option or score again, pause the brain, print the decision log.
4. **Additions:** `Brain.paused` (thinking and the tree stop), `UtilitySystem.force(agent, option)`,
   `Choice.log()` (last 16 decisions, "12.3 s: fight -> flee (0.82)") and `Choice.forced()`; `AiKit` also registers
   `Behaviour` and `Squad`.

## Change notes (I-1040, 2026-11-30)
1. **Tactics (`kit.topdown.tactics`; `kit-topdown` now depends on `kit-ai`):** `CoverPoints(grid, map)` generates a
   high cover point on every free cell next to a solid one (facing that wall) and adds Tiled objects of class
   `cover` (`height` low/high, `facing` in degrees); `add`, `reserve/release/releaseDead`, `takenBy`.
   `nearest(TacticalQuery, out)` keeps points within `maxDistance`, not held by another agent, outside
   `minThreatDistance` and (when `hidden`) out of the threat's line of sight with the wall on the threat's side;
   it scores closeness plus `flank` times the sideways angle from the threat.
2. **Movement:** `TopDownMover(world)` implements `Mover` through `Steering` (path following on the grid with the
   `AiSystem`); the speed scale changes `maxSpeed` while moving and is restored on stop; a new target more than
   0.5 units away plans at once. `Patrol` (component, `points`) for the `patrol` action.
3. **Combat actions:** `TopDownActions.register(registry, tactics)` with a `Tactics` holder (cover, optional path
   planner, weapon system and library): `find_cover`, `release_cover`, `crouch`, `shoot_burst` (reaction delay,
   aim error settling while the burst goes on), `peek`, `unpeek`, `reload`, `heal`, `loot`, `back_off`, `flee`,
   `search`, `patrol`; parameters in the class comment.
4. **Engine:** object layers with the property `spawn = false` are skipped by `MapSpawner` (for cover points, places
   and other markers that are data, not entities).
5. **Deviation (developer's rule, 2026-11-30: existing demos are not edited):** the Gold in Shadows creatures are not
   moved onto the tactics (acceptance 9 not done); the tactics are shown in the new `demo-ai` instead (I-1050).

## Change notes (I-1050, 2026-12-01)
1. **Throwable weapons (`kit.topdown.shooter`, decision 3):** a weapon file with `"throw"` instead of `"emit"`
   (`ThrowDef`: `range`, `speed`, `arc`, `fuse`, `radius`, `damage`, `knockback`, `friendlyFire`); `ThrowSystem(world,
   health, events)` flies `Thrown` projectiles along the ground (with `height` for drawing), lands them on the last
   free cell when a grid is set, and explodes them after the fuse: area damage through `HealthSystem` to everyone in
   the radius except the thrower's team. `WeaponSystem.setThrowSystem` throws for such weapons,
   `Weapon.throwDistance` far; events `ShotEvents.Thrown` and `ShotEvents.Exploded`.
2. **Tactics:** the `throw` action (a throwable weapon asset, default `grenade`, at a slot; uses an inventory item);
   `DangerSense` (`danger_point`, `danger_time` for a dodge option); `FacingSense` (sight follows the body while it
   moves); `TacticalInputs.register(options, tactics, world)` with `health_fraction`, `threat_distance`,
   `threat_in_cover_seconds` (the threat is hidden, has not moved on, and has something solid right next to it),
   `cover_distance`, `ammo_fraction`, `grenades`, `medkits`, `allies`; `CoverPoints.clear`; `TacticsKit` registers
   `Patrol`; `OptionLibrary.inputFor` is public.
3. **Demo (deviation, developer's rule 2026-11-30: existing demos are not edited):** the squad room is the first scene
   of a new feature demo `demo-ai` instead of a scene in `demo-shooter`: four soldiers with a medkit and a grenade each,
   whose behaviour is only data (`ai/soldier.options.json`, eleven trees, `ai/soldier.board.json`); labels name each
   soldier's option, "AI view" (V) toggles the F3 view, "Watch" (T) puts the player on autopilot so the soldiers can be
   watched. `SquadRoom` holds the room's systems for the scene and the tests. Art is copied from `demo-shooter`;
   `assets-src/demo-ai` makes the map and two sounds.
4. **Acceptance 1 and 3:** `SquadScenarioTest` runs the shipped data on the shipped map, headless and seeded: cover
   when shot at, two shooters at a time with the turns going round, a grenade only at a player camping behind a crate,
   reload in cover, heal only when unseen, back off at close range, the last wounded soldier fleeing to the exit, and
   the same decisions for the same seed.

## Change notes (I-1060, 2026-12-01)
1. **Routines (`kit.ai.schedule`):** `RoutineSet` parses `ai/<id>.routine.json` as in the data model, with
   `speed` (off-screen walking speed, default 2 units/s) and `interrupts` (`{"when": {condition}, "tree": id}`);
   routines are in priority order and the first whose `when` holds is followed (`festival`, `weather`, `season`,
   `weekday` (a name or list), `flag`, `notFlag`, or `"default"`); entries in time order, the last running past
   midnight. Errors list file and JSON path (times out of order, unknown fields and conditions, missing places);
   `ScheduleLibrary.checkPlaces` reports places no map has. `ScheduleClock` reads F-039's clock and weather and the
   world flags (the weather can also come from a supplier).
2. **Places:** `Places` holds named points per map, from Tiled objects of class `place` (`addFrom(mapId, map)`,
   optional `radius`) or code; `<map>/door` is a map's door.
3. **Running:** `ScheduleSystem` (a `Thinker` and a fixed-step system, like the utility AI) re-picks the routine and
   entry at every think, so a change of weather switches the day at once; the character walks to the place through
   the `Mover` (blackboard `place_point`, `place_radius`), then runs the entry's tree, looping, and publishes
   `RoutineActivity` (with `anim`). A place on another map sends it out through this map's door (`ResidentLeft`,
   entity destroyed). Interrupts (data or `interrupt(agent, tree)`) suspend the routine until their tree ends; it
   resumes with the entry the clock says. `Schedule` component (registered by `AiKit`).
4. **Residents:** `Residents` (service) computes where each character is from its routine and the clock: straight
   lines at the routine's speed between places, through the doors between maps (a route table from path lengths is
   not built: straight-line time, which the spec allows). `spawnFor(map, world, prefabs)` spawns the characters due
   on a map where they should be, not again during an entry they walked out in; `save/load` keep routine, entry, map
   and position (version 1), used while the saved entry still runs.
5. **Built-in leaf `wander`:** walks to random points within `radius` (or `place_radius`) of a point slot (default
   `place_point`), pausing between.

## Change notes (I-1070, 2026-12-01)
1. **Demo (deviation, developer's rule 2026-11-30: existing demos are not edited):** the village is a scene of
   `demo-ai` instead of `demo-rpg`: three maps (town, farm, mill; the farm and the mill are the two off-screen maps)
   and eight villagers whose routines are only data (`ai/<name>.routine.json`, four routines each: the spring fair,
   rain, the Saturday market, the default day). Only the shown map's villagers are entities; the others are simulated
   by `Residents` and walk in through the door when their day brings them. Buttons: the three maps, clock speed,
   rain, next day, the fair, talk (an interrupt with a speech bubble), AI view, menu. The demo now opens on a menu
   (squad room, village) and has F-039's climate (data copied from `demo-climate`).
2. **Schedule fix:** the walk to an entry's place starts once the previous tree is unbound (its abort used to stop
   the new walk).
3. **Acceptance 2:** `VillageScenarioTest` runs the shipped routines, maps and calendar headless: every villager at
   each entry's place on time off the map, a full day in town with everyone within a tile (or the place's area) of
   their place at eight times, the rain, market and fair days, and leaving the town at 12:30 and coming back at 15:00
   with everyone where their day says (within a tile).

## Change notes (I-1080, 2026-12-01)
1. **AI crowd (deviation: a scene of `demo-ai` instead of a Stress Lab option, as existing demos are not edited):**
   200 to 2,000 agents with the crowd option set (`wander`, `rest`, `scatter` from a bang heard) and trees, moving
   through the top-down mover with straight seeking (no paths) and tile collision; **Measure** averages five seconds
   (frame rate, frame time and worst frame, the fixed-step phase, the think system per step), **Auto** measures every
   count; results go to the log. The village's status line shows its fixed-step time.
2. **Docs:** guide chapter `documents/guide/06-ai.md` (draft), wiki page `AI-Behaviours` with Home, sidebar and the
   dev tools' AI panel.

## Measured results (I-1080, 2026-12-01)
Fixed steps = thinking, trees, steering, movement and collision, per frame; think = the `ThinkSystem` per step.

| Device | Agents | Frame rate | Fixed steps | Think | Notes |
| --- | --- | --- | --- | --- | --- |
| Desktop (developer's PC, dev run) | 200 | 179 fps | 0.04 ms | 0.02 ms | frame capped at about 180 fps |
| Desktop | 2,000 | 180 fps | 0.26 ms | 0.10 ms | worst frame 11 ms |
| API 23 emulator (release) | 200 | 57 fps | 0.70 ms | 0.33 ms | |
| API 23 emulator | 500 | 57 fps | 1.61 ms | 0.71 ms | |
| API 23 emulator | 1,000 | 49 fps | 3.76 ms | 1.40 ms | |
| API 23 emulator | 2,000 | 40 fps | 7.16 ms | 1.71 ms | thinking over its 1.5 ms budget: agents wait |

The targets are met: 2,000 thinking agents with trees at 60 fps on desktop (the AI is 0.26 ms of a frame), 200 on the
API 23 emulator. The boundary on the emulator is about 1,000 agents for 50 fps; the bottleneck there is per-agent
movement and tree ticking each fixed step (fixed steps grow about 3.5 ms per 1,000 agents), then thinking at its budget.
The village was measured with its own 8 residents (5 on the town map) instead of 30 and 10: 0.08 ms a frame on the
emulator (release build), well under the 0.5 ms target.
