package dev.ember2d.climate;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.PublicApi;
import dev.ember2d.render.LayerContent;
import java.util.Objects;

/**
 * Rain, snow and hail over the view (F-039): drops kept as fractions of the camera's view, so they stay on screen as
 * the camera moves and wrap at its edges; slanted by the wind; snow drifts and sways. Optional splashes where rain
 * lands and a lightning bolt when lightning strikes. Nothing is drawn indoors. Register it with
 * {@code sprites.addLayerContent(...)}; it draws in its render layer (put that layer after the lighting composite so
 * drops stay visible at night).
 *
 * <p>The art is the regions named under {@code "effects"} in {@code weather.json}; keep them in one atlas so all of it
 * is one draw call. The number of drops is {@code maxDrops} times the precipitation's density, at most
 * {@link #DESKTOP_LIMIT} on desktop and {@link #MOBILE_LIMIT} on phones. Positions live in preallocated float arrays;
 * drawing allocates nothing.
 */
@PublicApi
public final class PrecipitationLayer implements LayerContent {

    public static final int DESKTOP_LIMIT = 3000;
    public static final int MOBILE_LIMIT = 800;
    static final int SPLASHES = 64;
    static final float SPLASH_LIFE = 0.12f;
    static final float BOLT_LIFE = 0.2f;
    private static final Precipitation[] KINDS = Precipitation.values();   // values() copies the array each call
    /** Extra slant from the wind at strength 1, degrees. */
    static final float WIND_SLANT = 20f;

    private final Climate climate;
    private final Assets assets;
    private final String layer;
    private final int capacity;
    private int maxDrops;
    private final float[] x;
    private final float[] y;
    private final float[] depth;
    private final float[] phase;
    private final float[] splashX = new float[SPLASHES];
    private final float[] splashY = new float[SPLASHES];
    private final float[] splashAge = new float[SPLASHES];
    private int nextSplash;
    private float boltX;
    private float boltAge = BOLT_LIFE;
    private final RandomXS128 random = new RandomXS128(0x9E3779B9L);
    private final TextureRegion[] regions = new TextureRegion[KINDS.length];
    private TextureRegion splash;
    private TextureRegion bolt;
    private WeatherData resolvedFor;
    private int drawnLastFrame;
    private long drawNanos;

    /**
     * @param layer    the render layer to draw in
     * @param maxDrops drops at density 1 (capped by the platform limit)
     * @throws IllegalArgumentException for a negative count
     */
    public PrecipitationLayer(Climate climate, Assets assets, String layer, int maxDrops) {
        this(climate, assets, layer, maxDrops, platformLimit());
    }

    PrecipitationLayer(Climate climate, Assets assets, String layer, int maxDrops, int limit) {
        this.climate = Objects.requireNonNull(climate, "climate");
        this.assets = Objects.requireNonNull(assets, "assets");
        this.layer = Objects.requireNonNull(layer, "layer");
        if (maxDrops < 0) {
            throw new IllegalArgumentException("maxDrops must be >= 0 (was " + maxDrops + ")");
        }
        capacity = Math.min(maxDrops, limit);
        this.maxDrops = capacity;
        x = new float[capacity];
        y = new float[capacity];
        depth = new float[capacity];
        phase = new float[capacity];
        for (int i = 0; i < capacity; i++) {
            x[i] = random.nextFloat();
            y[i] = random.nextFloat();
            depth[i] = 0.6f + 0.4f * random.nextFloat();
            phase[i] = random.nextFloat() * MathUtils.PI2;
        }
        for (int i = 0; i < SPLASHES; i++) {
            splashAge[i] = SPLASH_LIFE;
        }
        climate.weather();   // fail now on bad data
    }

    static int platformLimit() {
        Application app = Gdx.app;
        boolean phone = app != null && (app.getType() == Application.ApplicationType.Android
                || app.getType() == Application.ApplicationType.iOS);
        return phone ? MOBILE_LIMIT : DESKTOP_LIMIT;
    }

    /** Drops at density 1 from now on (a quality setting), at most {@link #capacity()}. */
    public void setMaxDrops(int maxDrops) {
        this.maxDrops = MathUtils.clamp(maxDrops, 0, capacity);
    }

    /** The most drops this layer can draw (the constructor's count, capped by the platform limit). */
    public int capacity() {
        return capacity;
    }

    /** How long the last draw took on the CPU, nanoseconds (batching only; the GPU's work is not counted). */
    public long lastDrawNanos() {
        return drawNanos;
    }

    /** Drops drawn in the last frame (splashes and the bolt not counted). */
    public int drawnLastFrame() {
        return drawnLastFrame;
    }

    @Override
    public void drawLayer(String layerName, Batch batch) {
        if (!layer.equals(layerName)) {
            return;
        }
        long began = System.nanoTime();
        drawnLastFrame = 0;
        drawNanos = 0L;
        if (climate.isIndoors()) {
            return;
        }
        Weather weather = climate.weather();
        resolve(weather.data());
        float[] m = batch.getProjectionMatrix().val;
        float viewW = 2f / m[Matrix4.M00];
        float viewH = 2f / m[Matrix4.M11];
        float x0 = -m[Matrix4.M03] / m[Matrix4.M00] - viewW / 2f;
        float y0 = -m[Matrix4.M13] / m[Matrix4.M11] - viewH / 2f;
        float delta = climate.time().delta();
        float elapsed = (float) climate.time().elapsed();
        float side = MathUtils.cosDeg(weather.windAngle()) >= 0f ? 1f : -1f;
        float windSlant = weather.windStrength() * WIND_SLANT;
        float packed = batch.getPackedColor();

        int start = 0;
        for (int kind = 1; kind < regions.length; kind++) {
            Precipitation p = KINDS[kind];
            int count = Math.min(maxDrops - start, Math.round(weather.precipitation(p) * maxDrops));
            if (count <= 0) {
                continue;
            }
            TextureRegion region = regions[kind];
            float slant = Math.min(80f, weather.fallAngle(kind) + windSlant) * side;
            float speed = weather.fallSpeed(kind);
            float size = weather.fallSize(kind);
            float vx = MathUtils.sinDeg(slant) * speed / viewW;
            float vy = -MathUtils.cosDeg(slant) * speed / viewH;
            boolean snow = p == Precipitation.SNOW;
            boolean rain = p == Precipitation.RAIN;
            float aspect = region == null ? 1f : region.getRegionWidth() / (float) Math.max(1, region.getRegionHeight());
            for (int i = start; i < start + count; i++) {
                float d = depth[i];
                float dx = vx * d * delta;
                if (snow) {
                    dx += MathUtils.sin(elapsed * 1.3f + phase[i]) * 0.4f / viewW * delta;
                }
                x[i] += dx;
                y[i] += vy * d * delta;
                if (y[i] < 0f) {
                    y[i] += 1f;
                    float landed = x[i];
                    x[i] = random.nextFloat();
                    if (rain && splash != null) {
                        splashX[nextSplash] = landed;
                        splashY[nextSplash] = random.nextFloat() * 0.35f;
                        splashAge[nextSplash] = 0f;
                        nextSplash = (nextSplash + 1) % SPLASHES;
                    }
                }
                x[i] -= MathUtils.floor(x[i]);
                if (region == null) {
                    continue;
                }
                float h = size * d;
                float w = rain ? h * aspect : h;
                batch.draw(region, x0 + x[i] * viewW - w / 2f, y0 + y[i] * viewH - h / 2f, w / 2f, h / 2f, w, h, 1f,
                        1f, rain ? slant : 0f);
                drawnLastFrame++;
            }
            start += count;
        }

        if (splash != null) {
            float s = weather.fallSize(Precipitation.RAIN.ordinal()) * 0.5f;
            float sw = s * splash.getRegionWidth() / (float) Math.max(1, splash.getRegionHeight());
            for (int i = 0; i < SPLASHES; i++) {
                if (splashAge[i] < SPLASH_LIFE) {
                    splashAge[i] += delta;
                    batch.draw(splash, x0 + splashX[i] * viewW - sw / 2f, y0 + splashY[i] * viewH, sw, s);
                }
            }
        }

        if (bolt != null) {
            if (weather.struckThisFrame()) {
                boltAge = 0f;
                boltX = 0.15f + 0.7f * random.nextFloat();
            }
            if (boltAge < BOLT_LIFE) {
                float bh = viewH * 0.65f;
                float bw = bh * bolt.getRegionWidth() / (float) Math.max(1, bolt.getRegionHeight());
                Color c = batch.getColor();
                batch.setColor(c.r, c.g, c.b, c.a * (1f - boltAge / BOLT_LIFE));
                batch.draw(bolt, x0 + boltX * viewW - bw / 2f, y0 + viewH - bh, bw, bh);
                batch.setPackedColor(packed);
                boltAge += delta;
            }
        }
        drawNanos = System.nanoTime() - began;
    }

    private void resolve(WeatherData data) {
        if (data == resolvedFor) {
            return;
        }
        resolvedFor = data;
        for (int k = 1; k < regions.length; k++) {
            regions[k] = data.fallRegions[k] == null ? null : assets.region(data.fallRegions[k]);
        }
        splash = data.splashRegion == null ? null : assets.region(data.splashRegion);
        bolt = data.boltRegion == null ? null : assets.region(data.boltRegion);
    }
}
