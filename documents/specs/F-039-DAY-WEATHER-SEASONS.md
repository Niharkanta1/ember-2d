# F-039 — Time of day, weather and seasons

- Status: Ready, not started (approved by the developer 2026-11-30 with the recommended answers; decisions at the end; development deferred)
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
