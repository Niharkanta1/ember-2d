# AI Behaviours

Shared kit `kit-ai` (`kit.ai`: `Brain`, `Blackboard`, `BlackboardLayout`, `AiLibrary`, `ThinkSystem`, `Sense`,
`SightSense`, `HearingSense`, `DamageSense`, `SelfSense`, `TileLineOfSight`, `Noise`, `AiKit`; `kit.ai.tree`;
`kit.ai.utility`; `kit.ai.schedule`; `kit.ai.squad`; `kit.ai.debug`) and the top-down tactics in `kit-topdown`
(`kit.topdown.tactics`, throwable weapons in `kit.topdown.shooter`). Spec F-038. The full walkthrough is the guide
chapter `documents/guide/06-ai.md`; the demo is `demos/demo-ai`.

| Squad room | AI view | Village | Crowd |
|---|---|---|---|
| ![Soldiers in cover](images/ai-squad.png) | ![Scores and sight cones](images/ai-squad-view.png) | ![Villagers at work](images/ai-village.png) | ![200 agents](images/ai-crowd.png) |

---

## The layers
| Layer | Classes | Data |
| --- | --- | --- |
| Senses | `SightSense`, `HearingSense` (`Noise` events), `DamageSense`, `SelfSense`, `SquadSense`; tactics: `FacingSense`, `DangerSense` | blackboard layout `ai/<id>.board.json` |
| Decide | `UtilitySystem` (option sets, tokens via `Squads`), `ScheduleSystem` (routines) | `ai/<id>.options.json`, `ai/<id>.routine.json` |
| Act | `BehaviourSystem`, `ActionRegistry`, built-in leaves, `TopDownActions` | trees `ai/<id>.tree.json` |
| Move | `Mover`: `TopDownMover` (steering and A* paths) | — |

All run in `FIXED`; deciding happens at each brain's think rate (default 8 Hz, staggered, 1.5 ms budget).

## In a few lines
```java
ThinkSystem think = new ThinkSystem(world, layouts, time, events);
think.addSense(new SightSense(new TileLineOfSight(grid))).addSense(new HearingSense(world, events));
UtilitySystem utility = new UtilitySystem(world, new OptionLibrary(assets, actions, layouts), events);
think.addThinker(utility);
world.addSystem(think);
world.addSystem(utility);
world.addSystem(new BehaviourSystem(world, new TreeLibrary(assets, actions), layouts, time, events));
```
A prefab with `"Brain": {"options": "ai/soldier.options"}` and `"Blackboard": {"layout": "ai/soldier.board"}` then
thinks.

## Leaves
| Built in | Top-down (`TopDownActions.register(actions, tactics)`) |
| --- | --- |
| `wait`, `set`, `move_to`, `wander`, `face`, `emit`, `say`, `play`; condition `check` | `find_cover`, `release_cover`, `crouch`, `shoot_burst`, `peek`, `unpeek`, `reload`, `heal`, `loot`, `throw`, `back_off`, `flee`, `search`, `patrol` |

Top-down consideration inputs (`TacticalInputs.register`): `health_fraction`, `threat_distance`,
`threat_in_cover_seconds`, `cover_distance`, `ammo_fraction`, `grenades`, `medkits`, `allies`.

## Schedules
- Routines in priority order with `when`: `festival`, `weather`, `season`, `weekday`, `flag`, `notFlag`, or
  `"default"`; entries `{at, do, place, tree?, anim?, radius?}`; `interrupts` with a condition and a tree.
- `Places`: Tiled objects of class `place` (`<map>/<name>`, `<map>/door`), on a layer with `spawn = false`.
- `Residents`: where every character is, loaded or not; `spawnFor(map, world, prefabs)`, `leaveMap()`, `save`, `load`.
- Events: `RoutineActivity`, `ResidentLeft`.

## Debugging
F3 shows each agent's option and scores, its running tree path, sight cone, last seen marker and cover line; the dev
tools have an AI panel (blackboard, force an option, pause, decision log). See
[Logging, Debug Overlay and Dev Tools](Debugging-and-Dev-Tools).

## Measured (AI crowd)
Desktop (dev run): 2,000 agents at the 180 fps frame cap, 0.26 ms a frame for AI and movement. API 23 emulator (release build): 200 agents at
57 fps (0.70 ms a frame), 2,000 at 40 fps (7.2 ms; thinking over its budget). Details in the guide chapter.
