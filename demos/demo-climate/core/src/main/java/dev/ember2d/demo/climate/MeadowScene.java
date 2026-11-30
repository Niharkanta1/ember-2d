package dev.ember2d.demo.climate;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.climate.Climate;
import dev.ember2d.climate.GameClock;
import dev.ember2d.climate.PrecipitationLayer;
import dev.ember2d.climate.SeasonChanged;
import dev.ember2d.climate.Seasonal;
import dev.ember2d.climate.SeasonalSystem;
import dev.ember2d.climate.SeasonalTiles;
import dev.ember2d.climate.SkyGrade;
import dev.ember2d.climate.Weather;
import dev.ember2d.core.Log;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.light.Light;
import dev.ember2d.light.LightOccluder;
import dev.ember2d.light.Lighting;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.light.Occluders;
import dev.ember2d.light.SkyLighting;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.post.ColorGrade;
import dev.ember2d.render.post.Fog;
import dev.ember2d.save.LoadResult;
import dev.ember2d.save.SaveData;
import dev.ember2d.save.SlotMeta;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * The climate demo (F-039): one meadow with a house, trees and street lamps under the climate's day, weather and
 * seasons.
 *
 * <ul>
 *   <li>Day and night: {@link SkyLighting} drives the lighting (sun shadows swing and lengthen, the moon at night),
 *       {@link SkyGrade} the colour grade; street lamps light when the daylight is low. "Lit" switches to an unlit
 *       look where only the grade darkens the night.</li>
 *   <li>Weather from the forecast: rain and snow ({@link PrecipitationLayer}), storms with lightning and thunder, fog,
 *       wind swaying the grass, cloud shadows, ambience loops. "Weather" forces each type in turn, then back to the
 *       forecast.</li>
 *   <li>Seasons: the terrain and the trees change ({@link SeasonalTiles}, {@link SeasonalSystem}).</li>
 *   <li>"Indoors" shows the scene as an interior with a window; F5 and F9 save and load the climate.</li>
 * </ul>
 * Every button has a key (shown in brackets) and works by touch.
 */
final class MeadowScene extends Scene {

    static final Log LOG = Log.get("climate-demo");
    static final float[] SPEEDS = {1.4f, 6f, 30f, 120f};
    static final String[] WEATHERS = {null, "clear", "cloudy", "rain", "storm", "snow", "fog", "windy"};
    static final int SLOT = 0;
    /** Lamps light below this much daylight. */
    static final float LAMP_DAYLIGHT = 0.3f;
    /** Drops at density 1 outside heavy mode. */
    static final int NORMAL_DROPS = 1500;
    /** Heavy mode averages its cost over this many seconds. */
    static final float MEASURE_SECONDS = 5f;

    private Input input;
    private Climate climate;
    private Lighting lighting;
    private final Array<Disposable> owned = new Array<>();
    private SkyGrade skyGrade;
    private SeasonalTiles seasonalTiles;
    private final IntArray lamps = new IntArray();
    /** Trees: their canopy-shaped shadow, and a trunk-only one while they are bare (winter). */
    private final IntArray trees = new IntArray();
    private float[] canopy;
    static final float[] BARE = {-0.12f, 0f, 0.12f, 0f, 0.12f, 2.6f, -0.12f, 2.6f};
    private int speed = 1;
    private int weatherChoice;
    private boolean lit = true;
    private Label status;
    private Label note;
    private final StringBuilder line = new StringBuilder();
    private float noteTime;
    private Tour tour;
    private PrecipitationLayer precipitation;
    /** Heavy mode (I-1160): a night storm with fog at the most drops, its cost averaged and logged. */
    private boolean heavy;
    private float measured;
    private int frames;
    private long climateNanos;
    private long drawNanos;

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        climate = context.climate();
        World world = world();
        Renderer r = context.renderer();
        r.setLayers(new RenderLayer("ground", SortMode.NONE), new RenderLayer("world", SortMode.Z),
                new RenderLayer("lighting", SortMode.NONE), new RenderLayer("weather", SortMode.NONE));
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, r, context.assets(), context.time());
        world.addSystem(sprites);
        world.addSystem(new SeasonalSystem(world, climate));

        TileMap map = TileMap.load(context.assets(), "map.meadow", r.pixelsPerUnit());
        new TileMapRenderer(map, r, context.time()).attachTo(sprites);
        IntArray spawned = new MapSpawner(context.prefabs()).spawn(world, map);
        for (int i = 0; i < spawned.size; i++) {
            if (world.has(spawned.get(i), Light.class)) {
                lamps.add(spawned.get(i));
            }
            if (world.has(spawned.get(i), Seasonal.class) && world.has(spawned.get(i), LightOccluder.class)) {
                trees.add(spawned.get(i));
                canopy = world.get(spawned.get(i), LightOccluder.class).points;
            }
        }
        Rectangle bounds = map.bounds(new Rectangle());
        // the bottom of the map: the ground sits above the buttons, the sky is cut at the top
        r.camera().position.set(bounds.width / 2f, context.config().virtualHeight / r.pixelsPerUnit() / 2f);

        // day and night
        lighting = new Lighting(world, r, context.time(), new LightingSettings());
        Occluders.fromTileGrid(lighting.occluders(), map.collision(), 1);   // the house's bricks cast sun shadows
        lighting.attach(sprites);
        owned.add(new SkyLighting(climate, lighting));
        ColorGrade grade = r.post().add(new ColorGrade());
        skyGrade = new SkyGrade(climate, grade);
        skyGrade.darkening = 0f;   // lit: the lightmap darkens the night
        owned.add(skyGrade);

        // weather
        owned.add(climate.attachFog(r.post().add(new Fog())));
        owned.add(climate.attachWind(sprites));
        precipitation = new PrecipitationLayer(climate, context.assets(), "weather", PrecipitationLayer.DESKTOP_LIMIT);
        precipitation.setMaxDrops(NORMAL_DROPS);
        sprites.addLayerContent(precipitation);

        // seasons
        seasonalTiles = new SeasonalTiles(map, context.assets());
        seasonalTiles.apply(climate.clock().season());
        treeShadows(climate.clock().season());
        context.events().on(SeasonChanged.class, e -> {
            seasonalTiles.apply(e.to);
            treeShadows(e.to);
        });

        buildUi(context);
        if (climate.weather().seed() == 0L) {
            climate.weather().setSeed(2026L);
        }
        climate.clock().setSpeed(SPEEDS[speed]);
        if (context.config().devMode && System.getProperty("climate.heavy") != null) {
            toggleHeavy();
        }
        if (context.config().devMode && System.getProperty(Tour.PROPERTY) != null) {
            tour = new Tour(this, climate);   // dev runs only: a scripted look at each feature, for screenshots
        }
    }

    /** Bare trees (winter) cast only their trunk's shadow. */
    private void treeShadows(String season) {
        for (int i = 0; i < trees.size; i++) {
            world().get(trees.get(i), LightOccluder.class).points = "winter".equals(season) ? BARE : canopy;
        }
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        Table top = new Table();
        status = new Label("", ui.skin());
        note = new Label("", ui.skin());
        top.add(status).left().row();
        top.add(note).left();
        ui.root().top().left().pad(4f);
        ui.root().add(top).expand().top().left().row();
        Table buttons = new Table();   // keys: S W E N, I L, F5 F9 (shown in the log line on desktop)
        button(buttons, "Speed", this::nextSpeed);
        button(buttons, "Weather", this::nextWeather);
        button(buttons, "Season", this::nextSeason);
        button(buttons, "Day", this::nextDay);
        button(buttons, "Heavy", this::toggleHeavy);
        buttons.row();
        button(buttons, "Indoors", this::toggleIndoors);
        button(buttons, "Lit", this::toggleLit);
        button(buttons, "Save", this::save);
        button(buttons, "Load", this::load);
        ui.root().add(buttons).bottom().left();
        if (Gdx.app.getType() == com.badlogic.gdx.Application.ApplicationType.Desktop) {
            show("Keys: S speed, W weather, E season, N day, I indoors, L lit, F5 save, F9 load");
            noteTime = 6f;
        }
    }

    private void button(Table table, String text, Runnable action) {
        TextButton b = new TextButton(text, ui().skin());
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                action.run();
            }
        });
        table.add(b).pad(1f).height(14f);
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
        if (input.justPressed("speed")) {
            nextSpeed();
        }
        if (input.justPressed("weather")) {
            nextWeather();
        }
        if (input.justPressed("season")) {
            nextSeason();
        }
        if (input.justPressed("day")) {
            nextDay();
        }
        if (input.justPressed("indoors")) {
            toggleIndoors();
        }
        if (input.justPressed("lit")) {
            toggleLit();
        }
        if (input.justPressed("save")) {
            save();
        }
        if (input.justPressed("load")) {
            load();
        }
        if (input.justPressed("heavy")) {
            toggleHeavy();
        }
        if (heavy) {
            measure(delta);
        }
        if (tour != null && tour.update(delta)) {
            Gdx.app.exit();
        }
        boolean on = climate.sky().daylight() < LAMP_DAYLIGHT;
        for (int i = 0; i < lamps.size; i++) {
            world().get(lamps.get(i), Light.class).enabled = on;
        }
        line.setLength(0);
        climate.describe(line);   // "Spring 12 (Tue) 14:32, day; rain 0.70; wind 0.30 E; wet 0.55"
        int split = line.indexOf("; ");
        if (split >= 0) {
            line.replace(split, split + 2, "  x" + (int) SPEEDS[speed] + "\n");
        }
        status.setText(line);
        noteTime -= delta;
        if (noteTime <= 0f && note.getText().length() > 0) {
            note.setText("");
        }
    }

    void show(String text) {
        note.setText(text);
        noteTime = 2.5f;
        LOG.info(text);
    }

    void nextSpeed() {
        speed = (speed + 1) % SPEEDS.length;
        climate.clock().setSpeed(SPEEDS[speed]);
        show("Clock: " + SPEEDS[speed] + " game minutes per second");
    }

    void nextWeather() {
        weatherChoice = (weatherChoice + 1) % WEATHERS.length;
        Weather weather = climate.weather();
        if (WEATHERS[weatherChoice] == null) {
            weather.release();
            show("Weather: the forecast");
        } else {
            weather.force(WEATHERS[weatherChoice], 5f);
            show("Weather: " + WEATHERS[weatherChoice]);
        }
    }

    void nextSeason() {
        GameClock clock = climate.clock();
        clock.advanceDays(clock.calendar().seasonDays(clock.seasonIndex()) - clock.day() + 1);
        show("Season: " + clock.season());
    }

    void nextDay() {
        climate.clock().skipTo(6, 0);
        show("Slept until 06:00");
    }

    void toggleIndoors() {
        climate.setIndoors(!climate.isIndoors(), 0.3f);
        show(climate.isIndoors() ? "Indoors: 30% of the sky through the window" : "Outdoors");
    }

    void toggleHeavy() {
        heavy = !heavy;
        if (heavy) {
            climate.clock().set(climate.clock().year(), climate.clock().seasonIndex(), climate.clock().day(), 22 * 60f);
            climate.clock().setSpeed(0f);
            climate.weather().force("tempest", 0f);
            precipitation.setMaxDrops(precipitation.capacity());
            setLit(true);
            climate.setIndoors(false, 0f);
            measured = 0f;
            frames = 0;
            climateNanos = 0L;
            drawNanos = 0L;
            show("Heavy: night storm with fog, " + precipitation.capacity() + " drops");
        } else {
            climate.weather().release();
            precipitation.setMaxDrops(NORMAL_DROPS);
            climate.clock().setSpeed(SPEEDS[speed]);
            show("Heavy off");
        }
    }

    /** Averages the climate's CPU cost per frame: its update and the precipitation's draw. */
    private void measure(float delta) {
        measured += delta;
        frames++;
        climateNanos += climate.lastUpdateNanos();
        drawNanos += precipitation.lastDrawNanos();
        if (measured >= MEASURE_SECONDS && frames > 0) {
            float update = climateNanos / (float) frames / 1_000_000f;
            float draw = drawNanos / (float) frames / 1_000_000f;
            show(String.format(java.util.Locale.ROOT, "Heavy %d: %.3f ms (update %.3f, rain %.3f)",
                    precipitation.drawnLastFrame(), update + draw, update, draw));
            LOG.info("Heavy: " + precipitation.drawnLastFrame() + " drops, " + frames + " frames");
            noteTime = MEASURE_SECONDS;
            measured = 0f;
            frames = 0;
            climateNanos = 0L;
            drawNanos = 0L;
        }
    }

    void toggleLit() {
        lit = !lit;
        lighting.environment().enabled = lit;
        skyGrade.darkening = lit ? 0f : 1f;
        show(lit ? "Lit: lightmap with sun, moon and lamps" : "Unlit: the colour grade alone");
    }

    void save() {
        SaveData data = new SaveData();
        climate.write(data);
        StringBuilder summary = new StringBuilder();
        climate.clock().describe(summary);
        boolean ok = context().saves().save(SLOT, new SlotMeta("meadow", 0f, summary.toString()), data).ok();
        show(ok ? "Saved" : "Save failed");
    }

    void load() {
        LoadResult result = context().saves().load(SLOT);
        if (!result.ok()) {
            show("Nothing saved yet");
            return;
        }
        climate.read(result.data());
        show("Loaded");
    }

    boolean isLit() {
        return lit;
    }

    void setLit(boolean on) {
        if (lit != on) {
            toggleLit();
        }
    }

    int lampsOn() {
        int on = 0;
        for (int i = 0; i < lamps.size; i++) {
            on += world().get(lamps.get(i), Light.class).enabled ? 1 : 0;
        }
        return on;
    }

    @Override
    protected void exit() {
        for (Disposable d : owned) {
            d.dispose();
        }
        owned.clear();
        context().renderer().post().clear();
        lighting.dispose();
        climate.setIndoors(false, 0f);
    }
}
