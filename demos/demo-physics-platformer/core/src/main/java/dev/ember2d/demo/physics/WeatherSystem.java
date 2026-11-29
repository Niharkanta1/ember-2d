package dev.ember2d.demo.physics;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.audio.Audio;
import dev.ember2d.core.Time;
import dev.ember2d.light.Lighting;
import dev.ember2d.render.LayerContent;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.post.ChromaticAberration;
import dev.ember2d.render.post.ColorGrade;
import java.util.Random;

/**
 * Weather over the level (F-036): {@code storm} is slanted rain and lightning (the ambient light flashes, the grade
 * brightens, thunder follows), {@code drips} are slow drops in a cave. Drawn in its render layer after the lighting,
 * so drops stay visible in the dark.
 */
final class WeatherSystem implements LayerContent {

    private static final int RAIN = 260;
    private static final int DRIPS = 40;

    private final Renderer renderer;
    private final Time time;
    private final Lighting lighting;
    private final Audio audio;
    private final String kind;
    private final String layer;
    private final TextureRegion pixel;
    private final float[] x;
    private final float[] y;
    private final float[] speed;
    private final Random random = new Random(7);
    private final Rectangle view = new Rectangle();
    private final Color ambient = new Color();
    private float nextFlash = 8f;
    private float flash;
    private float thunderIn = -1f;
    private ColorGrade grade;
    private ChromaticAberration aberration;

    WeatherSystem(Renderer renderer, Time time, Lighting lighting, Audio audio, String kind, String layer,
            TextureRegion pixel) {
        this.renderer = renderer;
        this.time = time;
        this.lighting = lighting;
        this.audio = audio;
        this.kind = kind;
        this.layer = layer;
        this.pixel = pixel;
        int n = kind.equals("storm") ? RAIN : kind.equals("drips") ? DRIPS : 0;
        x = new float[n];
        y = new float[n];
        speed = new float[n];
        for (int i = 0; i < n; i++) {
            x[i] = random.nextFloat();
            y[i] = random.nextFloat();
            speed[i] = 0.7f + random.nextFloat() * 0.6f;
        }
        if (lighting != null) {
            ambient.set(lighting.environment().ambient);
        }
    }

    /** The grade and aberration lightning plays with (may be null). */
    void effects(ColorGrade grade, ChromaticAberration aberration) {
        this.grade = grade;
        this.aberration = aberration;
    }

    /** Moves the drops and the storm; call once per frame. */
    void update() {
        float delta = time.delta();
        boolean storm = kind.equals("storm");
        float fall = storm ? 1.6f : 0.35f;
        for (int i = 0; i < x.length; i++) {
            y[i] -= fall * speed[i] * delta;
            if (storm) {
                x[i] += 0.25f * delta;
            }
            if (y[i] < 0f) {
                y[i] += 1f;
                x[i] = random.nextFloat();
            }
            x[i] -= MathUtils.floor(x[i]);
        }
        if (storm) {
            lightning(delta);
        }
        if (aberration != null) {
            aberration.amount = Math.max(0f, aberration.amount - delta * 2.5f);
        }
    }

    /** Called when the hero is hurt: a short colour split (F-034). */
    void hit() {
        if (aberration != null) {
            aberration.enabled = true;
            aberration.amount = 1f;
        }
    }

    private void lightning(float delta) {
        nextFlash -= delta;
        if (nextFlash <= 0f) {
            nextFlash = 5f + random.nextFloat() * 6f;
            flash = 1f;
            thunderIn = 0.4f + random.nextFloat() * 0.8f;
        }
        if (thunderIn > 0f) {
            thunderIn -= delta;
            if (thunderIn <= 0f && audio != null) {
                audio.playVaried("sfx.thunder", 0.1f);
            }
        }
        if (flash > 0f) {
            flash = Math.max(0f, flash - delta * 3.5f);
        }
        // a double flicker: bright, a dip, bright again
        float k = flash > 0.75f ? 1f : flash > 0.55f ? 0.3f : flash;
        if (lighting != null) {
            lighting.environment().ambient.set(ambient).lerp(0.85f, 0.9f, 1f, 1f, k * 0.65f);
        }
        if (grade != null) {
            grade.exposure = 1f + k * 0.3f;
        }
    }

    @Override
    public void drawLayer(String name, Batch batch) {
        if (!name.equals(layer) || x.length == 0) {
            return;
        }
        com.badlogic.gdx.graphics.OrthographicCamera cam = renderer.worldCamera();
        float w = cam.viewportWidth * cam.zoom;
        float h = cam.viewportHeight * cam.zoom;
        view.set(cam.position.x - w / 2f, cam.position.y - h / 2f, w, h);
        boolean storm = kind.equals("storm");
        float px = 1f / renderer.pixelsPerUnit();
        Color previous = batch.getColor().cpy();
        batch.setColor(0.7f, 0.8f, 1f, storm ? 0.45f : 0.6f);
        for (int i = 0; i < x.length; i++) {
            float dx = view.x + x[i] * view.width;
            float dy = view.y + y[i] * view.height;
            if (storm) {
                batch.draw(pixel, dx, dy, 0f, 0f, px, 10f * px, 1f, 1f, 14f);
            } else {
                batch.draw(pixel, dx, dy, px, 2f * px);
            }
        }
        batch.setColor(previous);
    }
}
