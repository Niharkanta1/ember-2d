# Time, Weather and Seasons

Package `dev.ember2d.climate` in `ember-core` (spec F-039). One service, `Climate`, gives a game an in-game clock and calendar, day and
night, a weather forecast with effects, and seasons. Everything you will want to change lives in **three JSON files**;
Java is only needed to switch effects on in a scene or to react to the clock.

| Dusk | Storm | Winter |
|---|---|---|
| ![Dusk: lamps on, long shadows](images/climate-dusk.png) | ![A storm](images/climate-storm.png) | ![Snow tiles and bare trees](images/climate-winter.png) |

Working example: `demos/demo-climate` (`gradlew :demos:demo-climate:desktop:run`). The village in `demos/demo-ai`
uses the same files to drive villagers' routines. The full walkthrough is the guide chapter
`documents/guide/06-climate.md`.

**On this page:** [How the parts fit](#how-the-parts-fit) · [Switching it on](#switching-it-on) ·
[The time system](#the-time-system) · [Seasons](#seasons) · [Weather](#weather) · [Day and night: the sky](#day-and-night-the-sky) ·
[Showing it in a scene](#showing-it-in-a-scene) · [Reacting from game code](#reacting-from-game-code) ·
[Saves, debugging, errors](#saves-debugging-and-errors) · [Checklists](#checklists)

---

## How the parts fit

```
calendar.json ──► GameClock ──(date, time, season, weekday, special day)──┐
                      │                                                   │
                      │ season + date + seed                              │
                      ▼                                                   ▼
weather.json ──► Weather (forecast → current type, blended)        sky.json ──► Sky (keyframes per season)
                      │  multiplies the sky; wind, wetness, fog,             │  ambient, sun or moon, grade,
                      │  rain/snow, lightning, sound                         │  daylight 0..1
                      └──────────────────────┬───────────────────────────────┘
                                             ▼
                     bridges in your scene: SkyLighting, SkyGrade, Fog, Wind, PrecipitationLayer, SeasonalTiles
```

- **The clock drives everything.** The engine calls `climate.update(delta)` once per frame, before your systems:
  first the clock moves, then the weather, then the sky, then the bridges apply the result.
- **The season** comes from the calendar date. It picks the weather's forecast table, the sky's keyframes, and the
  tileset and sprite variants.
- **The weather** comes from a forecast that is a pure function of the seed, the date and the season. It needs no
  saving to stay the same, and you can read it days ahead.
- **The weather changes the sky** by multiplying it: rain dims the ambient light and the sun, a storm adds lightning
  flashes. Weather never edits `sky.json`'s keyframes.
- **Special days** (festivals) are calendar entries. They can fix the weather for that day, and game code and the AI
  schedules read them.

Each part also works alone: the calendar is the only required file. Without `sky.json` there is no day and night
lighting; without `weather.json` the weather is always clear.

## Switching it on

1. In your game's config: `config.climate = "climate";`
2. Add the files to the manifest (the names come from that prefix):
   ```json
   {"id": "climate.calendar", "path": "climate/calendar.json", "type": "json", "group": "global"},
   {"id": "climate.sky", "path": "climate/sky.json", "type": "json", "group": "global"},
   {"id": "climate.weather", "path": "climate/weather.json", "type": "json", "group": "global"}
   ```
3. In a scene, `context.climate()` gives the service. It lives across scenes; your scene only adds the bridges it
   wants to show (see [Showing it in a scene](#showing-it-in-a-scene)).

Start by copying `demos/demo-climate/core/assets/climate/` and editing it.

## The time system

### `calendar.json`
```json
{"version": 1, "minutesPerSecond": 6, "twilightMinutes": 60,
 "seasons": [{"name": "spring", "days": 7, "sunrise": "06:00", "sunset": "20:00"},
             {"name": "summer", "days": 7, "sunrise": "05:30", "sunset": "21:00"},
             {"name": "autumn", "days": 7, "sunrise": "06:30", "sunset": "19:00"},
             {"name": "winter", "days": 7, "sunrise": "07:30", "sunset": "17:00"}],
 "weekdays": ["mon", "tue", "wed", "thu", "fri", "sat", "sun"],
 "start": {"year": 1, "season": "spring", "day": 1, "time": "06:00"},
 "special": [{"id": "harvest_fair", "season": "autumn", "day": 4, "weather": "clear"}]}
```

| Field | What it controls | Notes |
| --- | --- | --- |
| `minutesPerSecond` | default speed: game minutes per real second | 1.4 (default) is a 17-minute day; `clock.setSpeed` overrides it at run time |
| `twilightMinutes` | how long dawn and dusk last on each side of sunrise and sunset | default 60; drives `DayPhase` |
| `seasons` | the year, in order: name, length in days, sunrise and sunset | any number of seasons, any names |
| `weekdays` | weekday names, repeating from the start day | any count (a 5-day week works) |
| `start` | the date and time of a new game | day 1 of `start.season` is the first weekday |
| `special` | named days of the year, optionally with fixed weather | they repeat every year |

### The clock at run time (`climate.clock()`, a `GameClock`)
- **Read:** `hour()`, `minute()`, `minuteOfDay()` (0..1440), `day()` (of the season, from 1), `dayIndex()` (days since
  the start), `weekday()`, `season()`, `seasonIndex()`, `year()`, `phase()` (`NIGHT`, `DAWN`, `DAY`, `DUSK`),
  `isSpecialDay("harvest_fair")`.
- **Change speed:** `setSpeed(gameMinutesPerSecond)`. The clock follows the game's time scale and pause, so pausing
  the game stops time.
- **Jump:** `skipTo(6, 0)` (the next 06:00, for sleeping), `advanceDays(n)`, `set(year, seasonIndex, day, minute)`.
- **Real time:** `setRealTime(true)` follows the device's local clock (cozy and idle games).

### Events (queued, so handle them in the next frame like any queued event)
| Event | When | Typical use |
| --- | --- | --- |
| `HourChanged` | every in-game hour | shops open and close |
| `DayPhaseChanged` | dawn, day, dusk, night | street lamps, music |
| `DayStarted` | a new day; `daysPassed` says how many | crops grow `daysPassed` times |
| `SeasonChanged` | a new season | swap tilesets (`SeasonalTiles`) |
| `YearChanged` | a new year | ages, yearly events |
| `SpecialDay` | a special day begins | start the fair |
| `WeatherChanged` | the weather starts changing | ambience, dialogue lines |

While the clock runs, every crossing fires. A jump (skip, advance, set, load) fires each kind once with the values it
landed on. `DayStarted.daysPassed` is 7 after `advanceDays(7)` and 0 after loading a save, so daily logic can catch up
correctly.

### Changing time safely
- To **change the length of a day**, change `minutesPerSecond`. Everything that uses game minutes follows
  automatically (weather blends, wetness, AI routines). Things measured in real seconds do not change (lightning
  frequency, thunder delays).
- To **change sunrise and sunset**, edit each season's times. The sky keyframes use `sunrise` and `sunset` as anchors
  (see [the sky](#day-and-night-the-sky)), so the light follows without further edits.
- To **change the week**, edit `weekdays`. Routines that name weekdays (F-038 schedules) must use the same names;
  their loader reports names it does not know.

## Seasons

### Adding or renaming a season
A season is one entry in `calendar.json`'s `seasons`. After adding one (say `monsoon`), go through this list. Each
item that you skip has a defined fallback, so nothing breaks, but the season will look and behave like a default:

| Where | What to add | If you skip it |
| --- | --- | --- |
| `weather.json` → `seasons.monsoon` | forecast chances for the season | a load warning, and the weather is **always clear** |
| `sky.json` → `seasons.monsoon.keyframes` | optional own light curve | the base keyframes are used |
| tilesets with `seasonal = true` | a texture asset `<tileset>_monsoon` (same size as the tileset image) | the tileset's own image |
| sprites with a `Seasonal` component | `"regions": {"monsoon": ...}` or `"palettes": {...}` | the sprite's normal region |
| `special` days, AI routines (`"season"` conditions) | entries naming `monsoon` | none for that season |

Seasons follow each other in list order; `days` sets their length. Renaming a season means renaming it in every file
above. The loaders report unknown season names with the file and JSON path.

### What changes with the season
- **Weather:** `weather.json` has a forecast table per season, so summer storms and winter snow come from data.
- **Light:** each season has its own sunrise and sunset, and can have its own keyframes.
- **Tiles:** `SeasonalTiles` swaps the textures of tilesets marked `seasonal = true`:
  ```java
  seasonalTiles = new SeasonalTiles(map, context.assets());
  seasonalTiles.apply(climate.clock().season());
  context.events().on(SeasonChanged.class, e -> seasonalTiles.apply(e.to));
  ```
  The variant must have the same layout as the original image, because only the texture is swapped and every tile
  keeps its id and properties (collision stays the same). `assets-src/demo-climate/MakeClimateAssets.java` shows how
  the demo made palette-shifted variants.
- **Sprites:** the `Seasonal` component maps a season to another region or a palette swap; `SeasonalSystem` applies it.
  ```json
  "Seasonal": {"regions": {"winter": "tex.tree_bare"}, "palettes": {"autumn": "tex.palette_autumn"}}
  ```
  Register `ClimateKit.register(registry)` in your `ComponentSetup` so Android release builds keep the component.

## Weather

### `weather.json`
```json
{"version": 1,
 "types": {"rain": {"sound": "sfx.rain"},
           "storm": {"sound": "sfx.rain", "lightning": {"thunderSound": "sfx.thunder"}},
           "tempest": {"inherits": "storm", "fog": {"color": "#8a90a0", "density": 0.45, "height": 0.7}}},
 "seasons": {"spring": {"chances": {"clear": 0.45, "cloudy": 0.2, "rain": 0.25, "storm": 0.05, "windy": 0.05},
                        "after": {"rain": {"rain": 0.4}}},
             "winter": {"chances": {"clear": 0.35, "cloudy": 0.2, "snow": 0.35, "fog": 0.1}}},
 "transitionMinutes": 20, "changeHours": [6, 13],
 "wetness": {"wetPerHour": 2.0, "dryPerHour": 0.15},
 "effects": {"rain": "fx/drop", "snow": "fx/flake", "hail": "fx/hail", "splash": "fx/splash", "bolt": "fx/bolt"}}
```

### Built-in types
`clear`, `cloudy`, `rain`, `storm` (inherits `rain`), `snow`, `fog`, `windy` exist without any data. A `types` entry
with a built-in name **changes only the fields it gives** (above, `rain` only gains a sound). A new name creates a new
type, starting from `inherits` (or from nothing).

### Adding a weather type
1. Add it under `types`, usually inheriting the closest built-in type:
   ```json
   "sandstorm": {"inherits": "windy",
                 "sky": {"ambient": 0.8, "sun": 0.6, "saturation": 0.7},
                 "fog": {"color": "#c8a060", "density": 0.7, "height": 0.8},
                 "wind": {"strength": 1.0, "gusts": 0.8, "direction": 180},
                 "sound": "sfx.wind"}
   ```
2. Give it a chance in the seasons it can happen in (`seasons.<season>.chances`). A type that is not in any table only
   happens when forced.
3. Add its sound to the manifest if it has one.
4. If it uses precipitation of a new look, add the region to the atlas named in `effects`.

### Weather type fields
| Block | Fields | Effect |
| --- | --- | --- |
| `sky` | `ambient`, `sun`, `exposure`, `saturation`, `contrast` | multipliers on the sky's values (1 = unchanged) |
| `precipitation` | `kind` (`none`, `rain`, `snow`, `hail`), `density` 0..1, `angle` (degrees from vertical), `speed`, `size` | drawn by `PrecipitationLayer` |
| `fog` | `color`, `density` 0..1, `height` | applied through `Fog` in the grading pass |
| `wind` | `strength` 0..1, `gusts` 0..1, `direction` (degrees, 0 east, 90 north; omit for east or west per forecast slot) | `material.wind` sprites, precipitation slant, `weather.wind(out)` |
| `lightning` | `perMinute` (real minutes), `flash` 0..1, `thunderDelay` [min, max] seconds, `thunderSound` | flashes through `SkyLighting` and `SkyGrade` |
| `clouds` | `shadows` 0..1, `scale` (world units) | moving cloud shadows on the sunlight |
| `wetness` | 0..1 the ground tends to | `weather.wetness()`, rising and drying by `wetPerHour` and `dryPerHour` |
| `sound` | an ambience loop's asset ID | crossfades through `Audio.loop` |

### How the forecast picks the weather
- The day is cut into slots at `changeHours` (above: 06:00 and 13:00). Each slot's type is drawn from the season's
  `chances`, through a hash of the seed and the date: **the same seed and date always give the same weather**, after
  reloads too.
- `after` changes the chances depending on the previous slot's type (above: after rain, rain is 40 % likely), which
  makes wet spells.
- A special day with a `weather` fixes every slot of that day.
- A change blends over `transitionMinutes` of game time. `weather.current()`, `next()` and `blend()` describe it.

### Controlling the weather from code (`climate.weather()`)
| Call | Use |
| --- | --- |
| `force("storm", 5f)` / `release()` | scripted moments; `release` goes back to the forecast |
| `forecast(dayIndex)`, `forecast(dayIndex, slot)` | a TV weather report, crops planning |
| `setSeed(seed)` | at the start of a new game, for a different forecast per playthrough |
| `wind(out)`, `windStrength()`, `wetness()`, `precipitation()`, `fogDensity()`, `lightningFlash()` | effects and game rules |

## Day and night: the sky

`sky.json` lists **keyframes** through the day; values blend linearly between them.
```json
{"version": 1,
 "keyframes": [
   {"at": "midnight", "ambient": "#1c2448", "ambientIntensity": 0.3, "grade": {"temperature": -0.35}},
   {"at": "sunrise-60", "ambient": "#3a3f6b", "ambientIntensity": 0.38,
    "sun": {"color": "#ff9a60", "intensity": 0, "elevation": 0.1, "shadowLength": 3}},
   {"at": "noon", "ambient": "#ffffff", "ambientIntensity": 0.75,
    "sun": {"color": "#fff4e0", "intensity": 0.7, "elevation": 0.9, "shadowLength": 0.8}},
   {"at": "sunset+60", "ambient": "#3a3060", "ambientIntensity": 0.38,
    "sun": {"color": "#ff6040", "intensity": 0, "elevation": 0.1, "shadowLength": 3}}],
 "sun": {"angleAtSunrise": 200, "angleAtSunset": 340},
 "moon": {"color": "#8ea0d8", "intensity": 0.22, "angle": 250, "elevation": 0.5, "shadowLength": 2},
 "seasons": {"winter": {"keyframes": [ ... ]}}}
```
- **Times** are `sunrise`, `sunset`, `noon` (halfway between them), `midnight` or `HH:MM`, with `+N` or `-N` minutes.
  Anchoring keyframes to `sunrise` and `sunset` means each season's light follows its own day length. Fixed `HH:MM`
  times stay put when seasons change.
- **Values:** `ambient` colour and `ambientIntensity`; `sun` colour, intensity, elevation and shadow length; `grade`
  (`exposure`, `temperature`, `saturation`, `contrast`) for the colour grade.
- **The sun's direction** turns from `angleAtSunrise` to `angleAtSunset`, so shadows swing through the day. 180 to 360
  suits top-down games; the demo's 200 to 340 suits a side view. At night the `moon` takes over.
- `climate.sky().daylight()` (0 at night, 1 at noon) is the simplest value for game logic.

## Showing it in a scene
The climate computes values; **bridges** put them on screen. Create the ones your scene needs in `enter()` and dispose
them in `exit()`; each one restores what it changed.
```java
owned.add(new SkyLighting(climate, lighting));            // with 2D lighting: ambient, sun or moon, lightning, clouds
SkyGrade grade = new SkyGrade(climate, r.post().add(new ColorGrade()));
grade.darkening = 0f;                                     // 0 when lighting darkens the night, 1 in unlit games
owned.add(grade);
owned.add(climate.attachFog(r.post().add(new Fog())));   // fog from the weather
owned.add(climate.attachWind(sprites));                   // material.wind sprites sway with the wind
sprites.addLayerContent(new PrecipitationLayer(climate, context.assets(), "weather", PrecipitationLayer.DESKTOP_LIMIT));
```
- Put the precipitation's render layer after the lighting layer, or drops vanish at night.
- On phones use `PrecipitationLayer.MOBILE_LIMIT` (800 drops) or lower.
- Interiors: `climate.setIndoors(true, 0.3f)` keeps your interior lighting, lets 30 % of the sky in through windows,
  hides precipitation and fog, and muffles the weather's sounds.

## Reacting from game code
```java
// read every frame
boolean lampsOn = climate.sky().daylight() < 0.3f;
boolean muddy = climate.weather().wetness() > 0.6f;

// or react to changes
context.events().on(DayStarted.class, e -> crops.grow(e.daysPassed));
context.events().on(SeasonChanged.class, e -> seasonalTiles.apply(e.to));
context.events().on(WeatherChanged.class, e -> LOG.info("weather: " + e.to));
```
AI routines (F-038, see [AI Behaviours](AI-Behaviours)) read the same clock, weather, weekday and special days through
`ScheduleClock`, so villagers go inside when it rains with no extra code.

## Saves, debugging and errors
- **Saves:** `climate.write(saveData)` and `climate.read(saveData)` store the clock and the weather state (seed,
  change in progress, wetness). Loading announces the date once, with `daysPassed` 0.
- **F3** (dev builds) shows the climate line: `Spring 1 (Mon) 22:00, night; tempest 1.00; wind 0.76 W; wet 1.00`.
- **F1 → Panels → Climate:** time-of-day slider, speed, real time, next day, season and weather pickers, today's and
  tomorrow's forecast, indoors. Use it to check every season and weather without waiting.
- **Errors:** every problem in the three files is reported with the file and JSON path (unknown seasons, unknown
  weather types in `chances` or `after`, keyframe times out of order). The files hot-reload in dev builds; a reload
  with errors keeps the old data and logs why.
- **Cost:** the climate update allocates nothing per frame (tested). Measured: 0.15 ms per frame on the API 23
  emulator with a night storm, fog and 800 drops.

## Checklists

**Add a weather type:** `types` entry (with `inherits`) → chances in the seasons where it can happen → sound and
effect regions in the manifest and atlas → try it with F1 → Climate → weather picker.

**Change how often it rains:** edit `seasons.<season>.chances` (they need not add up to 1; they are weights) and
`after` for spells. Changes take effect for slots not yet reached; `setSeed` reshuffles.

**Add a season:** calendar entry → weather `seasons` table (or it is always clear) → optional sky keyframes, tileset
variants, `Seasonal` regions → check routines and special days that name seasons.

**Make days longer:** `minutesPerSecond` in the calendar (or `clock.setSpeed` from code).

**Add a festival:** a `special` entry (with `weather` to keep it dry) → react to `SpecialDay` or
`clock.isSpecialDay(id)` → AI routines can use `"when": {"festival": "<id>"}`.
