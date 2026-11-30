package dev.ember2d.demo.ai;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.core.Log;
import dev.ember2d.core.Phase;
import dev.ember2d.input.Input;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.Locale;

/**
 * The AI crowd (F-038, I-1080): 200 to 2,000 thinking agents with behaviour trees in the squad room, scattering from
 * bangs. "Measure" averages five seconds: the frame rate, the frame time, the fixed-step phase (thinking, trees,
 * steering and movement) and the think system's own time per step, and logs the result with the agent count.
 */
final class CrowdScene extends Scene {

    static final Log LOG = Log.get("ai-demo");
    static final int[] COUNTS = {200, 500, 1000, 2000};
    static final float MEASURE_SECONDS = 5f;

    private Input input;
    private Crowd crowd;
    private Label status;
    private Label result;
    private float measuring = -1f;
    private int frames;
    private double frameSeconds;
    private float worstFrame;
    private long fixedNanos;
    private double thinkMillis;
    private int thinkSteps;
    private final StringBuilder line = new StringBuilder();
    /** The series: the index of the count measured next, or -1 when not running; seconds of warm-up left. */
    private int series = -1;
    private float warmUp;

    @Override
    protected String assetGroup() {
        return "squad";
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        float ppu = context.renderer().pixelsPerUnit();
        context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT));
        TileMap map = TileMap.load(context.assets(), "map.squad", ppu);
        crowd = new Crowd(world(), context.assets(), context.prefabs(), context.events(), context.time(),
                map.collision(), input);
        SpriteRenderSystem sprites = new SpriteRenderSystem(world(), context.renderer(), context.assets(),
                context.time());
        world().addSystem(sprites);
        new TileMapRenderer(map, context.renderer(), context.time()).attachTo(sprites);
        context.renderer().camera().position.set(map.worldWidth() / 2f, map.worldHeight() / 2f);
        crowd.resize(COUNTS[0]);
        buildUi(context);
        if (Boolean.getBoolean("demo.ai.crowd.auto")) {
            startSeries();
        }
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        Table top = new Table();
        status = new Label("", ui.skin());
        result = new Label("", ui.skin());
        top.add(status).left().row();
        top.add(result).left();
        ui.root().top().left().pad(4f);
        ui.root().add(top).expand().top().left().row();
        Table buttons = new Table();
        for (int count : COUNTS) {
            button(buttons, String.valueOf(count), () -> {
                crowd.resize(count);
                measuring = -1f;
            });
        }
        button(buttons, "Measure", this::startMeasuring);
        button(buttons, "Auto", this::startSeries);
        button(buttons, "Menu", () -> context().scenes().replace(new MenuScene(), Transition.fade(0.3f)));
        ui.root().add(buttons).bottom().left();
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

    /** Measures every count in turn: two seconds to settle, then five measured. */
    private void startSeries() {
        series = 0;
        crowd.resize(COUNTS[0]);
        warmUp = 2f;
        result.setText("Auto: " + COUNTS[0] + " agents...");
    }

    /** Starts a five-second average. */
    void startMeasuring() {
        measuring = MEASURE_SECONDS;
        frames = 0;
        frameSeconds = 0;
        worstFrame = 0f;
        fixedNanos = 0;
        thinkMillis = 0;
        thinkSteps = 0;
        result.setText("Measuring " + crowd.size() + " agents...");
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            context().scenes().replace(new MenuScene(), Transition.fade(0.3f));
            return;
        }
        crowd.update(delta);
        if (series >= 0 && measuring <= 0f && (warmUp -= delta) <= 0f) {
            startMeasuring();
        }
        if (measuring > 0f) {
            frames++;
            frameSeconds += Gdx.graphics.getDeltaTime();
            worstFrame = Math.max(worstFrame, Gdx.graphics.getDeltaTime());
            fixedNanos += world().phaseNanos(Phase.FIXED);
            thinkMillis += crowd.think.millisLastStep();
            thinkSteps++;
            measuring -= delta;
            if (measuring <= 0f) {
                report();
            }
        }
        line.setLength(0);
        line.append(crowd.size()).append(" agents   ").append(Gdx.graphics.getFramesPerSecond()).append(" fps   thinks ")
                .append(crowd.think.thinksLastStep()).append(" deferred ").append(crowd.think.deferredLastStep());
        status.setText(line);
    }

    private void report() {
        float fps = frames / (float) frameSeconds;
        String text = String.format(Locale.ROOT,
                "%d agents: %.0f fps, frame %.2f ms (worst %.1f), fixed steps (AI and movement) %.2f ms a frame, "
                        + "think %.3f ms a step",
                crowd.size(), fps, 1000.0 * frameSeconds / frames, worstFrame * 1000f, fixedNanos / 1e6 / frames,
                thinkMillis / Math.max(1, thinkSteps));
        LOG.info("AI crowd: " + text);
        result.setText(text);
        if (series >= 0) {
            series++;
            if (series < COUNTS.length) {
                crowd.resize(COUNTS[series]);
                warmUp = 2f;
            } else {
                series = -1;
            }
        }
    }

    @Override
    protected void exit() {
        crowd.dispose();
    }
}
