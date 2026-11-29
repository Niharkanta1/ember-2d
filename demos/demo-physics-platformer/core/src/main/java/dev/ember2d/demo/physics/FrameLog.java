package dev.ember2d.demo.physics;

import com.badlogic.gdx.Gdx;
import dev.ember2d.core.Log;

/**
 * Frame times for measuring runs (F-036): with the property {@code demo.fps} set (desktop {@code -D}, Android intent
 * extra), logs the frame rate, the average and the worst frame every three seconds under the category {@code fps}.
 */
final class FrameLog {

    private static final Log LOG = Log.get("fps");
    private static final float PERIOD = 3f;

    private final boolean on = System.getProperty("demo.fps") != null;
    private final String what;
    private float elapsed;
    private int frames;
    private float worst;

    FrameLog(String what) {
        this.what = what;
    }

    /** Call once per frame. */
    void frame() {
        if (!on || Gdx.graphics == null) {
            return;
        }
        float dt = Gdx.graphics.getDeltaTime();
        elapsed += dt;
        frames++;
        worst = Math.max(worst, dt);
        if (elapsed >= PERIOD) {
            LOG.info(String.format(java.util.Locale.ROOT, "%s: %.1f fps, frame %.2f ms average, %.2f ms worst",
                    what, frames / elapsed, elapsed * 1000f / frames, worst * 1000f));
            elapsed = 0f;
            frames = 0;
            worst = 0f;
        }
    }
}
