# 06 — Time of day, weather and seasons

This chapter gives a game an in-game clock, day and night, weather and seasons with Ember2D's climate package,
`ember.climate` (F-039, tasks I-1100 to I-1160):
- a clock and calendar that game logic reads and reacts to (events for hours, parts of the day, days, seasons, years);
- daylight that drives the 2D lighting (moving sun shadows, the moon at night) or, without lighting, a colour grade;
- weather from a deterministic forecast: rain, storms with lightning and thunder, snow, fog, wind, cloud shadows;
- seasons that swap a map's tileset and change sprites.

The example is the **climate demo**, `demos/demo-climate`: one meadow with a brick house, trees, street lamps and grass.

> Status: approved by the developer on 2026-11-30.

| Dusk: lamps light, shadows lengthen | A storm | Winter: snow tiles and bare trees |
|---|---|---|
| ![Dusk in the meadow](../../wiki/images/climate-dusk.png) | ![Storm](../../wiki/images/climate-storm.png) | ![Winter](../../wiki/images/climate-winter.png) |

Run it: `gradlew :demos:demo-climate:desktop:run`. The buttons (or keys) are **Speed** (S) for the clock speed,
**Weather** (W) to force each weather type in turn and then go back to the forecast, **Season** (E) to jump to the
next season, **Day** (N) to sleep until 06:00, **Heavy** (H) for the measurement mode below, **Indoors** (I),
**Lit** (L) for the lit and unlit looks, **Save** (F5) and **Load** (F9). F3 shows the climate line; F1 opens the dev
tools with a Climate panel.

## 1. How it works
The climate is one service, `Climate`, on the context. It lives across scenes and has three parts, each usable alone:
- **`GameClock`**: time of day in game minutes (0 to 1440), the date (`day()`, `weekday()`, `season()`, `year()`), the
  part of the day (`phase()`: `NIGHT`, `DAWN`, `DAY`, `DUSK`) and a speed in game minutes per real second.
- **`Sky`**: this frame's ambient light, sun or moon, colour grade and `daylight()` (0 at night, 1 at noon), blended
  from keyframes in data.
- **`Weather`**: what it is, what it is changing to, the forecast, and the values any system can read (`wind`,
  `wetness`, `precipitation`, `fogDensity`, `lightningFlash`, `cloudShadows`).

Each frame the engine calls `climate.update(delta)` in the `UPDATE` phase, before your systems: the clock moves (with
the game's pause and time scale), then the weather, then the sky, then the **bridges** that apply it (lighting, grade,
fog, wind). Scenes create the bridges and dispose them in `exit()`; each restores what it changed.

## 2. Switch it on
```java
// the game's config
config.climate = "climate";   // the JSON assets climate.calendar, climate.sky, climate.weather
```
```json
{"id": "climate.calendar", "path": "climate/calendar.json", "type": "json", "group": "global"},
{"id": "climate.sky", "path": "climate/sky.json", "type": "json", "group": "global"},
{"id": "climate.weather", "path": "climate/weather.json", "type": "json", "group": "global"}
```
Only the calendar is required. The sky is read the first time `climate.sky()` is used (a bridge does that), and the
weather runs whenever the manifest lists it.

## 3. The clock and calendar
```json
{"version": 1, "minutesPerSecond": 6,
 "seasons": [{"name": "spring", "days": 7, "sunrise": "06:00", "sunset": "20:00"},
             {"name": "summer", "days": 7, "sunrise": "05:30", "sunset": "21:00"},
             {"name": "autumn", "days": 7, "sunrise": "06:30", "sunset": "19:00"},
             {"name": "winter", "days": 7, "sunrise": "07:30", "sunset": "17:00"}],
 "weekdays": ["mon", "tue", "wed", "thu", "fri", "sat", "sun"],
 "start": {"year": 1, "season": "spring", "day": 1, "time": "06:00"},
 "special": [{"id": "harvest_fair", "season": "autumn", "day": 4, "weather": "clear"}]}
```
- `minutesPerSecond` defaults to 1.4 (a 17-minute day); the demo uses 6. `twilightMinutes` (default 60) sets dawn and
  dusk: dawn runs from an hour before sunrise to an hour after it.
- Game logic reads the clock: `if (clock.hour() >= 22) shop.close();`
- Jumps: `clock.skipTo(6, 0)` (sleep), `clock.advanceDays(7)`, `clock.set(year, season, day, minute)`.
- **Events** (queued): `DayStarted`, `SeasonChanged`, `YearChanged`, `SpecialDay`, `HourChanged`, `DayPhaseChanged`.
  While running, every crossing fires; a jump fires each kind once with the values landed on.
  `DayStarted.daysPassed` tells daily logic how many days were lived (7 after `advanceDays(7)`, 0 after loading).
- **Real time**: `clock.setRealTime(true)` follows the device's local time, for cozy and idle games.

## 4. Day and night
`sky.json` lists keyframes; times are `sunrise`, `sunset`, `noon` (halfway between), `midnight` or `HH:MM`, with
`+N` or `-N` minutes, so each season's light follows its own sunrise and sunset.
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
 "moon": {"color": "#8ea0d8", "intensity": 0.22, "angle": 250, "elevation": 0.5, "shadowLength": 2}}
```
The sun's angle (the direction its light travels) turns from `angleAtSunrise` to `angleAtSunset` through the day, so
shadows swing; the defaults, 180 to 360, suit top-down games, and the demo's 200 to 340 suit a side view. Near dawn and
dusk the light fades out and comes back as the moon, so shadows never jump. Seasons can override the keyframes:
`"seasons": {"winter": {"keyframes": [...]}}`.

Apply it with **lighting** (the meadow), or with a **colour grade** in games without lighting:
```java
lighting = new Lighting(world, r, context.time(), new LightingSettings());
Occluders.fromTileGrid(lighting.occluders(), map.collision(), 1);   // solid tiles cast sun shadows
lighting.attach(sprites);
owned.add(new SkyLighting(climate, lighting));          // ambient, sun and moon, lightning, cloud shadows

ColorGrade grade = r.post().add(new ColorGrade());
SkyGrade skyGrade = new SkyGrade(climate, grade);       // exposure, temperature, saturation, contrast
skyGrade.darkening = 0f;                                // lit: the lightmap darkens the night; 1 for unlit games
owned.add(skyGrade);
```
The trees cast tree-shaped shadows: their prefab has a `POLYGON` occluder outlining trunk and canopy, and the scene
swaps it for a trunk-only outline in winter, when the trees are bare (`LightOccluder.points`).

Games read the sky too. The meadow's street lamps:
```java
boolean on = climate.sky().daylight() < 0.3f;
for (int i = 0; i < lamps.size; i++) {
    world().get(lamps.get(i), Light.class).enabled = on;
}
```
**Indoors**: `climate.setIndoors(true, 0.3f)` keeps the lighting environment the scene set up as the interior and
adds 30 % of the sky through the windows; precipitation and fog stay outside and the weather's sounds are muffled.

## 5. Weather
Seven types are built in: `clear`, `cloudy`, `rain`, `storm`, `snow`, `fog`, `windy`. `weather.json` sets the
forecast and adds or changes types; a type with a built-in name changes only the fields it gives.
```json
{"version": 1,
 "types": {"rain": {"sound": "sfx.rain"},
           "storm": {"sound": "sfx.rain", "lightning": {"thunderSound": "sfx.thunder"}},
           "tempest": {"inherits": "storm", "fog": {"color": "#8a90a0", "density": 0.45, "height": 0.7}}},
 "seasons": {"spring": {"chances": {"clear": 0.45, "cloudy": 0.2, "rain": 0.25, "storm": 0.05, "windy": 0.05},
                        "after": {"rain": {"rain": 0.4}}},
             "winter": {"chances": {"clear": 0.35, "cloudy": 0.2, "snow": 0.35, "fog": 0.1}}},
 "transitionMinutes": 20, "changeHours": [6, 13],
 "effects": {"rain": "fx/drop", "snow": "fx/flake", "hail": "fx/hail", "splash": "fx/splash", "bolt": "fx/bolt"}}
```
- **The forecast** has a slot from each change hour. Each slot's weather is drawn from the season's chances (`after`
  makes rain likelier after rain) by a hash of the seed and the date, so it is the same after a reload and can be read
  ahead: `weather.forecast(dayIndex)`. Call `weather.setSeed(...)` when a new game starts. Special days fix their
  weather (the harvest fair is never rainy).
- **Changes** blend over `transitionMinutes` of game time; `WeatherChanged` is queued when one starts.
- **Scripted moments**: `weather.force("storm", 5f)` and later `weather.release()`.
- **Values**: `wind(out)`, `windStrength()` (with gusts), `wetness()` (rises in rain, dries over hours),
  `precipitation()`, `fogDensity()`, `lightningFlash()`.

The effects, each a line in the scene:
```java
owned.add(climate.attachFog(r.post().add(new Fog())));   // fog merged into the grading pass
owned.add(climate.attachWind(sprites));                   // material.wind sprites sway harder and lean downwind
sprites.addLayerContent(new PrecipitationLayer(climate, context.assets(), "weather", PrecipitationLayer.DESKTOP_LIMIT));
```
- **Rain, snow and hail** are drawn over the view in one draw call (keep the `effects` regions in one atlas), slanted by
  the wind, with splashes and a lightning bolt. Put their render layer after the lighting layer so drops stay visible
  at night. The count is `maxDrops` times the density, at most 3,000 on desktop and 800 on phones; `setMaxDrops` is a
  quality setting.
- **Lightning** flashes the lighting and the grade (through `SkyLighting` and `SkyGrade`) and plays the type's thunder
  after a delay.
- **Cloud shadows** drift over the sunlight on cloudy and windy days (`"clouds": {"shadows": 0.45, "scale": 14}`).
- **Ambience loops** (`sound`) crossfade with the weather through `Audio.loop`.

## 6. Seasons
- **Tiles**: give the tileset the Tiled property `seasonal = true` and add texture assets `<tileset>_<season>` with the
  same size (the demo's `terrain_winter` and `terrain_autumn` are palette-shifted from Pixel Adventure's terrain by
  `assets-src/demo-climate/MakeClimateAssets.java`):
  ```java
  seasonalTiles = new SeasonalTiles(map, context.assets());
  seasonalTiles.apply(climate.clock().season());
  context.events().on(SeasonChanged.class, e -> seasonalTiles.apply(e.to));
  ```
  A season without a variant uses the tileset's own image.
- **Sprites**: a `Seasonal` component maps a season to a region or a palette swap, and `SeasonalSystem` applies it:
  ```json
  "Seasonal": {"regions": {"winter": "tex.tree_bare"}, "palettes": {"autumn": "tex.palette_autumn"}}
  ```
  Register it in your `ComponentSetup` with `ClimateKit.register(registry)`, so Android release builds keep it.

## 7. Saves, debugging and tools
- `climate.write(saveData)` and `climate.read(saveData)` store the clock and the weather (seed, change in progress,
  wetness). Loading announces the new date once, with `daysPassed` 0.
- **F3** adds the climate line: `Spring 1 (Mon) 22:00, night; tempest 1.00; wind 0.76 W; wet 1.00`.
- **F1 → Panels → Climate**: a time-of-day slider, speed, real time, next day, season and weather pickers, today's and
  tomorrow's forecast, indoors.
- Data errors name the file and the JSON path; the data hot-reloads, and a reload with errors keeps the old data.

## 8. What it costs (I-1160)
Heavy mode in the demo is a night storm with fog (`tempest`) at the most drops, with lighting and three lamps. It
averages the climate's CPU time per frame (the update, and the precipitation's batching) over five seconds:

| Device (dev build) | Drops | Climate update | Precipitation | Total | Target |
|---|---|---|---|---|---|
| Desktop (developer's PC) | 3,000 | 0.004 ms | 0.064 ms | 0.07 ms | — |
| API 23 emulator | 800 | 0.04 ms | 0.10 ms | 0.15 ms | under 0.3 ms |

On the emulator the frame rate is the same with heavy mode on and off (35 to 36 fps; the emulator itself held about
37 fps that day, see the Stress Lab chapter). The fog adds nothing to the post-processing pass count (one grading
pass, 0.06 ms); the lightmap with three lamps took 0.28 ms. The update allocates nothing per frame; tests check it.

## 9. Not in this chapter
- One weather per map (no regions); no puddles or snow piling up (use `wetness()` and `season()` with materials).
- Tiles don't sway in the wind; only `material.wind` sprites do.
- The RPG demo and the physics platformer do not use the climate (the developer kept existing demos unchanged;
  F-039's change notes).
