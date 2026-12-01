# Glossary

| Term | Meaning |
| --- | --- |
| **Actor** | a body moved only through `Collision`; actors never block each other |
| **Asset group** | a named set of manifest entries loaded and unloaded together; `global` loads at boot |
| **Asset ID** | the name a game uses for an asset (`atlas.shooter`, `map.room`); never a file path |
| **`assetManifest`** | the Gradle task that adds new asset files to a game's `manifest.json` |
| **Backlog** | the last 100 lines of a novel scene, with voice replay |
| **CG** | a full-screen picture in a novel, unlocked when shown and listed in the gallery |
| **Render pass** | code that draws into its own frame buffer each frame before the world pass (`Renderer.addPass`) |
| **Clip set** | JSON naming the frames of each animation clip |
| **Composite layer** | the render layer where the lightmap is multiplied over the world; it and later layers are unlit |
| **Lightmap** | a frame buffer the size of the view holding the light at each point; built every frame by `Lighting` |
| **Occluder** | an outline that blocks light and casts a shadow (`LightOccluder`, or static outlines in the `OccluderIndex`) |
| **`ComponentSetup`** | your class that registers every component data can create; also drives the Android keep rules |
| **Context (input)** | a set of actions and axes; contexts form a stack (`gameplay`, `ui`) |
| **Coyote time** | a jump still works shortly after running off a ledge |
| **Dev mode** | debug logging, dev checks and dev features; `gradlew run` and debuggable Android builds |
| **`EngineContext`** | the object that gives access to every engine service |
| **`EntityRef`** | a reference to an entity that knows when the entity is gone |
| **Family** | the entities that have a given set of components |
| **Fixed step** | the constant simulation step (1/60 s) |
| **Graze** | a bullet passing close to the player without hitting; scores points |
| **Hot reload** | saved files appearing in a running dev build |
| **Ink** | the narrative scripting language used for dialogue and novels (inkle); compiled by inklecate, run by blade-ink |
| **Interpolation** | drawing between the previous and current fixed-step positions with `time.alpha()` |
| **Keep rules** | R8 rules generated from your `ComponentSetup` so minified Android builds keep your components |
| **Kit** | an optional gameplay module for a genre |
| **Layer content** | something drawn inside a render layer besides sprites (tiles, bullets, particles) |
| **`makeClips`** | the Gradle task that writes a clip set from sprite strips or an Aseprite export |
| **Manifest** | `manifest.json`, the list of all assets |
| **Marker** | an empty prefab placed in a map as a named position (arrival points) |
| **Material** | a sprite effect drawn with the built-in shader: flash, outline, palette swap |
| **`newGame`** | the Gradle task that creates a game project under `demos/` from a template ([Creating a New Game Project](Creating-a-New-Game-Project)) |
| **Phase** | when a system runs in the frame: `INPUT`, `FIXED`, `UPDATE`, `LATE`, `RENDER` |
| **Pixels per unit** | virtual pixels in one world unit (16 by default) |
| **Prefab** | a JSON template for an entity's components |
| **R8** | Android's minifier and obfuscator, used for release builds |
| **Render layer** | a named, ordered drawing layer with a sort mode |
| **Scene** | one screen with its own world, timers, events, UI and asset group |
| **Solid** | a body that blocks actors; optionally one-way |
| **Staging tag** | an Ink tag that changes a novel's stage (`bg:`, `show:`, `music:` …) |
| **Suspend** | the platform pausing the app (minimised, home button); not game pause |
| **Template** | what `newGame` copies: `blank` or one of the four demos |
| **Trigger** | a collider that never blocks and reports enter and exit |
| **Virtual resolution** | the size the world is drawn at before scaling (320 × 180 by default) |
| **World** | the entities, components and systems of one scene |
| **World flags** | persistent per-play-through state (`door.cellar = true`) |
| **World unit** | the engine's game unit; one tile at the default scale |
| **Material** | a shader with its own values that a sprite or tile layer draws with (`Sprite.materialId`, `material` assets) |
| **Motor** | what moves a platformer body: `CollisionMotor` (kinematic) or `Box2dMotor` (in a Box2D world) |
| **Post effect** | a screen effect over the lit world image before the UI (`renderer.post()`): bloom, grading, vignette, ... |
| **Sidecar** | a level's JSON next to its map, with its look (lighting, post effects, weather), in the physics platformer |
| **Blackboard** | an AI agent's memory: typed slots declared in a layout file, written by senses, read by options and trees ([AI Behaviours](AI-Behaviours)) |
| **Option (utility AI)** | a goal an agent can pick, scored from considerations; the best option's behaviour tree runs |
| **Consideration** | one factor of an option's score: an input mapped onto 0..1 through a curve |
| **Token** | a squad-wide permit an option needs (two attackers at once, one grenade every 6 s) |
| **Routine** | a villager's day as timed entries at places, chosen by weather, weekday, season or festival |
| **Pipeline (procgen)** | a JSON list of generation steps run with a seed to make a level ([Procedural Levels](Procedural-Levels)) |
| **Cell kind** | a procgen grid value such as `floor` or `wall`, declared in the pipeline's `kinds` |
| **Connector** | a doorway rectangle on a room map's `connectors` layer, with a `side` |
| **Wang set / bitmask table** | the two ways to auto-tile: Tiled terrain data read from the TSX, or a JSON table of neighbour masks |
| **Reachability** | the movement rule (`walk`, `jump`) procgen checks and placement use to decide what a player can reach |
| **Forecast** | the weather per day slot, a pure function of seed, date and season ([Time, Weather and Seasons](Climate-Day-Weather-Seasons)) |
| **Special day** | a named calendar day (festival) that can fix the weather and change routines |
