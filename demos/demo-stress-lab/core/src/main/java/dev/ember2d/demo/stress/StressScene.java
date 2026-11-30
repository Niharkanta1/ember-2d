package dev.ember2d.demo.stress;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.profiling.GLProfiler;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.box2d.OccludersFromRigidBodies;
import dev.ember2d.core.Log;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.light.Light;
import dev.ember2d.light.Lighting;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.post.Bloom;
import dev.ember2d.render.post.ColorGrade;
import dev.ember2d.render.post.Vignette;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * A Stress Lab scene (F-037): one or more {@link Part}s, a HUD with the count and frame numbers, More and Less, the
 * ramp, option toggles and vsync, from the keyboard or on-screen buttons. Lit scenes add dusk lighting with four
 * shadowed lamps and bloom, a colour grade and a vignette.
 *
 * <p>Measuring runs can be driven by system properties: {@code stress.count} (start count), {@code stress.options}
 * (option numbers to turn on, for example {@code "15"}), {@code stress.ramp=1} (start the ramp) and
 * {@code stress.exit=1} (quit when the ramp is done).
 */
final class StressScene extends Scene {

    private static final Log LOG = Log.get("stress");
    static final float HUD_INTERVAL = 0.25f;
    static final String HINT_KEYS = "Up/Down more/less   R ramp   V vsync   G GL stats   1-5 options   Esc back";
    static final String HINT_TOUCH = "+ - more/less   Ramp finds the boundary";
    static final float BUTTON_STRIP = 1.75f;   // world units kept free at the bottom for the on-screen buttons

    private final String name;
    private final String title;
    private final boolean lit;
    private final int startCount;
    private final Part[] parts;
    private final FrameStats stats = new FrameStats(4096);
    private final StringBuilder text = new StringBuilder(512);
    private final StringBuilder statusText = new StringBuilder(128);
    private Ramp ramp;
    private String[][] partOptions;   // cached: the HUD must not allocate
    private String[] allOptions;
    private Input input;
    private Lighting lighting;
    private GLProfiler profiler;
    private Label hud;
    private Label status;
    private Table buttons;
    private float hudTimer;
    private boolean vsync;
    private boolean dev;
    private boolean exitWhenDone;
    private boolean recorded;
    private String message = "";
    private int drawCalls;
    private int lastBoundary = -1;
    private int lastCheck;
    private Results.Line atBoundary;   // the numbers of the frames that set the boundary
    private int textureBinds;
    private int shaderSwitches;
    private long fixedNanos;
    private long updateNanos;
    private long renderNanos;
    private int phaseFrames;
    private float fixedMs;
    private float updateMs;
    private float renderMs;

    StressScene(String name, String title, boolean lit, int startCount, Part... parts) {
        this.name = name;
        this.title = title;
        this.lit = lit;
        this.startCount = startCount;
        this.parts = parts;
    }

    // ---- the parts as one target ------------------------------------------------------------------------

    int count() {
        int n = 0;
        for (Part p : parts) {
            n += p.count();
        }
        return n;
    }

    /** Adds {@code n} objects, shared between the parts by their ramp rates. */
    void add(int n) {
        if (parts.length == 1) {
            parts[0].add(n);
            return;
        }
        float total = rate();
        for (Part p : parts) {
            p.add(Math.max(1, Math.round(n * p.rampRate() / total)));
        }
    }

    void remove(int n) {
        if (parts.length == 1) {
            parts[0].remove(n);
            return;
        }
        float total = rate();
        for (Part p : parts) {
            p.remove(Math.max(1, Math.round(n * p.rampRate() / total)));
        }
    }

    private int step() {
        int n = 0;
        for (Part p : parts) {
            n += p.step();
        }
        return n;
    }

    private float rate() {
        float n = 0f;
        for (Part p : parts) {
            n += p.rampRate();
        }
        return n;
    }

    String unit() {
        return parts.length == 1 ? parts[0].unit() : "objects";
    }

    Part part(int index) {
        return parts[index];
    }

    // ---- set-up -------------------------------------------------------------------------------------------

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        input.pushContext("gameplay");
        dev = context.config().devMode;
        World world = world();
        if (lit) {
            context.renderer().setLayers(new RenderLayer("world", SortMode.Z), new RenderLayer("sorted",
                    SortMode.Y_SORT), new RenderLayer("bullets", SortMode.NONE), new RenderLayer("fx",
                    SortMode.NONE), new RenderLayer("lighting", SortMode.NONE));
        } else {
            context.renderer().setLayers(new RenderLayer("world", SortMode.Z), new RenderLayer("sorted",
                    SortMode.Y_SORT), new RenderLayer("bullets", SortMode.NONE), new RenderLayer("fx",
                    SortMode.NONE));
        }
        float ppu = context.renderer().pixelsPerUnit();
        float w = context.config().virtualWidth / ppu;
        float h = context.config().virtualHeight / ppu;
        float cx = context.renderer().camera().position.x;
        float cy = context.renderer().camera().position.y;
        Rectangle view = new Rectangle(cx - w / 2f, cy - h / 2f + BUTTON_STRIP, w, h - BUTTON_STRIP);   // above the buttons
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(),
                context.time());
        for (Part p : parts) {
            p.setUp(context, world, sprites, view);
        }
        world.addSystem(sprites);
        if (lit) {
            light(context, world, sprites, view);
        }
        ramp = new Ramp(new Ramp.Target() {
            @Override
            public int count() {
                return StressScene.this.count();
            }

            @Override
            public void add(int n) {
                StressScene.this.add(n);
            }

            @Override
            public void remove(int n) {
                StressScene.this.remove(n);
            }
        }, rate());

        partOptions = new String[parts.length][];
        for (int k = 0; k < parts.length; k++) {
            partOptions[k] = parts[k].options();
        }
        allOptions = options();
        profiler = new GLProfiler(Gdx.graphics);   // off unless asked for (G): it checks GL errors after every call
        vsync = false;
        Gdx.graphics.setVSync(false);   // headroom shows only uncapped (V toggles)
        Gdx.graphics.setForegroundFPS(0);
        buildUi(context);

        add(Integer.getInteger("stress.count", startCount));
        String options = System.getProperty("stress.options", "");
        for (char c : options.toCharArray()) {
            if (c >= '1' && c <= '5') {
                toggle(c - '1');
            }
        }
        if ("1".equals(System.getProperty("stress.ramp"))) {
            ramp.start();
        }
        exitWhenDone = "1".equals(System.getProperty("stress.exit"));
        LOG.info("scene " + name + (dev ? " (dev build)" : "") + ": " + Results.device());
    }

    /** Dusk, four shadowed lamps along the top, occluders from every body, and the post effects. */
    private void light(EngineContext context, World world, SpriteRenderSystem sprites, Rectangle view) {
        lighting = new Lighting(world, context.renderer(), context.time(), new LightingSettings());
        lighting.environment().ambient.set(0.42f, 0.38f, 0.55f, 1f);
        world.addSystem(new OccludersFromRigidBodies(world, ~0, 1));
        Color[] colors = {new Color(1f, 0.75f, 0.45f, 1f), new Color(0.55f, 0.8f, 1f, 1f),
                new Color(1f, 0.5f, 0.75f, 1f), new Color(0.6f, 1f, 0.6f, 1f)};
        TextureRegion lantern = new TextureRegion(context.assets().get("tex.props_lantern", Texture.class));
        for (int i = 0; i < 4; i++) {
            int e = world.create();
            world.add(e, new Transform()).teleport(view.x + view.width * (0.125f + 0.25f * i),
                    view.y + view.height * 0.45f);   // above the pile, below the HUD
            Light l = world.add(e, new Light());
            l.color.set(colors[i]);
            l.radius = 14f;
            l.intensity = 1.8f;
            l.castShadows = true;
            Sprite s = world.add(e, new Sprite());
            s.region = lantern;
            s.origin.set(lantern.getRegionWidth() / 2f, lantern.getRegionHeight() / 2f);
            s.z = 10f;
        }
        lighting.attach(sprites);
        Bloom bloom = context.renderer().post().add(new Bloom());
        bloom.threshold = 0.85f;
        bloom.intensity = 0.5f;
        ColorGrade grade = context.renderer().post().add(new ColorGrade());
        grade.contrast = 1.1f;
        grade.saturation = 1.15f;
        context.renderer().post().add(new Vignette());
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        Table root = ui.root();
        root.top().left().pad(4f);
        Table panel = new Table(ui.skin());   // a dark backing keeps the numbers readable over the load
        panel.setBackground(ui.skin().newDrawable("white", 0f, 0f, 0f, 0.6f));
        panel.pad(2f, 3f, 2f, 3f);
        hud = new Label("", ui.skin());
        panel.add(hud).left();
        panel.row();
        status = new Label("", ui.skin());
        status.setColor(1f, 0.85f, 0.4f, 1f);
        panel.add(status).left();
        root.add(panel).left().top().expandX();
        root.row();
        buttons = new Table(ui.skin());
        root.add(buttons).expand().bottom().left();
        button("Back", this::back);
        button("-", () -> remove(step()));
        button("+", () -> add(step()));
        button("Ramp", this::toggleRamp);
        button("VSync", this::toggleVsync);
        button("GL", this::toggleGlStats);
        String[] options = allOptions;
        for (int i = 0; i < options.length; i++) {
            int index = i;
            button(String.valueOf(i + 1), () -> toggle(index));
        }
    }

    private void button(String label, Runnable action) {
        TextButton b = new TextButton(label, ui().skin());
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        buttons.add(b).minWidth(28f).height(22f).padRight(3f);
    }

    /** The options of all parts, in part order (1 to 5). */
    private String[] options() {
        java.util.List<String> all = new java.util.ArrayList<>();
        for (Part p : parts) {
            for (String o : p.options()) {
                if (all.size() < 5) {
                    all.add(o);
                }
            }
        }
        return all.toArray(new String[0]);
    }

    private void toggle(int index) {
        int i = index;
        for (Part p : parts) {
            int n = p.options().length;
            if (i < n) {
                p.toggle(i);
                stats.clear();
                message = p.options()[i] + (p.option(i) ? " on" : " off");
                return;
            }
            i -= n;
        }
    }

    private String optionsOn() {
        StringBuilder out = new StringBuilder();
        for (Part p : parts) {
            String[] o = p.options();
            for (int i = 0; i < o.length; i++) {
                if (p.option(i)) {
                    out.append(out.length() == 0 ? "" : "+").append(o[i]);
                }
            }
        }
        return out.length() == 0 ? "-" : out.toString();
    }

    /** libGDX's GLProfiler for texture binds and shader switches: slows every GL call, so never on while ramping. */
    private void toggleGlStats() {
        if (profiler.isEnabled()) {
            if (profiler.isEnabled()) {
            profiler.disable();
        }
        } else if (ramp.state() != Ramp.State.WARMING && ramp.state() != Ramp.State.RAMPING) {
            profiler.reset();
            profiler.enable();
        }
        stats.clear();
        message = profiler.isEnabled() ? "GL profiler on: frames are slower while it counts" : "GL profiler off";
    }

    private void toggleRamp() {
        if (ramp.state() == Ramp.State.WARMING || ramp.state() == Ramp.State.RAMPING) {
            ramp.stop();
            message = "ramp stopped";
        } else {
            ramp.start();
            if (profiler.isEnabled()) {
                toggleGlStats();   // never measure with the profiler's per-call error checks
            }
            recorded = false;
            lastBoundary = -1;
            atBoundary = null;
            lastCheck = 0;
            message = "ramp: warming up";
        }
    }

    private void toggleVsync() {
        vsync = !vsync;
        Gdx.graphics.setVSync(vsync);
        stats.clear();
        message = vsync ? "vsync on (capped at the display rate)" : "vsync off (uncapped)";
    }

    private void back() {
        context().scenes().replace(new MenuScene(), Transition.fade(0.3f));
    }

    // ---- per frame ----------------------------------------------------------------------------------------

    @Override
    protected void update(float delta) {
        float frame = Gdx.graphics.getDeltaTime();   // the real frame time, not the clamped game delta
        stats.add(frame);
        drawCalls = context().renderer().renderCallsLastFrame();   // update runs before render: last frame's
        if (profiler.isEnabled()) {
            textureBinds = profiler.getTextureBindings();
            shaderSwitches = profiler.getShaderSwitches();
            profiler.reset();
        }
        World w = world();
        fixedNanos += w.phaseNanos(Phase.FIXED);
        updateNanos += w.phaseNanos(Phase.UPDATE) + w.phaseNanos(Phase.LATE);
        renderNanos += w.phaseNanos(Phase.RENDER);
        phaseFrames++;

        if (input.justPressed("back")) {
            back();
            return;
        }
        if (input.justPressed("more")) {
            add(step());
        }
        if (input.justPressed("less")) {
            remove(step());
        }
        if (input.justPressed("ramp")) {
            toggleRamp();
        }
        if (input.justPressed("vsync")) {
            toggleVsync();
        }
        if (input.justPressed("gl")) {
            toggleGlStats();
        }
        for (int i = 0; i < 5; i++) {
            if (input.justPressed("opt" + (i + 1))) {
                toggle(i);
            }
        }
        for (Part p : parts) {
            p.update(frame);
        }
        ramp.update(frame, stats);
        if (ramp.checks() != lastCheck) {
            lastCheck = ramp.checks();
            LOG.info(String.format(java.util.Locale.ROOT, "ramp %s: %d %s, avg %.2f ms, 1%% low %.2f ms, %s",
                    ramp.lastWithin() ? "within" : "over", count(), unit(), stats.averageMs(1f),
                    stats.percentileMs(1f, 0.99f), ramp.state() == Ramp.State.DONE ? "done" : "next"));
        }
        if (ramp.state() == Ramp.State.RAMPING && ramp.boundary() != lastBoundary) {
            lastBoundary = ramp.boundary();
            atBoundary = line();
        }
        if (ramp.state() == Ramp.State.DONE && !recorded) {
            record();
        }
        hudTimer += frame;
        if (hudTimer >= HUD_INTERVAL) {
            hudTimer = 0f;
            fixedMs = (float) (fixedNanos / 1e6 / phaseFrames);
            updateMs = (float) (updateNanos / 1e6 / phaseFrames);
            renderMs = (float) (renderNanos / 1e6 / phaseFrames);
            fixedNanos = 0L;
            updateNanos = 0L;
            renderNanos = 0L;
            phaseFrames = 0;
            refreshHud();
        }
    }

    /** A result line with the last second's numbers and the current count as the boundary. */
    private Results.Line line() {
        float heap = Gdx.app.getJavaHeap() / (1024f * 1024f);
        return new Results.Line(Results.now(), name, optionsOn(), ramp.boundary(), unit(), stats.fps(1f),
                stats.averageMs(1f), stats.percentileMs(1f, 0.99f), stats.worstMs(1f), drawCalls, heap,
                DemoStressLabGame.version() + (dev ? " dev" : ""), Results.device());
    }

    private void record() {
        recorded = true;
        Results.Line line = atBoundary != null && atBoundary.boundary() == ramp.boundary() ? atBoundary : line();
        Results.add(context().saves(), line);
        message = "boundary: " + ramp.boundary() + " " + unit() + " at 60 fps (saved; see Results)"
                + (ramp.steppedDown() ? "  (stepped down: the start count was over budget)" : "");
        if (exitWhenDone) {
            Gdx.app.exit();
        }
    }

    private void refreshHud() {
        StringBuilder t = text;
        t.setLength(0);
        t.append(title).append("   ").append(count()).append(' ').append(unit()).append('\n');
        t.append("fps ").append(Math.round(stats.fps(1f))).append("   avg ");
        ms(stats.averageMs(1f));
        t.append("   1% low ");
        ms(stats.percentileMs(1f, 0.99f));
        t.append("   worst ");
        ms(stats.worstMs(1f));
        t.append(" ms").append(vsync ? "   vsync" : "").append('\n');
        t.append("fixed ");
        ms(fixedMs);
        t.append("  update ");
        ms(updateMs);
        t.append("  render ");
        ms(renderMs);
        t.append(" ms   draws ").append(drawCalls);
        if (profiler.isEnabled()) {
            t.append("  binds ").append(textureBinds).append("  shaders ").append(shaderSwitches)
                    .append("  (GL profiler)");
        }
        t.append('\n');
        t.append("heap ").append(Gdx.app.getJavaHeap() / (1024 * 1024)).append(" MB   ");
        for (Part p : parts) {
            p.stats(t);
            t.append("   ");
        }
        if (allOptions.length > 0) {
            t.append('\n');
            int index = 0;
            for (int k = 0; k < parts.length; k++) {
                String[] names = partOptions[k];
                for (int i = 0; i < names.length && index < 5; i++, index++) {
                    t.append(index + 1).append(' ').append(names[i]).append(parts[k].option(i) ? " ON   " : " off   ");
                }
            }
        }
        if (dev) {
            t.append("\nDEV BUILD: not representative, measure a release build");
        }
        hud.setText(t);
        StringBuilder s = statusText;
        s.setLength(0);
        if (ramp.state() != Ramp.State.WARMING && ramp.state() != Ramp.State.RAMPING) {
            s.append(message);
        }
        if (ramp.state() == Ramp.State.WARMING) {
            s.append("ramp: warming up");
        } else if (ramp.state() == Ramp.State.RAMPING) {
            s.append("ramp: adding while within 60 fps, best so far ").append(ramp.boundary());
        }
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        if (s.length() == 0) {
            s.append(android ? HINT_TOUCH : HINT_KEYS);
        }
        status.setText(s);
    }

    /** Milliseconds with two decimals, without allocating. */
    private void ms(float value) {
        int hundredths = Math.round(value * 100f);
        text.append(hundredths / 100).append('.');
        int rest = hundredths % 100;
        text.append(rest < 10 ? "0" : "").append(rest);
    }

    @Override
    protected void exit() {
        input.popContext();
        profiler.disable();
        Gdx.graphics.setVSync(true);
        context().renderer().post().clear();
        if (lighting != null) {
            lighting.dispose();
        }
        for (Part p : parts) {
            p.dispose();
        }
    }
}
