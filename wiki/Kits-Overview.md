# Kits Overview

Kits are optional modules with gameplay for a genre. The engine never contains genre logic; the kits do.

```mermaid
flowchart LR
  KP[kit-platformer] --> KC[kit-common]
  KP --> KG[kit-procgen]
  KT[kit-topdown: shooter, ai, rpg, tactics] --> KC
  KT --> KB[kit-bullets]
  KT --> KA[kit-ai]
  KA --> KC
  KG --> C
  KN[kit-novel] --> KC
  KB --> KC
  KC --> C[ember-core]
```

| Kit | Kind | Packages | Main pieces | Reference | Guide |
| --- | --- | --- | --- | --- | --- |
| kit-common | shared | `kit.common` | `Health`, `Team`, `Hitbox`/`Hurtbox`, `TriggerZone`, `Spawner`, `Lifetime`, `EntityPool`, `Despawn`, `HitFlash`, `DialogueRunner` | [kit-common](Kit-Common) | used by every guide; see [Top-Down Shooter](Guide-Top-Down-Shooter) |
| kit-bullets | shared | `kit.bullets` | `BulletWorld`, `BulletTypes`, `BulletPatterns`, `BulletSystem`, `BulletRenderer`, `BulletTarget` | [kit-bullets](Kit-Bullets) | [Bullet Hell](Guide-Bullet-Hell) |
| kit-ai | shared | `kit.ai`, `.tree`, `.utility`, `.schedule`, `.squad`, `.debug` | `Brain`, `Blackboard`, senses, `ThinkSystem`, `UtilitySystem`, `BehaviourSystem`, `ActionRegistry`, `ScheduleSystem`, `Residents`, `Squads` | [AI Behaviours](AI-Behaviours) | `documents/guide/06-ai.md` |
| kit-procgen | shared | `kit.procgen`, `.grid`, `.gen`, `.rooms`, `.paint`, `.place`, `.check`, `.build`, `.debug` | `LevelGenerator`, `GenerationJob`, `GeneratedLevel`, `StepRegistry`, `TerrainPainter`, `RoomSet` | [Procedural Levels](Procedural-Levels) | `documents/guide/06-procgen.md` |
| kit-platformer | genre | `kit.platformer` | `PlatformerBody`, `Patroller`, `MovingPlatform`, `Ladder` and their systems; `JumpReachability` for generated levels | [kit-platformer](Kit-Platformer) | [Platformer](Guide-Platformer) |
| kit-topdown | genre | `kit.topdown`, `.shooter`, `.ai`, `.rpg`, `.tactics` | `TopDownBody`; `Aim`, `Weapon`, `ThrowSystem`; `Steering`, `PathPlanner`, `TopDownMover`; `Interactable`, `Inventory`, `ItemCatalog`; `CoverPoints`, `TopDownActions`, `TacticalInputs` | [kit-topdown](Kit-Topdown) | [Top-Down Shooter](Guide-Top-Down-Shooter), [RPG](Guide-RPG) |
| kit-novel | genre | `kit.novel` | `NovelDirector`, `NovelView`, `NovelCharacters`, `NovelMemory`, `NovelSettings` | [kit-novel](Kit-Novel) | [Visual Novel](Guide-Visual-Novel) |

## Rules
- **Dependencies:** shared kits depend only on `ember-core`; `kit-bullets` and `kit-ai` may also use `kit-common`. Genre kits may use the shared kits but **never each other**. A game's `core` module can use any combination.
- **Registration:** each kit registers its components with one call in your `ComponentSetup`: `CommonKit.register`, `BulletsKit.register`, `PlatformerKit.register`, `TopDownKit.register`, `ShooterKit.register`, `RpgKit.register`, `AiKit.register`, `TacticsKit.register`. kit-procgen has no components (its steps go in a `StepRegistry` with `ProcgenKit.register`). kit-novel has no components.
- **Systems:** kits provide systems, but **you** add them to your scene's world, in the order shown on each page.
- **Input names:** kits read fixed names (`move`, `jump`, `dash`, `aim`, `interact`, `ui_confirm`, …), which your bindings file must declare.
- **Communication:** kits talk through events (`Damaged`, `Jumped`, `Interacted`, `BulletHit`, …). Your scene turns them into sound, effects and rules.

## Choosing kits
| Game | Kits |
| --- | --- |
| Side-scrolling platformer | kit-platformer (+ kit-common for health and hazards) |
| Twin-stick shooter, arena game | kit-topdown (`shooter`, `ai`) + kit-common + kit-bullets |
| Shoot-'em-up, bullet hell | kit-bullets + kit-common (+ kit-topdown for movement, `CameraScroll` from the engine) |
| Top-down RPG, adventure | kit-topdown (`rpg`) + kit-common (`DialogueRunner`) (+ kit-novel for cutscenes) |
| Visual novel, story game | kit-novel + kit-common |
| Tactical shooter, stealth, life sim with villagers | kit-topdown + kit-ai (+ the engine's climate for routines) |
| Roguelike, generated platformer | kit-procgen (+ kit-platformer for jump-checked stages) |
| Platformer with dialogue | kit-platformer + kit-common's `DialogueRunner` (+ kit-novel for cutscenes) |
