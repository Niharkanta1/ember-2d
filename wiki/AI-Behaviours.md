# AI Behaviours

Shared kit `kit-ai` (package `dev.ember2d.kit.ai`) plus the top-down tactics in `kit-topdown`
(`kit.topdown.tactics`, grenades in `kit.topdown.shooter`). Spec F-038. Enemies and villagers are **data**: the demo's
soldiers and villagers have no Java of their own. This page explains how the pieces fit and how to change or extend
an enemy's behaviour safely.

| Squad room | AI view | Village | Crowd |
|---|---|---|---|
| ![Soldiers in cover](images/ai-squad.png) | ![Scores and sight cones](images/ai-squad-view.png) | ![Villagers at work](images/ai-village.png) | ![200 agents](images/ai-crowd.png) |

Working example: `demos/demo-ai` (`gradlew :demos:demo-ai:desktop:run`); every file named below is in
`demos/demo-ai/core/assets/ai/`. The guide chapter is `documents/guide/06-ai.md`.

**On this page:** [The structure](#the-structure) · [The files of one enemy](#the-files-of-one-enemy) ·
[Adding a behaviour to an existing enemy](#adding-a-behaviour-to-an-existing-enemy) ·
[Scoring: considerations and curves](#scoring-considerations-and-curves) · [Trees](#behaviour-trees-reference) ·
[New leaves and inputs in Java](#new-leaves-and-inputs-in-java) · [Squads and tokens](#squads-and-tokens) ·
[Schedules](#schedules-villagers) · [Considerations and conflicts](#important-considerations-and-conflicts) ·
[Debugging](#debugging-and-testing)

---

## The structure

An **agent** is an entity with a `Brain` component (where its decisions come from, how often it thinks) and a
`Blackboard` component (its memory, typed slots declared in a layout file). Four layers run on it:

```
           ┌─────────── ThinkSystem, 8 times a second per agent (staggered, 1.5 ms budget) ───────────┐
 world ──► │ SENSES write the blackboard ──► DECIDE: UtilitySystem scores options, picks one     │
           │ (sight, hearing, damage, self,       (or ScheduleSystem picks a routine entry)      │
           │  squad, danger, facing)                          │ the option names a tree         │
           └──────────────────────────────────────────────────┼─────────────────────────────────┘
                                                              ▼
                      ACT: BehaviourSystem ticks the tree every fixed step ──► MOVE: Mover (TopDownMover)
                      leaves read and write the blackboard,                    steering and A* paths
                      shoot, throw, emit signals
```

| Layer | Answers | Where it lives | Data |
| --- | --- | --- | --- |
| Senses | *What do I know?* | `SightSense`, `HearingSense`, `DamageSense`, `SelfSense`, `SquadSense`; `DangerSense`, `FacingSense` (tactics) | blackboard layout `<id>.board.json` |
| Decide | *What should I do now?* | `UtilitySystem` (scored options) or `ScheduleSystem` (daily routines) | `<id>.options.json`, `<id>.routine.json` |
| Act | *How do I do it?* | `BehaviourSystem`, `ActionRegistry` leaves | `<name>.tree.json` |
| Move | *How do I get there?* | a `Mover`: `TopDownMover` | — |

The key idea: **utility AI chooses a goal, a behaviour tree carries it out.** Each option in the option set names one
tree. When the option changes, the old tree is aborted and the new one starts at its root. Trees stay small and
focused ("take cover", "reload"); the choice between them lives in one place, the option set.

## The files of one enemy

The demo's soldier, `prefabs/soldier.json`, carries the AI components next to its body, weapon and health:
```json
"Brain": {"options": "ai/soldier.options"},
"Blackboard": {"layout": "ai/soldier.board"},
"Sight": {"fovDegrees": 140, "range": 13, "memorySeconds": 6},
"Hearing": {"range": 16},
"Squad": {"id": "room"},
"Inventory": {}
```

| File | Holds | Who reads it |
| --- | --- | --- |
| `soldier.board.json` | the slots: `see_point`, `see_age`, `under_fire`, `cover_point`, ... | senses write, considerations and leaves read |
| `soldier.options.json` | the options: hold, scatter, take_cover, attack, reposition, reload, heal, back_off, grenade, flee, dodge, search | `UtilitySystem` |
| `take_cover.tree.json`, `peek_shoot.tree.json`, ... | one tree per option | `BehaviourSystem` |
| `manifest.json` | an entry per file (`{"id": "ai/take_cover", "path": "ai/take_cover.tree.json", "type": "json"}`) | assets |

`Brain` also has `thinkHz` (default 8) and `paused`. A brain uses `options` **or** `schedule`, not both.

### The blackboard
```json
{"version": 1,
 "slots": {"see_target": "entity", "see_visible": "bool", "see_point": "point", "see_age": "float",
           "heard_point": "point", "heard_loudness": "float", "heard_age": "float",
           "under_fire": "float", "cover_point": "point", "crouched": "bool"},
 "aliases": {"see_target": "threat"}}
```
- Types: `float`, `int`, `bool`, `entity`, `point`.
- **Senses only write slots that exist.** Remove `heard_point` and hearing silently stops filling it; add it and
  hearing starts. The slot names senses use are fixed (`see_*`, `heard_*`, `hurt_*`, `under_fire`, `squad_*`,
  `danger_*`); `aliases` give a slot a second name for your own code.
- All slots start at 0 (false, no entity, point (0, 0)). An `_age` slot counts seconds since the fact was last true.

## Adding a behaviour to an existing enemy

Example: soldiers that **hear** something but see nobody should go and look, instead of idling. Three steps, no Java.

**1. Write the tree** (`ai/investigate.tree.json`) from existing leaves:
```json
{"version": 1, "root": {"sequence": [
   {"action": "move_to", "target": "heard_point", "speed": 0.8},
   {"action": "face", "target": "heard_point"},
   {"action": "wait", "seconds": 1.5}]}}
```

**2. Add the option** to `soldier.options.json`:
```json
"investigate": {"tree": "ai/investigate", "weight": 0.5, "cooldown": 4,
                "considerations": [{"input": "heard_age", "range": [0, 6], "curve": "inverse"},
                                   {"input": "see_age", "range": [0, 3], "curve": "linear"}]}
```
Read it as: *worth up to 0.5; the more recent the noise the better; only when I have not seen the enemy for a while.*

**3. Register the tree** in `manifest.json`:
`{"id": "ai/investigate", "path": "ai/investigate.tree.json", "type": "json", "group": "global"}`.

Check every slot the tree and option use is in `soldier.board.json` (here `heard_point`, `heard_age`, `see_age` already
are). In a dev build, edit the files while the game runs: option sets, trees and layouts hot-reload, and a file with
errors keeps the old version and logs every problem with its JSON path. Open the AI view (F3) to see the new option's
score next to the others.

**Choosing the weight.** Options compete. Look at the weights already there: `hold` 0.1 (fallback), `search` 0.3,
`reposition` 0.45, `attack` 0.8, `take_cover` 1.1, `heal` 1.3, `flee` 1.5, `dodge` 2.0 (urgent). A weight sets the
option's **ceiling**; considerations bring it down. Investigate at 0.5 beats searching and repositioning but never
attacking or taking cover.

### Option fields
| Field | Meaning |
| --- | --- |
| `tree` | the tree asset to run |
| `weight` | the maximum score |
| `considerations` | factors 0..1 multiplied together (see below) |
| `cooldown` | seconds the option scores 0 after it ends (stops repeating the same thing) |
| `token` | needs a squad token to run (see [Squads](#squads-and-tokens)) |
| `when` | a condition that must hold: `{"condition": "check", "slot": "crouched", "is": false}` |
| `urgent` | scored every fixed step, not just at think time, and switches at once (dodging grenades) |

Set-level fields: `board` (the layout the options are checked against), `commitment` (bonus for the running option,
0.1 in the demo, so agents do not flip between two close options), `minSwitchSeconds` (the running option is kept at
least this long unless its tree ended or an urgent option wins), `random` (pick randomly among options within that
share of the best, for variety).

### Giving a behaviour to one enemy type only
Copy the option set (`sniper.options.json`), change weights or options, and point that prefab's `Brain.options` at
it. Trees and the board can stay shared. Two enemy types differ most cheaply by **weights and curves**, not trees.

## Scoring: considerations and curves

A consideration reads an **input**, maps `range` [from, to] onto 0..1 (clamped), then applies a **curve**:

| Curve | Shape | Parameters (next to `"curve"`) |
| --- | --- | --- |
| `linear` | more is better | — |
| `inverse` | less is better (1 − x) | — |
| `quadratic` | x^exponent | `exponent` (2) |
| `logistic` | S-shape | `steepness` (10), `midpoint` (0.5) |
| `step` | 0 below, 1 at or above | `at` (0.5) |
| `bell` | best in the middle | `center` (0.5), `width` (0.25) |
| `{"points": [[x, y], ...]}` | any shape, piecewise linear | x ascending |

- Inputs are blackboard slots or Java inputs registered by name; `TacticalInputs` adds `health_fraction`,
  `threat_distance`, `threat_in_cover_seconds`, `cover_distance`, `ammo_fraction`, `grenades`, `medkits`, `allies`.
  An input that is neither is a load error.
- The product is compensated for the number of considerations, so an option with four factors is not punished
  against one with one. Still, **any factor at 0 vetoes the option**: use `step` as an on/off gate
  (`{"input": "grenades", "range": [0, 1], "curve": "step", "at": 1}` = "only if I have a grenade").
- `range` can be reversed or narrow: `[1.5, 4]` with `inverse` on `threat_distance` means "full score closer than 1.5,
  nothing beyond 4".

## Behaviour trees reference

```json
{"version": 1, "root": {"selector": [
   {"sequence": [{"action": "peek", "threat": "see_point", "distance": 0.9},
                 {"action": "shoot_burst", "rounds": 3},
                 {"action": "unpeek"}]},
   {"action": "shoot_burst", "rounds": 3}]}}
```
| Node | JSON | Behaviour |
| --- | --- | --- |
| sequence | `{"sequence": [...]}` | runs children in order; fails at the first failure |
| selector | `{"selector": [...]}` | tries children in order; succeeds at the first success |
| parallel | `{"parallel": [...], "policy": "all"}` | ticks all; `one`: succeeds when one succeeds |
| random | `{"random": [...]}` | one child at random |
| invert, succeed | `{"invert": node}`, `{"succeed": node}` | flips the result; always succeeds (optional steps) |
| repeat, retry | `{"repeat": 3, "child": node}` or `"forever"`; `{"retry": 2, "child": ...}` | loops while it succeeds; retries while it fails |
| cooldown, timeout | `{"cooldown": 2, "child": ...}`, `{"timeout": 5, "child": ...}` | seconds |
| guard | `{"guard": "check", "slot": "under_fire", "above": 0.5, "child": ...}` | checked every tick; aborts the child when false |
| action | `{"action": "name", ...params}` | a leaf that runs over time |
| condition | `{"condition": "check", "slot": "crouched", "is": true}` | succeeds or fails at once |

Built-in leaves: `wait` (`seconds`), `set` (`slot`, `value`/`x`,`y`/`from`), `move_to` (`target` slot or `x`,`y`;
`speed`), `wander` (`around`, `radius`, `pause`), `face` (`target`), `emit` (`name` → an `AiSignal` event), `say`
(`text`, `seconds`), `play` (`clip`, `trigger` or `param` on the animation state machine), and the condition `check`
(`slot` with `is`, `above`, `below` or `equals`).

Top-down leaves (`TopDownActions.register(actions, tactics)`): `find_cover` (`threat`, `maxDistance`, `flank`),
`release_cover`, `crouch`, `shoot_burst` (`rounds`, `target`), `peek`, `unpeek`, `reload`, `heal` (`item`, `amount`),
`loot`, `throw`, `back_off` (`min`, `threat`), `flee` (`threat`, `distance`, `speed`), `search`, `patrol`.

**A tree should end.** When it succeeds or fails, the utility system re-picks immediately. A tree that never ends
(`repeat forever`) keeps its option until another option outscores it plus `commitment` after `minSwitchSeconds`.

## New leaves and inputs in Java

When data is not enough, add a leaf or an input. Register them **before the first world step** (the libraries load
files lazily and check names against the registry).

### A leaf (action)
```java
/** Strafes sideways around the threat for a few seconds. */
final class Strafe implements Action {
    private final Vector2 at = new Vector2(), threat = new Vector2();

    @Override public int floatSlots() { return 1; }                    // per-agent: elapsed seconds

    @Override public void start(AiContext c) {
        c.setFloatState(0, 0f);
    }

    @Override public Status update(AiContext c, float delta) {
        float t = c.floatState(0) + delta;
        c.setFloatState(0, t);
        int key = c.paramKey("threat");                                   // a slot named by the JSON
        if (key == BlackboardLayout.NO_KEY) return Status.FAILURE;
        c.board().getPoint(key, threat);
        at.set(c.world().get(c.agent(), Transform.class).position).sub(threat).rotateDeg(90f).nor()
                .scl(c.param("distance", 2f)).add(threat);
        c.mover().moveTo(c.agent(), at.x, at.y, 1f);
        return t >= c.param("seconds", 2f) ? Status.SUCCESS : Status.RUNNING;
    }

    @Override public void abort(AiContext c) {
        c.mover().stop(c.agent());                                        // leave nothing moving
    }

    @Override public void validate(Params p, List<String> problems) {
        if (!p.hasString("threat")) problems.add("needs \"threat\" (a point slot)");
    }
}
actions.action("strafe", Strafe::new);
```
Then `{"action": "strafe", "threat": "see_point", "seconds": 2}` works in any tree.

- **One instance per tree node, shared by every agent running the tree.** Never keep per-agent state in fields (the
  `Vector2` scratch objects above are fine: they are overwritten every call). Declare `intSlots()` / `floatSlots()` and
  use `c.intState(i)` / `c.floatState(i)`.
- `start` runs once per run, `update` every fixed step until it returns `SUCCESS` or `FAILURE`, `abort` when the node is
  stopped from above (guard failed, option switched). **Undo side effects in `abort`**: stop movement, release
  reservations, stand up.
- Use `c.random()` (the agent's own stream) for randomness, so runs replay identically.
- Allocate nothing in `update`; the AI is measured at 200 agents on Android 6.
- A **condition** is `Condition.test(c)`, registered with `actions.condition("name", ...)`. It can be used as a leaf,
  a guard, an option's `when` and a schedule interrupt.
- Registering an existing name replaces it (override a built-in deliberately, never by accident).

### An input
```java
options.input("ally_distance", c -> {
    // read world state; return a raw value that the consideration's range maps
    return nearestAllyDistance(c.world(), c.agent());
});
```
Inputs run at every think for every option that uses them: keep them cheap, or compute once in a sense and store
the result in a slot.

### A sense
A `Sense` fills slots at think time for each agent (`think.addSense(...)`). Write one when several options need the
same derived fact (for example "nearest ally"), instead of recomputing it in many inputs.

## Squads and tokens

`Squad` (`{"id": "room"}`) groups agents. `SquadSense` shares the last known enemy position (`squad_point`,
`squad_age`). **Tokens** stop a whole squad doing the same thing:
```java
squads.define("attack", 2, 0f)       // two attackers at once; the rest pick other options (reposition)
      .define("grenade", 1, 6f);     // one grenade per squad, then 6 s before the next
utility.setTokenGate(squads);
```
An option with `"token": "attack"` scores 0 while no token is free, and gives its token back when it ends. Without a
token gate set, for an undefined token, or for an agent without a `Squad`, the token is always free.

## Schedules (villagers)

Non-combat characters use `"Brain": {"schedule": "ai/ada.routine"}`. A routine file lists routines in priority order;
the first whose `when` holds is followed, entry by entry by the clock (F-039, see
[Time, Weather and Seasons](Climate-Day-Weather-Seasons)):
```json
{"version": 1, "character": "ada", "home": "farm", "speed": 2.5,
 "routines": [
   {"when": {"weather": ["rain", "storm"]}, "entries": [{"at": "08:00", "do": "work", "place": "farm/barn"}]},
   {"when": "default", "entries": [
      {"at": "06:00", "do": "wake", "place": "farm/ada_bed", "anim": "stretch"},
      {"at": "08:00", "do": "work", "place": "farm/field", "tree": "ai/stroll", "radius": 4},
      {"at": "22:00", "do": "sleep", "place": "farm/ada_bed", "anim": "sleep"}]}],
 "interrupts": [{"when": {"condition": "check", "slot": "talk", "is": true}, "tree": "ai/talk"}]}
```
- `when`: `festival` (a calendar special day), `weather`, `season`, `weekday`, `flag`, `notFlag`, or `"default"`.
  Names must match `calendar.json` and `weather.json`.
- Places are Tiled objects of class `place` named `<map>/<name>` on a layer with `spawn = false`; `<map>/door` is the
  map's exit. Characters walk there, then run the entry's `tree` (with `place_point` and `place_radius` on the board).
- To add a new activity: add the place in Tiled, an entry with `at`, `do`, `place`, optionally a `tree` and `anim`; the
  game plays `anim` on the `RoutineActivity` event.
- `Residents` tracks every character on every map; `spawnFor(map, world, prefabs)` and `leaveMap()` move them in and
  out as the player changes maps.

## Important considerations and conflicts

| Topic | What to know |
| --- | --- |
| **Missing slots** | Senses and leaves skip slots the layout lacks; a consideration on a missing slot fails at load. A tree that reads a slot nobody writes sees 0 forever: check who writes each slot. |
| **Wrong slot type** | Reading a `point` slot as `float` throws. Keep the board's types consistent with the leaves' expectations (`target` slots are `point` or `entity`). |
| **One mover per agent** | Every leaf that moves shares the agent's `Mover`. A `parallel` with two moving leaves fights itself; an aborted move must `stop`. |
| **Option switches abort trees** | Anything a tree starts (crouch, cover reservation, a held token) must be undone in `abort`, or the next tree inherits it. The built-in leaves do this; your leaves must too. |
| **Urgent options** | They preempt everything at once. Keep them rare and short (dodge); an urgent option that stays high starves all others. |
| **Weights interact** | Raising one option's weight changes when every other option runs. Change one thing at a time and watch the scores in the AI view. |
| **Cooldowns vs. commitment** | No cooldown + a tree that ends fast = the same option repeats every think. Give short trees a cooldown. |
| **Tokens** | Tokens are silently free when no gate is set (`setTokenGate`), when the token is not `define`d, or when the agent has no `Squad`. If a limit seems ignored, check those three. |
| **Think rate** | Decisions are up to 1/8 s late (urgent options aside). Higher `thinkHz` costs CPU across every agent. Over the 1.5 ms budget, agents wait for the next step. |
| **Determinism** | Use `c.random()` and the blackboard; no `Math.random()`, wall-clock time or hash-map iteration in leaves. |
| **Dependencies** | `kit-ai` depends on `ember-core` and `kit-common` (health as an input); top-down leaves and inputs live in `kit-topdown`. Platformer agents need their own `Mover` (there are no jump-aware paths yet). |
| **Registration order** | Register actions, conditions and inputs before the first tree or option set loads, or loading reports unknown names. |
| **Android** | No reflection: components are registered with `AiKit.register(registry)` (and `TacticsKit`), so release builds keep them. |

## Debugging and testing
- **F3** (or V in the demo) shows above each agent: the current option and the top three scores, the running tree path,
  the sight cone, the last-seen marker and the line to its cover point (`AiDebugSystem`).
- **F1 → Panels → AI** (`AiDebugPanel`): pick an agent, watch its blackboard live, force an option, pause its brain,
  print its last 16 decisions (`Choice.log()`) with the scores that caused them.
- **Headless tests:** build the AI in a class shared by the scene and the tests (the demo's `SquadRoom`, `VillageMap`,
  `Crowd`), step it with `world.runPhase(Phase.FIXED, time)`, and assert on positions, `Choice.current()` and events.
  `SquadScenarioTest` covers cover, tokens, grenades, reload, heal, back-off, flee and determinism: copy a scenario
  when adding a behaviour.

Measured (AI crowd, API 23 emulator, release): 200 agents at 57 fps, 0.70 ms a frame for AI and movement.
