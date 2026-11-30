# F-039 — Time of day, weather and seasons

- Status: Implemented (guide chapter approved by the developer 2026-11-30) (approved by the developer 2026-11-30 with the recommended answers; decisions at the end).
  I-1100 to I-1160 done 2026-11-30 (change notes and measured results at the end; I-1150 changed by the developer;
  acceptance 5 not done)
- Phase: 6 (adopted extras)
- Module / package: `ember-core`, new package `dev.ember2d.climate` (`ember.climate`); the lighting bridge in
  `ember.light`; dev-tools panel in `ember-devtools`
- Depends on: F-002 (time), F-019 (events), F-013 (saves), F-004 (rendering, layers), F-031 (lighting environment and
  the sun), F-034 (post-processing: grade, fog), F-035 (wind material), F-026 (palette swap), F-009 (tilemaps),
  F-011 (audio), F-014 (overlay)
- Tasks: I-1100 to I-1160 (approved, not started; listed at the end)
- Architecture: rule 4c for `ember.climate` and the extension of rule 4b (approved 2026-11-30); the physics
  platformer demo's `WeatherSystem` is extracted (ADR-018)

## Goal
A natural day, weather and seasons that any game in any kit can switch on with a few lines and tune in data:
- an in-game **clock and calendar** (minutes, hours, days, weekdays, seasons, years) that game logic, AI routines
  (F-038), shops, crops and quests can read and react to;
- **daylight** that moves through dawn, day, dusk and night, driving the 2D lighting's ambient light and sun, or a
  colour grade in games without lighting;
- **weather** that changes believably (clear, cloudy, rain, storm, snow, fog, wind) with rain and snow, lightning,
  wind that sways sprites, and fog;
- **seasons** that change the look of maps and sprites, and the odds of each weather.

## Scope
**1. Clock and calendar (`GameClock`, `Calendar`).**
- Time of day in game minutes (0 to 1440), day, weekday, season, year; a running total for timers.
- **Speed** in game minutes per real second (default 1.4, a 17-minute day as in farming sims), changeable at run
  time. Runs on game time: stops with the game's pause, follows its time scale.
- **Real-time mode** (optional): the clock follows the device's local time, for cozy and idle games.
- **Calendar** from data: days per season, season names, weekday names, start date, special days (festivals) by
  date.
- `set(...)`, `skipTo(hour)` (for sleeping), `advanceDays(n)`.
- **Events:** `HourChanged`, `DayPhaseChanged` (night, dawn, day, dusk), `DayStarted`, `SeasonChanged`,
  `YearChanged`, `SpecialDay`. Events fire once per change, also when time jumps.

**2. Sky and daylight (`Sky`, `DayCycle`).**
- **Sunrise and sunset per season** from data (for example, winter 07:30 to 17:00, summer 05:30 to 21:00).
- **Keyframes** relative to those times ("sunrise - 1h", "sunrise", "noon", "sunset", "sunset + 1h", "midnight"),
  each giving: ambient colour and intensity, sun colour, intensity, angle, elevation and shadow length, and the grade
  (exposure, temperature, saturation). Values blend smoothly between keyframes.
- **The sun moves:** its angle turns from east to west through the day, so shadows (F-031 directional shadows)
  swing and lengthen at dusk. At night a dim, cool **moon** takes over the directional light.
- **Weather modifies the sky** (overcast dims the sun and desaturates; storms darken; fog lowers contrast).
- **Applying it:**
  - with lighting (F-031): `SkyLighting` in `ember.light` drives `LightingEnvironment` each frame;
  - without lighting: `SkyGrade` drives a `ColorGrade` (exposure, temperature, tint), so unlit games still get
    day and night;
  - both read the same `Sky` values, which games can also read (to switch on street lamps at dusk, for example).
- **Indoors:** a scene marked indoors keeps a fixed interior light and receives only a dimmed share of the sky
  (through windows: an optional factor), and no precipitation.

**3. Weather (`Weather`, `WeatherType`).**
- **Types from data:** each has sky modifiers, precipitation (none, rain, snow, hail; density, angle, speed, size),
  fog (colour, density, height), wind (strength, gustiness), lightning (rate, flash strength, thunder delay),
  wetness and an ambient sound loop. Built-in set: clear, cloudy, rain, storm, snow, fog, windy; games add their own
  (sandstorm, ash, blossom petals).
- **Changes:** a daily forecast from per-season probabilities and a transition table (rain is likelier after
  clouds), **deterministic from the save's seed and the date**, so a day's weather is the same after a reload and can
  be forecast (a TV in the house, an almanac). Optional changes within the day at set hours.
- **Transitions** blend over time (default 20 game minutes): rain fades in, the sky darkens gradually.
- **Overrides:** `force(type)` for scripted moments; special days can fix the weather (a festival is never rainy).
- **Published values** any system can read: `wind()` (direction and strength, gusts), `wetness()` (rises in rain,
  dries over hours), `precipitation()`, `fogDensity()`, `lightningFlash()`.
- **Effects:**
  - **Precipitation layer:** screen-space rain streaks and snowflakes, allocation-free, up to a quality-dependent
    count (desktop 3,000, mobile 800), slanted by wind; optional splashes; snow drifts slower and sways.
  - **Lightning:** a flash on the ambient light and grade, an optional bolt sprite, thunder after a delay.
  - **Fog:** a new `Fog` post effect (colour, density, slowly moving noise), drawn before the UI.
  - **Wind:** sets the strength of the wind material (F-035) on swaying sprites and tiles, and the angle of rain.
  - **Audio:** loops per weather crossfaded through F-011; muffled indoors.
  - **Cloud shadows** (optional): a soft, scrolling shadow texture multiplied into the lightmap on sunny-cloudy days.

**4. Seasons.**
- `SeasonChanged` event and the season's sky and weather tables.
- **Seasonal tilesets:** a tileset can have variants per season with the same layout (for example `terrain`,
  `terrain_winter`); `SeasonalTiles` swaps the texture behind the map's tiles when the season changes, so one Tiled
  map serves all seasons.
- **Seasonal sprites:** a `Seasonal` component maps season to region ID or palette ID (palette swap, F-026) for
  trees, bushes and characters' clothes.
- **Seasonal spawns** are left to games and kits (the season is readable; for example, F-038 routines and prefabs
  with season conditions).

**5. Saving and debugging.**
- `Climate.write(SaveData)` and `read(SaveData)`: clock, weather state, forecast seed, wetness; versioned.
- **F3 overlay:** "Spring 12 (Tue) 14:32, day; rain 0.70; wind 0.30 E; wet 0.55".
- **Dev tools (F1):** a time scrubber, speed, weather picker, season picker and a "next day" button.

**6. Bringing it together: `Climate`.**
One service on the context that owns the clock, sky and weather, updates them in order each frame, and offers
`attach(...)` helpers for lighting, grade, precipitation and fog. Every part also works alone (a game can use only
the clock).

**Demos (game-driven):** the RPG town gets the full system (day and night, all weather, seasons with a seasonal
tileset); the physics platformer's levels use the extracted weather (replacing their own `WeatherSystem`, same look);
the village scene of F-038 runs on it. The Stress Lab gets a "weather" option on its lit scene.

## Non-goals
- A physical sky model (scattering, latitude, real sun positions); keyframes are designed, not simulated.
- Volumetric clouds, puddle reflections, snow accumulating on tiles (games can use `wetness()` and `season()` with
  materials and tilesets to fake them).
- Weather that differs between places on one map (regions); one weather per map (indoor maps opt out).
- Farming, crops, shops and festivals themselves: they read the clock; they are not part of this spec.

## User-facing behaviour
- Starting the RPG demo at 06:00 in spring: dawn light is low and warm, long shadows point west; by noon the light is
  white and shadows short; at 19:30 the sky turns orange, street lamps light at dusk; at night the moon gives a cool,
  dim light.
- Next morning the forecast says rain: clouds darken the sky over twenty minutes, rain slants with the wind, grass
  and trees sway harder, the ground gets wet; at 15:00 a storm brings lightning and thunder.
- On the first day of winter the map's grass turns to snow (seasonal tileset), trees lose their leaves (seasonal
  sprites) and snow falls more often.
- Going indoors, the rain sound muffles and the light through windows follows the sky.

## API sketch
Package `dev.ember2d.climate` (`@PublicApi`) unless noted.

```java
public final class Climate {                              // the service; context.climate() via EngineConfig.climate
    public Climate(ClimateSettings settings, Assets assets, EventBus events, Time time);
    public GameClock clock();
    public Sky sky();
    public Weather weather();
    public void update(float delta);                     // called by the engine before UPDATE systems
    public void setIndoors(boolean indoors, float windowLight);
    public void write(SaveData data);
    public void read(SaveData data);
}

public final class GameClock {
    public float minuteOfDay();                          // 0..1440
    public int hour(); public int minute();
    public int day();                                    // day of season, 1-based
    public int dayIndex();                               // days since the start, 0-based
    public String weekday(); public String season(); public int seasonIndex(); public int year();
    public DayPhase phase();                             // NIGHT, DAWN, DAY, DUSK
    public float speed(); public void setSpeed(float gameMinutesPerSecond);
    public void set(int year, int seasonIndex, int day, float minuteOfDay);
    public void skipTo(int hour, int minute);            // forward, into the next day if needed
    public void advanceDays(int days);
    public void setRealTime(boolean followDeviceClock);
    public boolean isSpecialDay(String id);
}
public enum DayPhase { NIGHT, DAWN, DAY, DUSK }

public final class Sky {                                 // read-only values for this frame
    public Color ambient(); public float ambientIntensity();
    public DirectionalLightValues sun();                 // colour, intensity, angle, elevation, shadow length
    public float exposure(); public float temperature(); public float saturation();
    public float daylight();                             // 0 night .. 1 noon, for lamps and AI
}

public final class Weather {
    public String current(); public String next(); public float blend();   // 0..1 towards next while changing
    public String forecast(int dayIndex);                // deterministic
    public void force(String type, float transitionMinutes);
    public void release();                               // back to the forecast
    public Vector2 wind(Vector2 out); public float windStrength();
    public float wetness(); public float precipitation(); public float fogDensity();
    public float lightningFlash();                       // 0..1 this frame
}

public final class PrecipitationLayer implements LayerContent {   // screen-space rain and snow
    public PrecipitationLayer(Climate climate, Assets assets, String layer, int maxDrops);
}
public final class SeasonalTiles {                       // swap tileset textures by season
    public SeasonalTiles(TileMap map, Assets assets);
    public void apply(String season);
}
public final class Seasonal { public final ObjectMap<String, String> regions = new ObjectMap<>();
                              public final ObjectMap<String, String> palettes = new ObjectMap<>(); }   // component
public final class SeasonalSystem extends EntitySystem { }

// events
public final class HourChanged { public int hour; }
public final class DayPhaseChanged { public DayPhase from, to; }
public final class DayStarted { public int dayIndex; }
public final class SeasonChanged { public String from, to; }
public final class WeatherChanged { public String from, to; }
public final class SpecialDay { public String id; }

// ember.light: the bridge (light may depend on climate, rule 4b extended)
public final class SkyLighting {
    public SkyLighting(Climate climate, Lighting lighting);   // drives environment(): ambient, sun/moon, flashes
}
// ember.render.post: two new effects
public final class Fog extends GradeEffect { public final Color color; public float density, noiseScale, speed; }
public final class SkyGrade { public SkyGrade(Climate climate, ColorGrade grade); }   // unlit games
```

## Data model
- **`climate/calendar.json`:**
  ```json
  {"version": 1, "minutesPerSecond": 1.4,
   "seasons": [{"name": "spring", "days": 28, "sunrise": "06:00", "sunset": "20:00"},
               {"name": "summer", "days": 28, "sunrise": "05:30", "sunset": "21:00"},
               {"name": "autumn", "days": 28, "sunrise": "06:30", "sunset": "19:00"},
               {"name": "winter", "days": 28, "sunrise": "07:30", "sunset": "17:00"}],
   "weekdays": ["mon", "tue", "wed", "thu", "fri", "sat", "sun"],
   "start": {"year": 1, "season": "spring", "day": 1, "time": "06:00"},
   "special": [{"id": "spring_market", "season": "spring", "day": 13, "weather": "clear"}]}
  ```
- **`climate/sky.json`:** keyframes `{"at": "sunrise-60", "ambient": "#3a3f6b", "ambientIntensity": 0.35,
  "sun": {"color": "#ffb070", "intensity": 0.3, "elevation": 0.1, "shadowLength": 3.0}, "grade": {"temperature":
  0.3}}`; the moon as its own block; per-season overrides optional.
- **`climate/weather.json`:**
  ```json
  {"version": 1,
   "types": {
     "clear":  {},
     "rain":   {"sky": {"ambient": 0.7, "sun": 0.3, "saturation": 0.85},
                "precipitation": {"kind": "rain", "density": 0.6, "angle": 12, "speed": 22},
                "wind": {"strength": 0.35, "gusts": 0.3}, "wetness": 1.0, "sound": "sfx.rain_loop"},
     "storm":  {"inherits": "rain", "precipitation": {"density": 1.0, "angle": 25},
                "lightning": {"perMinute": 4, "flash": 0.9, "thunderDelay": [0.5, 3.0]}}},
   "seasons": {"spring": {"chances": {"clear": 0.5, "cloudy": 0.2, "rain": 0.25, "storm": 0.05},
                          "after": {"rain": {"rain": 0.4}}},
               "winter": {"chances": {"clear": 0.4, "cloudy": 0.2, "snow": 0.35, "fog": 0.05}}},
   "transitionMinutes": 20, "changeHours": [6, 13]}
  ```
- **Tiled:** tileset property `seasonal` = `true`; variants are asset IDs `<tileset>_<season>` with the same size.
- **Saves:** `climate.version`, time, weather current/next/blend, forced, seed, wetness.

## Dependencies
- `ember.climate` may depend on `ember.core`, `event`, `assets`, `data`, `save`, `render` (layers, post effects),
  `tilemap` and `audio`; nothing but `ember.app` and `ember.light` depends on it (new rule 4c; rule 4b gains
  "`ember.light` may depend on `ember.climate`").
- No new third-party library. Everything is libGDX and engine code.
- `ember-devtools` gets the climate panel (desktop dev builds only).

## Lifecycle/resource ownership
- `Climate` is created by the engine when `EngineConfig.climate` names its data (null = off) and lives across scenes;
  scenes attach and detach the visual parts (`SkyLighting`, `SkyGrade`, `PrecipitationLayer`, `Fog`), which they own
  and dispose in `exit()` like lighting and post effects.
- The precipitation layer owns one small texture region set and preallocated particle arrays.
- Weather sound loops are started and stopped through the audio service; the climate owns the handles.
- Seasonal tile swaps keep the original textures referenced (asset manager); no textures are created at run time.

## Error handling
- Data validation lists every problem with file and path: unknown seasons, keyframes out of order, chances not
  summing to 1 (normalised with a warning), unknown sound or texture IDs, a seasonal variant with a different size.
- A missing seasonal variant keeps the base tileset and logs once.
- Clock jumps (skip, load) fire each crossed event once, in order, never thousands of minute events.
- Real-time mode handles device clock changes (time zone, daylight saving) by snapping, with `DayStarted` if a day
  boundary was crossed.

## Performance considerations
- The clock, sky and weather cost microseconds per frame (a few keyframe blends).
- Precipitation: one batch draw call for all drops (one texture), positions in float arrays, wrapping in screen space;
  counts scale with the quality setting.
- Fog is one fullscreen pass, merged with the grade pass when possible (F-034 merges grade effects).
- Lightning and sky changes write the existing lighting environment; no new passes.
- **Targets:** under 0.3 ms per frame on the API 23 emulator with heavy rain, fog and lighting on (measured with the
  Stress Lab's phase timing).

## Worked example
```java
// EngineConfig
config.climate = "climate";          // loads climate/calendar.json, sky.json, weather.json

// scene enter (a lit outdoor map)
Climate climate = context.climate();
new SkyLighting(climate, lighting);                                 // day, night, weather on the lightmap
sprites.addLayerContent(new PrecipitationLayer(climate, context.assets(), "weather", 2000));
context.renderer().post().add(new Fog());                           // follows the weather's fog density
new SeasonalTiles(map, context.assets()).apply(climate.clock().season());
context.events().on(SeasonChanged.class, e -> seasonal.apply(e.to));
context.events().on(DayPhaseChanged.class, e -> lamps.setOn(e.to == DayPhase.DUSK || e.to == DayPhase.NIGHT));

// game logic
if (climate.clock().hour() >= 22) shop.close();
if (climate.weather().wetness() > 0.5f) crops.water();
climate.clock().skipTo(6, 0);                                       // the player sleeps
```

## Acceptance criteria
1. A full in-game day in the RPG demo shows dawn, day, dusk and night with moving sun shadows, on desktop and the
   API 23 emulator, in a lit map and in an unlit map (grade only).
2. Weather follows the forecast, is identical after save and reload, blends smoothly, and shows rain, storm with
   lightning and thunder, snow, fog and wind swaying the wind material.
3. Changing season swaps a seasonal tileset and seasonal sprites without reloading the map.
4. Clock events fire exactly once per crossing, including skips and loads (tests).
5. The physics platformer's levels look the same with the extracted weather as with their own `WeatherSystem`
   (screenshots compared), and that class is removed from the demo.
6. Performance targets above are met, or the measured cost and its cause are reported.
7. Every data error is reported with file and path; the climate data hot-reloads.

## Tests
- Unit: calendar arithmetic (season and year rollover, weekdays), clock speed and pause, skip and jump events,
  real-time mode with a fake clock, keyframe blending and sunrise per season, forecast determinism and distribution
  (10,000 days against the chances), transitions, wetness drying, save round trip, data validation.
- Rendering (headless with a recording GL, like the lighting tests): precipitation draws one call; fog uniforms;
  seasonal tiles swap regions.
- Allocation: climate update and precipitation update allocate nothing after warm-up.
- Architecture: the new rule 4c.
- Manual: RPG demo day, weather and seasons on desktop and the emulator; physics platformer comparison.

## Decisions (approved by the developer, 2026-11-30)
1. **Location:** `ember-core`, package `ember.climate`, with the lighting bridge `SkyLighting` in `ember.light`
   (new architecture rule 4c; rule 4b allows `ember.light` to use `ember.climate`).
2. **Clock speed default:** 1.4 game minutes per real second (a 17-minute day); games set their own, and real-time
   mode follows the device clock.
3. **Seasonal art:** the demo's winter tileset variant is made by palette-shifting the existing tileset (no new art
   pack).
4. **Extraction:** the physics platformer's `WeatherSystem` is generalised into this package and removed from the demo
   (acceptance 5).

## Risks
1. Night darkness must stay playable; the demo's keyframes need tuning on a phone screen.
2. A palette-shifted winter tileset may look flat; it is a demo asset and can be replaced by real art later.

## Tasks (approved; not started)
- **I-1100** Clock and calendar, events, saves, real-time mode, F3 line
- **I-1110** Sky: keyframes, sunrise and sunset per season, sun and moon; `SkyLighting`, `SkyGrade`
- **I-1120** Weather: types, forecast, transitions, overrides, published values, audio loops
- **I-1130** Effects: precipitation layer, lightning, `Fog` post effect, wind into the wind material
- **I-1140** Seasons: seasonal tiles and sprites
- **I-1150** Extraction of the physics platformer's weather; the RPG demo's day, weather and seasons; dev-tools panel
- **I-1160** Measurements (Stress Lab weather option), guide chapter and wiki page

## Change notes (I-1100, 2026-11-30; plan approved by the developer)
Details the sections above left open, and what the code adds:
1. **Day phases:** with a twilight T (calendar `"twilightMinutes"`, default 60): `DAWN` from sunrise - T to sunrise + T,
   `DAY` to sunset - T, `DUSK` to sunset + T, `NIGHT` otherwise. The data is checked so the four bounds stay inside
   the day and in order.
2. **Events:** `YearChanged` (`from`, `to`) is added to the API sketch's events. Order when several change at once:
   `DayStarted`, `SeasonChanged`, `YearChanged`, `SpecialDay`, `HourChanged`, `DayPhaseChanged`. While running, every
   crossing fires; a jump (`skipTo`, `advanceDays`, `set`, loading, a real-time snap, or one frame moving more than a
   day) fires each kind at most once with the values landed on.
3. **`DayStarted.daysPassed`** (new field): days lived to get here (1 at midnight, n after `advanceDays(n)` or a skip
   across n midnights); 0 when the date was set rather than lived (`set`, loading, a backwards device clock).
4. **Real-time mode:** follows the device's local time (time zone and daylight saving included) whether or not the game
   is paused; the date moves with the device's date from the day it was turned on. A device clock change of more than
   2 minutes, or any step back, snaps as a jump.
5. **Data and service:** `EngineConfig.climate` is the asset ID prefix (`"climate"` gives the JSON asset
   `climate.calendar`; `climate.sky` and `climate.weather` come with I-1110 and I-1120). The data is read on first use
   and again after a hot reload; a reload with errors is logged and the previous calendar kept. `ClimateSettings`
   holds the asset IDs; `ClimateDataException` lists every problem with file and JSON path. `context.hasClimate()`
   tells whether it is on. The calendar's start date is the first weekday.
6. **Saves:** `Climate.write/read` use a versioned `climate` entry (`version` 1) with a versioned `clock` child
   (day index, minute, speed, real-time flag and anchor). A save without a `climate` entry leaves the climate as it is.
7. **Allocation:** the clock allocates nothing per frame; only its rare event objects are allocated (measured: under
   64 KB over 100,000 frames at 30 game minutes per second, about 1,000 events).
8. **`GameClock` additions:** `calendar()`, `weekdayIndex()`, `totalMinutes()` (the running total for timers),
   `isRealTime()`, `describe(StringBuilder)`.

## Change notes (I-1110, 2026-11-30; plan approved by the developer)
1. **`SkyGrade` is in `ember.climate`, not `ember.render.post`:** it reads the climate, and `ember.render` may not depend
   on `ember.climate` (rule 4c; the other way round would be a cycle). `Fog` (I-1130) needs no climate type and stays
   in `ember.render.post`.
2. **Keyframe times:** `sunrise`, `sunset`, `noon` (halfway between sunrise and sunset), `midnight` or `HH:MM`, with an
   optional `+N` or `-N` minutes (spaces allowed). They must be in time order within the day for every season; after
   the last keyframe values blend to the first across midnight. Blending is linear. Keyframe fields other than
   `at`, `ambient` and `ambientIntensity` are optional (sun colour white, intensity 0, elevation 0.6, shadow length 1;
   grade exposure 1, temperature 0, saturation 1). Per-season `"seasons": {"winter": {"keyframes": [...]}}` replace
   the keyframes for that season.
3. **Sun and moon:** the sun's angle (the lighting's direction of travel) moves linearly from `sun.angleAtSunrise`
   (default 180) to `sun.angleAtSunset` (default 360) between sunrise and sunset. With a `moon` block (colour,
   intensity, angle, elevation, shadow length), the directional light fades out and switches to the moon where
   `daylight()` is 0.1 (half of a 0.2 handover band), so the angle never jumps while the light is visible.
   `DirectionalLightValues.moon` says which one is lit.
4. **`daylight()`** is `sin(pi x)` over the lit part of the day (sunrise - twilight to sunset + twilight): 0 at night,
   1 at noon.
5. **Applying:** a new `ClimateListener` interface (`Climate.addListener/removeListener`) is told after each update;
   `SkyLighting` and `SkyGrade` are listeners, `Disposable`, and restore what they changed when disposed. `SkyGrade`
   scales exposure by the sky's light level (ambient plus sun or moon by luminance, at most 1) times its `darkening`
   field (default 1; 0 for lit games that want only the colour).
6. **Indoors:** `Climate.setIndoors(indoors, windowLight)` and `isIndoors()`; `Sky.indoors()` and `windowLight()`.
   `SkyLighting` treats the environment as it was when created as the interior light and adds `windowLight` of the
   sky's ambient; the interior's directional light stays. `SkyGrade` indoors darkens only by the window's share.
7. **Data:** `ClimateSettings` gains the `sky` asset ID (`<prefix>.sky`). The sky's data is read on the first
   `climate.sky()` call, so games that use only the clock need no `sky.json`; calendar and sky reload together, and a
   reload with errors in either keeps both as they were.
8. **Allocation:** sky updates and both bridges allocate nothing per frame (test over 20,000 frames: under 32 KB, all of
   it the clock's rare events).

## Change notes (I-1120, 2026-11-30; plan approved by the developer)
1. **Built-in types** live in code (`clear`, `cloudy`, `rain`, `storm`, `snow`, `fog`, `windy`); a type in
   `weather.json` with a built-in name changes only the fields it gives, and new names add types. `inherits` chains
   are followed field by field (cycles and unknown parents are errors). Extra fields beyond the data model: sky
   `exposure` and `contrast` multipliers, `precipitation.size`, `wind.direction` (degrees; without it each forecast
   slot blows east or west, from the seed) and `lightning.thunderSound`.
2. **Forecast slots:** the day is split at `changeHours` (default `[6]`); a time before the first change hour belongs
   to the previous day's last slot. Each slot's weather is drawn with `hash(seed, slot)` along a chain that starts
   eight slots back, so any slot costs the same and is fixed by the seed and the date. Neighbouring slots follow the
   `after` table statistically (measured: rain after rain 0.40 against 0.25 otherwise in the fixture), not strictly,
   because each slot's chain starts fresh. `forecast(dayIndex)` is the day's first slot; `forecast(dayIndex, slot)`
   and `slotsPerDay()` are added.
3. **`after`** sets the chances of the listed types after the given weather; the other types share the rest in
   proportion to the season's chances. A season with no table is always clear (with a warning).
4. **Seed:** `Weather.setSeed(long)` (default 0); a new seed snaps the weather to the new forecast. Saved with the
   weather.
5. **Transitions** run on game minutes of the clock; a clock jump backwards or a new seed snaps; a jump forward longer
   than the transition finishes it. A change of target mid-transition continues from whichever type is nearer.
   `WeatherChanged` is queued when a change starts.
6. **Wetness** moves towards the weather's wetness at `wetness.wetPerHour` (default 2) or dries at
   `wetness.dryPerHour` (default 0.15) per game hour.
7. **Lightning timing** is here: strikes are random at `perMinute` per minute of scaled game time (not game minutes),
   `lightningFlash()` jumps to the type's flash and fades in a quarter second, and `struckThisFrame()` is added for
   I-1130's flash, bolt and thunder.
8. **Sky:** the weather's multipliers apply to the sky's ambient intensity, sun or moon intensity, exposure and
   saturation; `Sky.contrast()` is new and `SkyGrade` writes it.
9. **Audio:** `Audio` gains `loop(soundId, volume)`, `setLoopVolume(handle, volume)` and `stopLoop(handle)` (approved
   API addition; implemented in `GdxAudio`, following category volumes and suspend). Loops crossfade with the blend,
   play at 35 % indoors, and `Weather.setSoundVolume(volume)` scales them (menus). The engine passes its audio to the
   climate through a new `Climate` constructor.
10. **Running:** the weather loads when first used, or on the first update when the manifest lists
    `<prefix>.weather`, and then runs every frame; `Climate.hasWeather()` is added. Saves hold seed (hex), current,
    next, blend, forced type and its minutes, and wetness, in a versioned `climate.weather` entry.
11. **Allocation:** the weather allocates nothing per frame (test over 20,000 frames with sky and grade: under 32 KB,
    the clock's events only).

## Change notes (I-1130, 2026-11-30; plan approved by the developer, cloud shadows included)
1. **Precipitation art** is named in `weather.json` under `"effects"` (`rain`, `snow`, `hail`, `splash`, `bolt`
   region IDs, one atlas for one draw call); the atlas must be in the manifest. Built-in sizes are now in world units
   (rain streaks 0.6, flakes 0.25); `precipitation.speed` is world units per second.
2. **`PrecipitationLayer`:** drops are fractions of the camera's view (read from the batch's projection), so they stay
   on screen and wrap; slant = the type's angle plus up to 20 degrees for wind strength, towards the wind's east or
   west side; snow sways. Splashes appear in the lower third of the view where rain lands (2D has no ground height).
   The count is `maxDrops` times the density, capped at 3,000 (desktop) or 800 (Android, iOS); `setMaxDrops` lowers it
   for a quality setting. `drawnLastFrame()` counts drops. Nothing is drawn indoors.
3. **Lightning:** `SkyLighting` adds 1.2 x the flash to the ambient light, `SkyGrade` multiplies exposure by
   1 + 0.8 x the flash (both by the window's share indoors). Thunder plays the type's `lightning.thunderSound` after
   its delay through `Audio.play`, muffled indoors (up to four pending). The layer draws the `bolt` region from the top
   of the view for 0.2 s when lightning strikes.
4. **Fog:** `Fog` (`ember.render.post`) is a grading effect merged into the existing grading shader (applied before the
   grade), with colour, density, noise scale, drift speed and angle, and height (fraction of the image from the
   bottom; 1 = everywhere); `"Fog"` is accepted in post-processing JSON. `climate.attachFog(fog)` drives density,
   colour, height and drift angle from the weather (density 0 indoors) and returns a `Disposable`.
5. **Wind:** `SpriteRenderSystem.setWind(scale, lean)` (new) scales the `material.wind` sway and adds a steady lean;
   `climate.attachWind(sprites)` sets scale 1 + 3 x strength and lean cos(angle) x strength x 0.6 (calm indoors).
   **Deviation:** tiles do not sway; the wind material bends whole sprite quads and tile layers draw without it (as
   F-035 already states).
6. **Cloud shadows:** `DirectionalLight` gains `cloudShadows`, `cloudScale`, `cloudOffsetX/Y`; the sun's shader
   multiplies the sunlight by soft world-space value noise (ambient and other lights are untouched). Weather types have
   `"clouds": {"shadows", "scale"}` (built in: cloudy 0.45 at 14 units, windy 0.25 at 18); `Weather` publishes them
   and drifts the offset with the wind (3 units per second at strength 1); `SkyLighting` applies them. Procedural noise
   instead of a shadow texture: no asset needed.
7. **Shaders** (fog, cloud shadows) compile only on a GPU; they are checked on screen in I-1150.

## Change notes (I-1140, 2026-11-30; plan approved by the developer)
1. **`SeasonalTiles`** swaps each seasonal tileset's texture (`TextureRegion.setTexture`, so the layout stays) to the
   texture asset `<tileset name>_<season>`, or back to the tileset's own image for a season without one (logged once
   per tileset and season). The tileset property `seasonal` may be a Tiled bool or the string `"true"`. A seasonal
   tileset must be a single image (an image collection is an error); a variant of another size throws
   `ClimateDataException` naming both sizes. `tilesets()` and `season()` are added. Variants are ordinary manifest
   assets loaded with the map's group.
2. **`Seasonal` and `SeasonalSystem(world, climate)`:** `UPDATE` phase; an entity is updated only when the season
   differs from the one last applied to it. The sprite's own `regionId`, direct `region` and `paletteId` are
   remembered the first time and restored for seasons not listed. Changing `regionId` clears `region` so the renderer
   resolves the new one.
3. **Prefabs (`ember.data`):** final `ObjectMap<String, String>` fields are filled in place from a JSON object of
   strings (new field kind; other value types are skipped as unsupported; Tiled custom types leave them out). The
   engine registers `Seasonal` in the component registry from `ember.app` when `EngineConfig.climate` is set, since
   `ember.data` may not depend on `ember.climate`.

## Change notes (I-1150, 2026-11-30; changed by the developer)
1. **Demos (developer's instruction, 2026-11-30: "don't edit existing demos, keep demos small and feature
   oriented"):** the RPG demo and the physics platformer are not changed. A new demo, `demos/demo-climate` (made with
   `newGame`), shows the whole feature on one side-view meadow: day and night through `SkyLighting` (sun shadows from
   the house and trees swing and lengthen, the moon at night, street lamps light below 0.3 daylight), an unlit mode
   (`SkyGrade` alone), every weather type with rain, snow, lightning and thunder, fog, wind on grass tufts, cloud
   shadows and ambience loops, seasons with a seasonal tileset and seasonal trees (bare in winter, an autumn palette),
   an indoors toggle (30 % window light), and saves. On-screen buttons (touch) with keys on desktop. Dev runs with
   `-Dclimate.tour` step through twelve set scenes for timed screenshots and then exit.
2. **Not done because of 1:** acceptance 5 (the physics platformer's `WeatherSystem` extracted and removed) and the
   RPG town's day, weather and seasons. Acceptance 1 to 3 are shown in `demo-climate` instead. The precipitation
   `width`/`color` and lightning flicker additions planned for the extraction were not made.
3. **Art:** `assets-src/demo-climate/MakeClimateAssets.java` palette-shifts Pixel Adventure's terrain (CC0) into
   `terrain_winter` (greens to snow, the rest cooled) and `terrain_autumn` (greens to orange), as decision 3 says, and
   draws the trees, the autumn palette, the weather sprites (one atlas) and the sounds; `make_map.py` writes the map.
4. **`ClimateKit.register(registry)`** (new): registers `Seasonal`. The engine registers it after the game's
   components only if the game has not, so a game using `Seasonal` in prefabs registers it in its `ComponentSetup`
   and the Android release keep rules include it (found when the release build failed to set the maps).
5. **Release builds:** R8 strips generic signatures, so `ObjectMap` fields' element types are unknown at run time;
   the prefab map field kind now accepts unknown element types and checks the values as strings when set.
6. **Dev tools:** a Climate panel (shown when the game has a climate): time-of-day slider, speed, real-time switch,
   "Next day", season picker, weather picker (forecast or forced), today's and tomorrow's forecast, indoors.
7. **Checked:** desktop tour (12 scenes, screenshots), API 23 emulator debug (57 fps, storm and winter) and release
   (winter after season taps), all without errors; the fog and cloud-shadow shaders compile on both.

## Measured results (I-1160, 2026-11-30)
Measured in `demo-climate`'s **Heavy** mode instead of a Stress Lab option (the developer keeps existing demos
unchanged): a night storm with fog (`tempest`, inheriting `storm`), lighting with three lamps, the most drops. The demo
averages over five seconds the climate's CPU time per frame: `Climate.lastUpdateNanos()` (clock, weather, sky and the
bridges) plus `PrecipitationLayer.lastDrawNanos()` (batching the drops; both added for this task). Dev builds.

| Device | Drops | Update | Precipitation | Total | Frame rate |
| --- | --- | --- | --- | --- | --- |
| Desktop (developer's PC) | 3,000 | 0.004 ms | 0.064 ms | 0.07 ms | about 180 fps |
| API 23 emulator | 800 | 0.04 ms | 0.10 ms | 0.15 ms | 35 fps, the same as without heavy mode (36) |

The target (under 0.3 ms on the API 23 emulator with heavy rain, fog and lighting) is met for the climate's own work.
The fog adds no pass (one grading pass, 0.06 ms on the emulator); the lightmap with three lamps took 0.28 ms (lighting's
cost, not the climate's). The GPU time of drawing the drops is not separated; the emulator's frame rate did not change.
A real phone is still open, as for F-037.
