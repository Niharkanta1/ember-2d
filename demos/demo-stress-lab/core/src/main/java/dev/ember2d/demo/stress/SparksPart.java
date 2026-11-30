package dev.ember2d.demo.stress;

import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.app.EngineContext;
import dev.ember2d.ecs.World;
import dev.ember2d.particles.Particles;
import dev.ember2d.render.SpriteRenderSystem;
import java.util.Random;

/**
 * Particle bursts all over the view (F-037, scene 5): libGDX particle effects through the engine's pooled
 * {@link Particles}. The count is the effects alive; each burst has up to 12 particles ({@code fx/hit.p}).
 */
final class SparksPart implements Part {

    static final int PARTICLES_PER_EFFECT = 12;

    private Particles particles;
    private Rectangle view;
    private int target;
    private boolean dust;
    private final Random random = new Random(5);

    @Override
    public String unit() {
        return "effects";
    }

    @Override
    public void setUp(EngineContext context, World world, SpriteRenderSystem sprites, Rectangle view) {
        this.view = view;
        particles = new Particles(context.assets(), context.renderer().pixelsPerUnit(), "fx");
        sprites.addLayerContent(particles);
    }

    @Override
    public int count() {
        return particles.active();
    }

    @Override
    public void add(int n) {
        target += n;
    }

    @Override
    public void remove(int n) {
        target = Math.max(0, target - n);
    }

    /** Keeps about {@code target} effects alive: finished ones are replaced at random places, up to 300 a frame. */
    @Override
    public void update(float delta) {
        particles.update(delta);
        int missing = Math.min(300, target - particles.active());
        for (int i = 0; i < missing; i++) {
            float x = view.x + random.nextFloat() * view.width;
            float y = view.y + random.nextFloat() * view.height;
            particles.spawn(dust && (i & 1) == 0 ? "fx.dust" : "fx.hit", x, y);
        }
    }

    @Override
    public int step() {
        return 100;
    }

    @Override
    public float rampRate() {
        return 150f;
    }

    @Override
    public void stats(StringBuilder out) {
        out.append("target ").append(target).append("   up to ").append(target * PARTICLES_PER_EFFECT)
                .append(" particles");
    }

    @Override
    public String[] options() {
        return new String[] {"dust too"};
    }

    @Override
    public boolean option(int index) {
        return dust;
    }

    @Override
    public void toggle(int index) {
        dust = !dust;
    }

    @Override
    public void dispose() {
        particles.clear();
    }
}
