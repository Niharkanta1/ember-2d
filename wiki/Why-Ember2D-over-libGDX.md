# Why Ember2D, not plain libGDX

Ember2D is **built on libGDX**, not instead of it. libGDX gives you a cross-platform window, OpenGL, a sprite batch,
audio, input, asset loading and a lot of well-made pieces. What it does not give you is a game: the loop structure,
entities, scenes, levels, saves, menus, debugging tools and genre gameplay are left to you. Ember2D is that missing
layer, done once, tested, and shared by every game you make.

This page explains what you get, what it costs, and when plain libGDX is still the better choice.

## The short answer

| You get from plain libGDX | Ember2D adds on top |
| --- | --- |
| `ApplicationListener` with one `render()` call per frame | A fixed-step game loop with render interpolation, phases (input, fixed, update, late, render), pause and time scale |
| Nothing for game objects | An ECS (entities, components, systems, families), prefabs from JSON, typed events |
| `Screen` | Scenes with a stack, transitions, preloading and per-scene asset groups |
| `AssetManager` with file paths | Asset IDs from a generated manifest, groups, hot reload in dev builds, validation that names the file and field |
| Raw input polling and processors | Input actions and axes from JSON (keyboard, mouse, touch, gamepad), contexts, on-screen touch controls |
| `SpriteBatch`, `OrthographicCamera` | Layers with sorting, a pixel-perfect virtual resolution, a camera rig (follow, bounds, shake, zoom), sprite materials, 2D lighting and shadows, post-processing |
| Tiled map loaders | Tiled levels whose objects spawn prefabs, collision from tiles, Tiled custom types generated from your components |
| Scene2D | A pixel UI skin, keyboard and gamepad menus (`MenuList`), safe-area handling on phones |
| Box2D bindings | Box2D as components (`RigidBody`, joints, ropes, water, breakables), a platformer hero on Box2D |
| Preferences | Save slots, global settings and world flags, versioned and validated |
| Nothing for debugging | An F3 overlay (frame time, phase times, render calls, entities), collision and physics views, Dear ImGui dev tools, crash logs |
| Gradle setup per project | `./gradlew newGame` creates a desktop + Android project; Construo desktop packages and Android AAB builds are wired in |
| No gameplay | Genre kits: platformer, top-down shooter and RPG, bullet hell, visual novel (Ink), and shared health, damage, triggers, spawners and pools |

All of it works on **desktop and Android** from one code base, and every change is required to keep the Android build
working ([Design Principles](Design-Principles)).

## Evidence, not claims

**A finished libGDX game, ported.** *Gold in Shadows* was first written as a standalone libGDX game. It had about
**10,300 lines of Java, most of them engine code**: an animation player and tweens, a fixed-step clock and signals,
grid path finding, a collision world, a vision renderer, a menu framework and a settings store. On Ember2D it keeps
all of the game (its rules, values and art) and **none of that engine code**, and it is about **3,000 lines**
([Gold in Shadows guide](Guide-Gold-in-Shadows)).

**Six complete demos** (platformer, shooter with a bullet-hell boss, RPG, visual novel, physics platformer, the port)
are built only on public APIs, with desktop and Android launchers.

**Measured performance.** The [Stress Lab](Performance-and-Stress-Lab) puts the engine under load on one screen at
60 fps (desktop, RTX 4070, release build):

| Load | Holds 60 fps up to |
| --- | --- |
| Box2D bodies (2,400 with four shadowed lights and post-processing) | 2,550 |
| Animated sprites | 123,891 |
| Bullets | 263,100 |
| Particle effects | 9,457 |
| Entities with three logic systems | 385,000 |

**Tested.** The build runs over 900 automated tests, including architecture rules (module boundaries, no genre code in
the engine), headless smoke tests of demo levels, and no-allocation tests for hot paths.

## What it costs

Being honest about the trade-offs:

- **Speed against a bare loop.** The Stress Lab draws the same animated sprites both ways. Plain arrays and a bare
  `SpriteBatch` reached about **962,000** sprites; the engine's path (components, animation clips, layers, sorting)
  reached about **124,000**, roughly eight times less. For almost every 2D game that is far beyond what one screen
  needs, but if your game *is* a million sprites, write that part as a custom layer (Ember2D lets you draw raw libGDX
  inside its layers, the way the baseline does).
- **Conventions.** Ember2D is opinionated: scenes, phases, components, data files, asset IDs. You get the most from it
  by following them. You can always drop to libGDX where it has no opinion (libGDX types such as `Vector2`, `Batch`
  and `TextureRegion` are part of its API on purpose).
- **Not every platform.** Desktop and Android are supported; iOS and web are not committed.
- **Young.** Phone numbers for the Stress Lab are still to be measured on a real device, and some findings are open
  (particles cost one draw call per effect; the sprite path will be profiled). The specs record what is and is not
  verified.

## When to choose plain libGDX

- You are building your **own engine**, or you want full control over every frame.
- Your game is a **single special case** where a generic layer only gets in the way: a million-particle toy, a custom
  renderer, a 3D game.
- You need a **platform Ember2D does not ship** (iOS, HTML5 with TeaVM or GWT).
- The game is **tiny** (a game-jam prototype in one class) and you do not need saves, menus, scenes or levels.

## When to choose Ember2D

- You want to make a **2D game for desktop and Android** without writing the loop, entities, scenes, saves, menus and
  tooling first.
- Your game fits, or is close to, a **genre kit**: platformer, top-down shooter or RPG, bullet hell, visual novel.
- You want **designers to work in data** (Tiled levels, JSON prefabs and patterns, Ink stories) with hot reload,
  instead of in Java.
- You want **debugging and measuring built in**: the F3 overlay, dev tools, crash logs and the Stress Lab.
- You **already know libGDX**: everything you know carries over, and Ember2D never hides it.

## See also
- [Design Principles](Design-Principles): an integration layer, not a new engine
- [Architecture Overview](Architecture-Overview)
- [Performance and the Stress Lab](Performance-and-Stress-Lab)
- [Getting Started](Getting-Started)
