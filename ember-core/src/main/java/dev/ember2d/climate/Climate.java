package dev.ember2d.climate;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.SnapshotArray;
import dev.ember2d.assets.Assets;
import dev.ember2d.audio.Audio;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.core.Time;
import dev.ember2d.event.EventBus;
import dev.ember2d.save.SaveData;
import java.util.List;
import java.util.Objects;

/**
 * Time of day, weather and seasons as one service (F-039), {@code context.climate()} when
 * {@code EngineConfig.climate} names the data. It lives across scenes; the engine calls {@link #update(float)} each
 * frame before the {@code UPDATE} systems: the clock moves, then the sky, then the {@link ClimateListener}s
 * ({@code SkyLighting}, {@link SkyGrade}) apply it.
 *
 * <p>Each part's data is read when the part is first used (the {@code global} asset group is loaded by then), so a
 * game that only uses the clock needs only the calendar; it is read again after a hot reload, and a reload with
 * errors logs them and keeps the previous data. The weather runs whenever the manifest lists its data (it moves
 * on with the clock even if nothing reads it, so the ground dries and the forecast holds).
 *
 * <p>Saves are the game's call: {@link #write(SaveData)} and {@link #read(SaveData)} use a versioned
 * {@code climate} entry.
 */
@PublicApi
public final class Climate {

    static final int SAVE_VERSION = 1;
    private static final String SAVE_KEY = "climate";
    private static final Log LOG = Log.get("climate");

    private final ClimateSettings settings;
    private final Assets assets;
    private final EventBus events;
    private final Time time;
    private final DeviceClock device;
    private final Audio audio;
    private final SnapshotArray<ClimateListener> listeners = new SnapshotArray<>(true, 4, ClimateListener[]::new);
    private GameClock clock;
    private Sky sky;
    private Weather weather;
    private boolean indoors;
    private float windowLight;
    private int generation;
    private long updateNanos;

    /** Without audio: the weather plays no sounds. */
    public Climate(ClimateSettings settings, Assets assets, EventBus events, Time time) {
        this(settings, assets, events, time, null, DeviceClock.system());
    }

    /** With audio (may be null) for the weather's ambience loops; the engine uses this one. */
    public Climate(ClimateSettings settings, Assets assets, EventBus events, Time time, Audio audio) {
        this(settings, assets, events, time, audio, DeviceClock.system());
    }

    Climate(ClimateSettings settings, Assets assets, EventBus events, Time time, DeviceClock device) {
        this(settings, assets, events, time, null, device);
    }

    Climate(ClimateSettings settings, Assets assets, EventBus events, Time time, Audio audio, DeviceClock device) {
        this.audio = audio;
        this.settings = Objects.requireNonNull(settings, "settings");
        this.assets = Objects.requireNonNull(assets, "assets");
        this.events = Objects.requireNonNull(events, "events");
        this.time = Objects.requireNonNull(time, "time");
        this.device = Objects.requireNonNull(device, "device");
    }

    /**
     * The clock and calendar.
     *
     * @throws ClimateDataException if the calendar data is invalid (every problem listed)
     */
    public GameClock clock() {
        loadClock();
        return clock;
    }

    /**
     * The sky's values for the current time.
     *
     * @throws ClimateDataException if the sky or calendar data is missing or invalid (every problem listed)
     */
    public Sky sky() {
        loadClock();
        if (sky == null) {
            sky = new Sky(readSky(clock.calendar()));
            sky.setIndoors(indoors, windowLight);
            sky.update(clock, weather);
        }
        return sky;
    }

    /**
     * The weather.
     *
     * @throws ClimateDataException if the weather or calendar data is missing or invalid (every problem listed)
     */
    public Weather weather() {
        loadClock();
        if (weather == null) {
            WeatherData data = readWeather(clock.calendar());
            for (String warning : data.warnings) {
                LOG.warn(assets.path(settings.weather) + ": " + warning);
            }
            weather = new Weather(data, clock.calendar(), events, audio, 0L);
            weather.update(clock, 0f, time.elapsed(), indoors);
            if (sky != null) {
                sky.update(clock, weather);
            }
        }
        return weather;
    }

    /** True when the manifest has weather data (the weather runs). */
    public boolean hasWeather() {
        return weather != null || assets.contains(settings.weather);
    }

    /**
     * Marks the current scene indoors: the lighting keeps the scene's own interior light and gets only
     * {@code windowLight} of the sky (0 none, 1 all); weather effects stay outside (I-1120, I-1130).
     *
     * @throws IllegalArgumentException for a window light outside 0..1
     */
    public void setIndoors(boolean indoors, float windowLight) {
        if (!(windowLight >= 0f && windowLight <= 1f)) {
            throw new IllegalArgumentException("windowLight must be 0 to 1 (was " + windowLight + ")");
        }
        this.indoors = indoors;
        this.windowLight = windowLight;
        if (sky != null) {
            sky.setIndoors(indoors, windowLight);
        }
    }

    public boolean isIndoors() {
        return indoors;
    }

    /**
     * Drives a {@link dev.ember2d.render.post.Fog} effect from the weather's fog every frame (none indoors). The scene
     * adds the fog to its post-processing and disposes the returned handle in {@code exit()}.
     *
     * @throws ClimateDataException if the weather data is missing or invalid
     */
    public com.badlogic.gdx.utils.Disposable attachFog(dev.ember2d.render.post.Fog fog) {
        return new FogBridge(this, Objects.requireNonNull(fog, "fog"));
    }

    /**
     * Makes {@code material.wind} sprites sway harder and lean downwind as the wind blows (calm indoors). Dispose the
     * returned handle in {@code exit()}; that calms them again.
     *
     * @throws ClimateDataException if the weather data is missing or invalid
     */
    public com.badlogic.gdx.utils.Disposable attachWind(dev.ember2d.render.SpriteRenderSystem sprites) {
        return new WindBridge(this, Objects.requireNonNull(sprites, "sprites"));
    }

    /** The game time the climate runs on (for its effects). */
    Time time() {
        return time;
    }

    /** Called after every update until removed; adding one twice has no effect. */
    public void addListener(ClimateListener listener) {
        Objects.requireNonNull(listener, "listener");
        if (!listeners.contains(listener, true)) {
            listeners.add(listener);
        }
    }

    public void removeListener(ClimateListener listener) {
        listeners.removeValue(listener, true);
    }

    /** Advances the climate by the game's scaled frame delta; the engine calls it, games using it alone may too. */
    public void update(float delta) {
        long start = System.nanoTime();
        loadClock();
        if (assets.generation() != generation) {
            reload();
        }
        clock.update(delta);
        if (weather == null && assets.contains(settings.weather)) {
            weather();
        }
        if (weather != null) {
            weather.update(clock, delta, time.elapsed(), indoors);
        }
        if (sky != null) {
            sky.update(clock, weather);
        }
        ClimateListener[] items = listeners.begin();
        try {
            for (int i = 0, n = listeners.size; i < n; i++) {
                items[i].climateUpdated(this);
            }
        } finally {
            listeners.end();
        }
        updateNanos = System.nanoTime() - start;
    }

    /** How long the last {@link #update(float)} took, nanoseconds (clock, weather, sky and listeners; I-1160). */
    public long lastUpdateNanos() {
        return updateNanos;
    }

    /** Stores the climate under {@code climate} in the save. */
    public void write(SaveData data) {
        SaveData climate = data.child(SAVE_KEY);
        climate.set("version", SAVE_VERSION);
        clock().write(climate.child("clock"));
        if (hasWeather()) {
            weather().write(climate.child("weather"));
        }
    }

    /**
     * Restores the climate from {@code climate} in the save; a save without it leaves the climate as it is. Events
     * for what changed are queued once each ({@link DayStarted#daysPassed} 0).
     *
     * @throws IllegalArgumentException for an unknown version or values out of range (names the path)
     */
    public void read(SaveData data) {
        if (!data.has(SAVE_KEY)) {
            return;
        }
        SaveData climate = data.child(SAVE_KEY);
        int version = climate.getInt("version", 0);
        if (version != SAVE_VERSION) {
            throw new IllegalArgumentException(SAVE_KEY + ".version: " + version + " is not a known climate save "
                    + "version (" + SAVE_VERSION + ")");
        }
        if (climate.has("clock")) {
            clock().read(climate.child("clock"), SAVE_KEY + ".clock");
        }
        if (climate.has("weather") && hasWeather()) {
            weather().read(climate.child("weather"), SAVE_KEY + ".weather", clock);
        }
        if (sky != null) {
            sky.update(clock, weather);
        }
    }

    /** Appends the F3 overlay line: "Spring 12 (Tue) 14:32, day; rain 0.70; wind 0.30 E; wet 0.55". */
    public void describe(StringBuilder out) {
        clock().describe(out);
        if (weather != null) {
            out.append("; ");
            weather.describe(out);
        }
    }

    private void loadClock() {
        if (clock == null) {
            generation = assets.generation();
            clock = new GameClock(readCalendar(), events, device);
        }
    }

    private void reload() {
        generation = assets.generation();
        try {
            Calendar calendar = readCalendar();
            SkyData skyData = sky == null ? null : readSky(calendar);   // all checked before any is used
            WeatherData weatherData = weather == null ? null : readWeather(calendar);
            clock.setCalendar(calendar);
            if (skyData != null) {
                sky.setData(skyData);
            }
            if (weatherData != null) {
                weather.setData(weatherData, calendar);
            }
            LOG.info("Reloaded the climate data");
        } catch (ClimateDataException e) {
            LOG.error(e.getMessage() + "\n  (keeping the previous climate data)");
        }
    }

    private Calendar readCalendar() {
        return Calendar.parse(json(settings.calendar), assets.path(settings.calendar));
    }

    private SkyData readSky(Calendar calendar) {
        return SkyData.parse(json(settings.sky), assets.path(settings.sky), calendar);
    }

    private WeatherData readWeather(Calendar calendar) {
        return WeatherData.parse(json(settings.weather), assets.path(settings.weather), calendar, assets);
    }

    private JsonValue json(String id) {
        if (!assets.contains(id)) {
            throw new ClimateDataException(assets.path(id), List.of("the manifest has no JSON asset \"" + id
                    + "\" (EngineConfig.climate names the prefix of the climate's assets)"));
        }
        return assets.get(id, JsonValue.class);
    }
}
