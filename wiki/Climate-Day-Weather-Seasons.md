# Climate: Day, Weather and Seasons

Package `ember.climate` (`Climate`, `ClimateSettings`, `ClimateKit`, `GameClock`, `Calendar`, `DayPhase`, `Sky`, `DirectionalLightValues`, `SkyGrade`, `Weather`, `WeatherType`, `Precipitation`, `PrecipitationLayer`, `SeasonalTiles`, `Seasonal`, `SeasonalSystem`, `ClimateListener`, the events `HourChanged`, `DayPhaseChanged`, `DayStarted`, `SeasonChanged`, `YearChanged`, `SpecialDay`, `WeatherChanged`), plus `SkyLighting` in `ember.light` and `Fog` in `ember.render.post`. Spec F-039. The full walkthrough is the guide chapter `documents/guide/06-climate.md`; the demo is `demos/demo-climate`.

| Dusk | Storm | Winter |
|---|---|---|
| ![Dusk: lamps on, long shadows](images/climate-dusk.png) | ![A storm](images/climate-storm.png) | ![Snow tiles and bare trees](images/climate-winter.png) |

---

## In five lines
```java
config.climate = "climate";                       // climate/calendar.json, sky.json, weather.json in the manifest

owned.add(new SkyLighting(climate, lighting));    // day and night on the lightmap, sun shadows, moon, lightning
owned.add(climate.attachFog(r.post().add(new Fog())));
owned.add(climate.attachWind(sprites));           // material.wind sprites sway with the wind
sprites.addLayerContent(new PrecipitationLayer(climate, context.assets(), "weather", 3000));
```
Dispose the `owned` handles in `exit()`; each restores what it changed.

## The parts
| Part | What it gives you | Read it |
| --- | --- | --- |
| `GameClock` | time of day, date, weekday, season, year, day phase; speed; skip, advance, set; real-time mode | `climate.clock().hour()`, events `HourChanged`, `DayPhaseChanged`, `DayStarted` (with `daysPassed`), `SeasonChanged`, `YearChanged`, `SpecialDay` |
| `Sky` | ambient, sun or moon, grade, `daylight()` from keyframes per season | `climate.sky().daylight() < 0.3f` lights the street lamps |
| `Weather` | a forecast fixed by seed and date, blended changes, forced weather | `wind(out)`, `windStrength()`, `wetness()`, `precipitation()`, `fogDensity()`, `lightningFlash()`, `cloudShadows()`, `forecast(day)` |

## Applying it
| Bridge | Effect |
| --- | --- |
| `SkyLighting(climate, lighting)` | ambient and sun or moon on the lighting environment; lightning flashes; cloud shadows on the sunlight; indoors keeps the scene's interior light plus the window's share |
| `SkyGrade(climate, grade)` | exposure, temperature, saturation and contrast on a `ColorGrade`; `darkening = 1` makes nights dark in unlit games |
| `climate.attachFog(fog)` | a `Fog` grading effect (no extra pass) follows the weather's fog |
| `climate.attachWind(sprites)` | `material.wind` sprites sway harder and lean downwind (tiles don't sway) |
| `PrecipitationLayer` | rain, snow, hail, splashes and a lightning bolt in one draw call; 3,000 drops on desktop, 800 on phones |
| `SeasonalTiles(map, assets)` | tilesets with `seasonal = true` swap to `<tileset>_<season>` textures |
| `Seasonal` + `SeasonalSystem` | sprites change region or palette per season |

## Data
- `calendar.json`: seasons with days, sunrise and sunset; weekdays; start date; special days (a festival can fix the weather); `minutesPerSecond` (default 1.4).
- `sky.json`: keyframes at `sunrise`, `sunset`, `noon`, `midnight` or `HH:MM` plus or minus minutes; the sun's angle at sunrise and sunset; the moon; per-season keyframes.
- `weather.json`: types (built in: clear, cloudy, rain, storm, snow, fog, windy; `inherits`; sky multipliers, precipitation, fog, wind, lightning, clouds, wetness, a sound loop), per-season chances with `after` tables, `changeHours`, `transitionMinutes`, the `effects` regions.

Errors name the file and the JSON path; the data hot-reloads. Register `Seasonal` with `ClimateKit.register(registry)` in your `ComponentSetup` so Android release builds keep it.

## Saves and tools
- `climate.write(data)` and `climate.read(data)`; call `climate.weather().setSeed(...)` when a new game starts.
- F3 shows `Spring 1 (Mon) 22:00, night; tempest 1.00; wind 0.76 W; wet 1.00`.
- Dev tools (F1): the **Climate** panel ([Debugging and Dev Tools](Debugging-and-Dev-Tools)).

## Cost
A night storm with fog, 3,000 drops and lighting costs 0.07 ms per frame on the developer's PC and 0.15 ms (800 drops) on the API 23 emulator: the climate's update and the precipitation's batching on the CPU. Measured with the demo's **Heavy** mode.
