package dev.ember2d.climate;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector2;
import dev.ember2d.audio.Audio;
import dev.ember2d.core.PublicApi;
import dev.ember2d.event.EventBus;
import dev.ember2d.save.SaveData;
import java.util.Objects;

/**
 * The weather (F-039): what it is now, what it is changing to, the forecast, and the values any system can read
 * (wind, wetness, precipitation, fog, lightning). Owned by {@link Climate}.
 *
 * <p><b>Forecast:</b> the day is split into slots starting at {@code changeHours} (default one slot from 06:00). Each
 * slot's weather is drawn from the season's chances and, after the slot before, the {@code after} table; the draws
 * come from {@code hash(seed, slot)}, and the chain starts fresh eight slots back, so every slot's weather is fixed by
 * the seed and the date: the same after a reload, and readable ahead ({@link #forecast(int)}). Special days fix their
 * weather. {@link #force} overrides the forecast until {@link #release()}.
 *
 * <p><b>Changes</b> blend over {@code transitionMinutes} of game time; {@link WeatherChanged} is queued when one
 * starts. A clock that jumps (sleeping) finishes the change at once. Values blend between the two types.
 */
@PublicApi
public final class Weather {

    static final int SAVE_VERSION = 1;
    /** Slots drawn before the one wanted, so the after table has a history. */
    static final int CHAIN = 8;
    /** Volume of weather sounds indoors. */
    static final float MUFFLED = 0.35f;
    /** Cloud drift in world units per second at wind strength 1. */
    static final float CLOUD_DRIFT = 3f;
    /** Thunder claps waiting at once; more are dropped. */
    static final int THUNDER_QUEUE = 4;
    private static final String[] COMPASS = {"E", "NE", "N", "NW", "W", "SW", "S", "SE"};

    private WeatherData data;
    private Calendar calendar;
    private final EventBus events;
    private final Audio audio;
    private long seed;
    private RandomXS128 strikes;

    private int current;
    private int next = -1;
    private float blend;
    private float changeMinutes;
    private int forced = -1;
    private float forcedMinutes;
    private long cachedSlot = Long.MIN_VALUE;
    private int cachedWeather;
    private double lastTotal = Double.NaN;

    // published, for this frame
    private float wetness;
    private float windStrength;
    private float windAngle;
    private final float[] fall = new float[Precipitation.values().length];
    private final float[] fallAngle = new float[Precipitation.values().length];
    private final float[] fallSpeed = new float[Precipitation.values().length];
    private final float[] fallSize = new float[Precipitation.values().length];
    private float fogDensity;
    private final Color fogColor = new Color();
    private float fogHeight;
    private float flash;
    private boolean struck;
    private float skyAmbient = 1f;
    private float skySun = 1f;
    private float skyExposure = 1f;
    private float skySaturation = 1f;
    private float skyContrast = 1f;
    private float cloudShadows;
    private float cloudScale = 12f;
    private float cloudOffsetX;
    private float cloudOffsetY;
    private final float[] thunderIn = new float[THUNDER_QUEUE];
    private final String[] thunderSound = new String[THUNDER_QUEUE];

    // sound
    private String[] sounds;           // distinct loop IDs
    private int[] soundOf;             // per type: index into sounds, or -1
    private long[] loops;              // per sound: handle, 0 when not playing
    private float[] loopVolumes;
    private float soundVolume = 1f;

    Weather(WeatherData data, Calendar calendar, EventBus events, Audio audio, long seed) {
        this.events = Objects.requireNonNull(events, "events");
        this.audio = audio;
        setData(data, calendar);
        setSeedQuietly(seed);
    }

    // ------------------------------------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------------------------------------

    /** The weather now (while changing, the one it is changing from). */
    public String current() {
        return data.types[current].name;
    }

    /** The weather it is changing to, or null. */
    public String next() {
        return next < 0 ? null : data.types[next].name;
    }

    /** 0..1 towards {@link #next()} while changing; 0 otherwise. */
    public float blend() {
        return blend;
    }

    public WeatherType currentType() {
        return data.types[current];
    }

    /** The type it is changing to, or null. */
    public WeatherType nextType() {
        return next < 0 ? null : data.types[next];
    }

    /** A type by name, or null. */
    public WeatherType type(String name) {
        int i = data.index(name);
        return i < 0 ? null : data.types[i];
    }

    /** The forecast for the first slot of a day (from the first change hour): fixed by the seed and the date. */
    public String forecast(int dayIndex) {
        return forecast(dayIndex, 0);
    }

    /** The forecast for one slot of a day, 0 to {@link #slotsPerDay()} - 1. */
    public String forecast(int dayIndex, int slot) {
        if (slot < 0 || slot >= data.changeHours.length) {
            throw new IllegalArgumentException("slot must be 0 to " + (data.changeHours.length - 1) + " (was " + slot
                    + ")");
        }
        return data.types[slotWeather((long) dayIndex * data.changeHours.length + slot)].name;
    }

    public int slotsPerDay() {
        return data.changeHours.length;
    }

    /** The forced weather, or null when following the forecast. */
    public String forced() {
        return forced < 0 ? null : data.types[forced].name;
    }

    public long seed() {
        return seed;
    }

    /** The wind as a vector: direction times strength. */
    public Vector2 wind(Vector2 out) {
        return out.set(MathUtils.cosDeg(windAngle), MathUtils.sinDeg(windAngle)).scl(windStrength);
    }

    /** Wind strength with gusts, 0 and up (about 0..1, gusts can go above). */
    public float windStrength() {
        return windStrength;
    }

    /** The wind's direction in degrees (0 east, 90 north). */
    public float windAngle() {
        return windAngle;
    }

    /** 0 dry to 1 soaked: rises in wet weather, dries over hours. */
    public float wetness() {
        return wetness;
    }

    /** All precipitation together, 0..1. */
    public float precipitation() {
        float sum = 0f;
        for (int i = 1; i < fall.length; i++) {
            sum += fall[i];
        }
        return sum;
    }

    /** The density of one kind of precipitation, 0..1 (both kinds fall while one changes into the other). */
    public float precipitation(Precipitation kind) {
        return kind == Precipitation.NONE ? 0f : fall[kind.ordinal()];
    }

    public float fogDensity() {
        return fogDensity;
    }

    /** Read only. */
    public Color fogColor() {
        return fogColor;
    }

    public float fogHeight() {
        return fogHeight;
    }

    /** 0..1 this frame: jumps up when lightning strikes and fades within a quarter second. */
    public float lightningFlash() {
        return flash;
    }

    /** True in the frame lightning struck. */
    public boolean struckThisFrame() {
        return struck;
    }

    /** Cloud shadows on the sunlight this frame, 0..1 ({@code SkyLighting} applies them). */
    public float cloudShadows() {
        return cloudShadows;
    }

    /** Size of the cloud patches, world units. */
    public float cloudScale() {
        return cloudScale;
    }

    /** How far the clouds have drifted with the wind, world units. */
    public float cloudOffsetX() {
        return cloudOffsetX;
    }

    public float cloudOffsetY() {
        return cloudOffsetY;
    }

    // ------------------------------------------------------------------------------------------------
    // Changing
    // ------------------------------------------------------------------------------------------------

    /**
     * Changes to a weather type over {@code transitionMinutes} of game time (0 at once) and keeps it until
     * {@link #release()}, for scripted moments.
     *
     * @throws IllegalArgumentException for an unknown type or negative minutes
     */
    public void force(String type, float transitionMinutes) {
        int t = data.index(type);
        if (t < 0) {
            throw new IllegalArgumentException("Unknown weather type \"" + type + "\"; types: " + typeNames());
        }
        if (!(transitionMinutes >= 0f)) {
            throw new IllegalArgumentException("transitionMinutes must be >= 0 (was " + transitionMinutes + ")");
        }
        forced = t;
        forcedMinutes = transitionMinutes;
    }

    /** Back to the forecast, changing over the usual transition time. */
    public void release() {
        forced = -1;
    }

    /** Sets the forecast's seed (a new game); the weather changes to the new forecast at once. */
    public void setSeed(long seed) {
        setSeedQuietly(seed);
        lastTotal = Double.NaN;   // snap on the next update
    }

    /** Volume of the weather's ambience loops, 0..1 (1 by default), for menus and cut-scenes. */
    public void setSoundVolume(float volume) {
        if (!(volume >= 0f && volume <= 1f)) {
            throw new IllegalArgumentException("volume must be 0 to 1 (was " + volume + ")");
        }
        soundVolume = volume;
    }

    // ------------------------------------------------------------------------------------------------
    // Updating (Climate)
    // ------------------------------------------------------------------------------------------------

    void setData(WeatherData data, Calendar calendar) {
        String currentName = this.data == null ? null : current();
        String nextName = this.data == null ? null : next();
        String forcedName = this.data == null ? null : forced();
        stopLoops();
        this.data = Objects.requireNonNull(data, "data");
        this.calendar = Objects.requireNonNull(calendar, "calendar");
        current = currentName == null ? 0 : Math.max(0, data.index(currentName));
        next = nextName == null ? -1 : data.index(nextName);
        if (next < 0) {
            blend = 0f;
        }
        forced = forcedName == null ? -1 : data.index(forcedName);
        cachedSlot = Long.MIN_VALUE;
        // sounds
        java.util.List<String> ids = new java.util.ArrayList<>();
        soundOf = new int[data.types.length];
        for (int i = 0; i < data.types.length; i++) {
            String s = data.types[i].sound;
            if (s != null && !ids.contains(s)) {
                ids.add(s);
            }
            soundOf[i] = s == null ? -1 : ids.indexOf(s);
        }
        sounds = ids.toArray(new String[0]);
        loops = new long[sounds.length];
        loopVolumes = new float[sounds.length];
    }

    private void setSeedQuietly(long seed) {
        this.seed = seed;
        strikes = new RandomXS128(mix(seed ^ 0x5DEECE66DL));
        cachedSlot = Long.MIN_VALUE;
    }

    /**
     * Advances the weather.
     *
     * @param delta   scaled frame seconds (lightning)
     * @param elapsed scaled game seconds since boot (gusts)
     */
    void update(GameClock clock, float delta, double elapsed, boolean indoors) {
        calendar = clock.calendar();
        double total = clock.totalMinutes();
        double minutes = Double.isNaN(lastTotal) ? Double.NaN : total - lastTotal;
        lastTotal = total;
        long slot = slotOf(clock.dayIndex(), clock.minuteOfDay());
        int target = forced >= 0 ? forced : slotWeather(slot);
        boolean snap = Double.isNaN(minutes) || minutes < 0.0;

        if (snap) {
            current = target;
            next = -1;
            blend = 0f;
        } else {
            int heading = next >= 0 ? next : current;
            if (target != heading) {
                if (next >= 0 && blend >= 0.5f) {
                    current = next;
                }
                next = target == current ? -1 : target;
                blend = 0f;
                changeMinutes = forced >= 0 ? forcedMinutes : data.transitionMinutes;
                if (next >= 0) {
                    events.queue(new WeatherChanged(data.types[current].name, data.types[next].name));
                }
            }
            if (next >= 0) {
                blend += changeMinutes <= 0f ? 1f : (float) (minutes / changeMinutes);
                if (blend >= 1f) {
                    current = next;
                    next = -1;
                    blend = 0f;
                }
            }
        }

        WeatherType a = data.types[current];
        WeatherType b = next >= 0 ? data.types[next] : a;
        float t = blend;
        skyAmbient = MathUtils.lerp(a.skyAmbient, b.skyAmbient, t);
        skySun = MathUtils.lerp(a.skySun, b.skySun, t);
        skyExposure = MathUtils.lerp(a.skyExposure, b.skyExposure, t);
        skySaturation = MathUtils.lerp(a.skySaturation, b.skySaturation, t);
        skyContrast = MathUtils.lerp(a.skyContrast, b.skyContrast, t);
        for (int i = 0; i < fall.length; i++) {
            fall[i] = 0f;
        }
        fall[a.precipitation.ordinal()] += a.precipitationDensity * (1f - t);
        fall[b.precipitation.ordinal()] += b.precipitationDensity * t;
        fall[0] = 0f;
        int ka = a.precipitation.ordinal();
        int kb = b.precipitation.ordinal();
        float wa = ka == kb ? 1f - t : 1f;   // how the shape of a shared kind blends
        fallAngle[ka] = a.precipitationAngle;
        fallSpeed[ka] = a.precipitationSpeed;
        fallSize[ka] = a.precipitationSize;
        if (kb != ka || b != a) {
            fallAngle[kb] = ka == kb ? MathUtils.lerp(fallAngle[kb], b.precipitationAngle, 1f - wa) : b.precipitationAngle;
            fallSpeed[kb] = ka == kb ? MathUtils.lerp(fallSpeed[kb], b.precipitationSpeed, 1f - wa) : b.precipitationSpeed;
            fallSize[kb] = ka == kb ? MathUtils.lerp(fallSize[kb], b.precipitationSize, 1f - wa) : b.precipitationSize;
        }
        fogDensity = MathUtils.lerp(a.fogDensity, b.fogDensity, t);
        fogColor.set(a.fogColor).lerp(b.fogColor, t);
        fogHeight = MathUtils.lerp(a.fogHeight, b.fogHeight, t);

        // wetness
        float wetTarget = MathUtils.lerp(a.wetness, b.wetness, t);
        float hours = snap ? 0f : (float) (minutes / 60.0);
        if (wetness < wetTarget) {
            wetness = Math.min(wetTarget, wetness + data.wetPerHour * hours);
        } else {
            wetness = Math.max(wetTarget, wetness - data.dryPerHour * hours);
        }

        // wind
        float slotAngle = (mix(seed + slot * 0x9E3779B97F4A7C15L) & 1L) == 0L ? 0f : 180f;
        float angleA = Float.isNaN(a.windDirection) ? slotAngle : a.windDirection;
        float angleB = Float.isNaN(b.windDirection) ? slotAngle : b.windDirection;
        float turn = ((angleB - angleA) % 360f + 540f) % 360f - 180f;
        windAngle = angleA + turn * t;
        float windBase = MathUtils.lerp(a.windStrength, b.windStrength, t);
        float gusts = MathUtils.lerp(a.windGusts, b.windGusts, t);
        float noise = 0.6f * (float) Math.sin(elapsed * 1.3) + 0.4f * (float) Math.sin(elapsed * 2.9 + 1.7);
        windStrength = Math.max(0f, windBase * (1f + gusts * noise));

        // lightning
        float rate = MathUtils.lerp(a.lightningPerMinute, b.lightningPerMinute, t);
        struck = false;
        flash = Math.max(0f, flash - delta * 4f);
        if (rate > 0f && delta > 0f && strikes.nextFloat() < rate / 60f * delta) {
            struck = true;
            flash = Math.max(flash, MathUtils.lerp(a.lightningFlash, b.lightningFlash, t));
            WeatherType source = t < 0.5f ? a : b;
            if (source.thunderSound != null) {
                for (int i = 0; i < THUNDER_QUEUE; i++) {
                    if (thunderSound[i] == null) {
                        thunderSound[i] = source.thunderSound;
                        thunderIn[i] = MathUtils.lerp(source.thunderDelayMin, source.thunderDelayMax,
                                strikes.nextFloat());
                        break;
                    }
                }
            }
        }
        for (int i = 0; i < THUNDER_QUEUE; i++) {
            if (thunderSound[i] != null) {
                thunderIn[i] -= delta;
                if (thunderIn[i] <= 0f) {
                    if (audio != null) {
                        audio.play(thunderSound[i], soundVolume * (indoors ? MUFFLED : 1f), 1f, 0f);
                    }
                    thunderSound[i] = null;
                }
            }
        }

        // clouds drift with the wind
        cloudShadows = MathUtils.lerp(a.cloudShadows, b.cloudShadows, t);
        cloudScale = MathUtils.lerp(a.cloudScale, b.cloudScale, t);
        cloudOffsetX += MathUtils.cosDeg(windAngle) * windStrength * CLOUD_DRIFT * delta;
        cloudOffsetY += MathUtils.sinDeg(windAngle) * windStrength * CLOUD_DRIFT * delta;

        updateSounds(a, b, t, indoors);
    }

    private void updateSounds(WeatherType a, WeatherType b, float t, boolean indoors) {
        if (audio == null || sounds.length == 0) {
            return;
        }
        for (int i = 0; i < loopVolumes.length; i++) {
            loopVolumes[i] = 0f;
        }
        int sa = soundOf[current];
        int sb = next >= 0 ? soundOf[next] : -1;
        if (sa >= 0) {
            loopVolumes[sa] += next >= 0 ? 1f - t : 1f;
        }
        if (sb >= 0) {
            loopVolumes[sb] += t;
        }
        float scale = soundVolume * (indoors ? MUFFLED : 1f);
        for (int i = 0; i < sounds.length; i++) {
            float v = Math.min(1f, loopVolumes[i]) * scale;
            if (v > 0f) {
                if (loops[i] == 0L) {
                    loops[i] = audio.loop(sounds[i], v);
                } else {
                    audio.setLoopVolume(loops[i], v);
                }
            } else if (loops[i] != 0L) {
                audio.stopLoop(loops[i]);
                loops[i] = 0L;
            }
        }
    }

    void stopLoops() {
        if (audio == null || loops == null) {
            return;
        }
        for (int i = 0; i < loops.length; i++) {
            if (loops[i] != 0L) {
                audio.stopLoop(loops[i]);
                loops[i] = 0L;
            }
        }
    }

    /** Degrees from vertical, before the wind's side. */
    float fallAngle(int kind) {
        return fallAngle[kind];
    }

    /** World units per second. */
    float fallSpeed(int kind) {
        return fallSpeed[kind];
    }

    /** World units. */
    float fallSize(int kind) {
        return fallSize[kind];
    }

    WeatherData data() {
        return data;
    }

    // sky modifiers for Sky
    float skyAmbient() {
        return skyAmbient;
    }

    float skySun() {
        return skySun;
    }

    float skyExposure() {
        return skyExposure;
    }

    float skySaturation() {
        return skySaturation;
    }

    float skyContrast() {
        return skyContrast;
    }

    // ------------------------------------------------------------------------------------------------
    // Forecast
    // ------------------------------------------------------------------------------------------------

    /** The slot a time is in: day x slots + the last change hour passed (before the first: yesterday's last). */
    long slotOf(int dayIndex, float minuteOfDay) {
        int[] hours = data.changeHours;
        int hour = (int) (minuteOfDay / 60f);
        int k = -1;
        for (int i = 0; i < hours.length; i++) {
            if (hours[i] <= hour) {
                k = i;
            }
        }
        return k < 0 ? (long) dayIndex * hours.length - 1 : (long) dayIndex * hours.length + k;
    }

    private int slotWeather(long slot) {
        if (slot == cachedSlot) {
            return cachedWeather;
        }
        int perDay = data.changeHours.length;
        int day = (int) Math.floorDiv(slot, (long) perDay);
        String special = calendar.specialWeatherOn(day);
        int weather = special == null ? -1 : data.index(special);
        if (weather < 0) {
            int prev = -1;
            for (long s = slot - CHAIN; s <= slot; s++) {
                int season = calendar.seasonIndexOf((int) Math.floorDiv(s, (long) perDay));
                double r = (mix(seed ^ (s * 0x9E3779B97F4A7C15L)) >>> 11) * 0x1.0p-53;
                prev = WeatherData.pick(data.cumulative[season][prev + 1], r);
            }
            weather = prev;
        }
        cachedSlot = slot;
        cachedWeather = weather;
        return weather;
    }

    /** SplitMix64's finaliser. */
    static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private String typeNames() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < data.types.length; i++) {
            b.append(i == 0 ? "" : ", ").append(data.types[i].name);
        }
        return b.toString();
    }

    // ------------------------------------------------------------------------------------------------
    // Saves and F3
    // ------------------------------------------------------------------------------------------------

    void write(SaveData out) {
        out.set("version", SAVE_VERSION);
        out.set("seed", Long.toHexString(seed));
        out.set("current", current());
        out.set("next", next < 0 ? "" : next());
        out.set("blend", blend);
        out.set("changeMinutes", changeMinutes);
        out.set("forced", forced < 0 ? "" : forced());
        out.set("forcedMinutes", forcedMinutes);
        out.set("wetness", wetness);
    }

    void read(SaveData in, String where, GameClock clock) {
        int version = in.getInt("version", 0);
        if (version != SAVE_VERSION) {
            throw new IllegalArgumentException(where + ".version: " + version + " is not a known weather save "
                    + "version (" + SAVE_VERSION + ")");
        }
        long s;
        try {
            s = Long.parseUnsignedLong(in.getString("seed", "0"), 16);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(where + ".seed: not a hexadecimal number", e);
        }
        int c = savedType(in, "current", where, false);
        int n = savedType(in, "next", where, true);
        int f = savedType(in, "forced", where, true);
        float w = in.getFloat("wetness", 0f);
        float b = in.getFloat("blend", 0f);
        if (!(w >= 0f && w <= 1f) || !(b >= 0f && b < 1f)) {
            throw new IllegalArgumentException(where + ": wetness " + w + " or blend " + b + " is out of range");
        }
        setSeedQuietly(s);
        current = c;
        next = n;
        blend = n < 0 ? 0f : b;
        changeMinutes = in.getFloat("changeMinutes", data.transitionMinutes);
        forced = f;
        forcedMinutes = in.getFloat("forcedMinutes", 0f);
        wetness = w;
        lastTotal = clock.totalMinutes();   // continue from here, no snap
    }

    private int savedType(SaveData in, String key, String where, boolean optional) {
        String name = in.getString(key, "");
        if (name.isEmpty() && optional) {
            return -1;
        }
        int t = data.index(name);
        if (t < 0) {
            throw new IllegalArgumentException(where + "." + key + ": unknown weather type \"" + name + "\"");
        }
        return t;
    }

    /** Appends "rain 0.70; wind 0.30 E; wet 0.55" (with "-> storm 0.40" while changing). */
    void describe(StringBuilder out) {
        out.append(current());
        float p = precipitation();
        if (p > 0f) {
            out.append(' ');
            two(out, p);
        }
        if (next >= 0) {
            out.append(" -> ").append(next()).append(' ');
            two(out, blend);
        }
        out.append("; wind ");
        two(out, windStrength);
        int octant = Math.round(((windAngle % 360f) + 360f) % 360f / 45f) % 8;
        out.append(' ').append(COMPASS[octant]).append("; wet ");
        two(out, wetness);
    }

    private static void two(StringBuilder out, float v) {
        int hundredths = Math.round(v * 100f);
        out.append(hundredths / 100).append('.');
        int frac = Math.abs(hundredths % 100);
        if (frac < 10) {
            out.append('0');
        }
        out.append(frac);
    }
}
