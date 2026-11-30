package dev.ember2d.demo.stress;

import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.app.EngineContext;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.bullets.BulletHit;
import dev.ember2d.kit.bullets.BulletPatterns;
import dev.ember2d.kit.bullets.BulletRenderer;
import dev.ember2d.kit.bullets.BulletSystem;
import dev.ember2d.kit.bullets.BulletTarget;
import dev.ember2d.kit.bullets.BulletTypes;
import dev.ember2d.kit.bullets.BulletWorld;
import dev.ember2d.kit.bullets.Grazed;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;

/**
 * A bullet hell (F-037, scene 4): enemies across the top fire spirals, rings, aimed fans and waves without pause at
 * a ship weaving at the bottom. More and Less add and remove enemies; the count is the bullets alive.
 */
final class StormPart implements Part {

    static final String[] PATTERNS = {"pattern.spiral", "pattern.ring", "pattern.aimed", "pattern.wave"};
    static final String[] ENEMIES = {"skeleton", "slime"};

    private World world;
    private Rectangle view;
    private BulletWorld bullets;
    private BulletSystem system;
    private TextureAtlas atlas;
    private int ship;
    private final IntArray enemies = new IntArray();
    private final IntArray handles = new IntArray();
    private boolean collide = true;
    private int hits;
    private int grazes;
    private float time;

    @Override
    public String unit() {
        return "bullets";
    }

    @Override
    public void setUp(EngineContext context, World world, SpriteRenderSystem sprites, Rectangle view) {
        this.world = world;
        this.view = view;
        BulletTypes types = BulletTypes.parse(context.assets().get("bullets", JsonValue.class),
                context.assets().path("bullets"));
        bullets = new BulletWorld(524288, types);   // room past any frame budget: the cap must not be the limit
        bullets.setCullArea(new Rectangle(view.x - 2f, view.y - 2f, view.width + 4f, view.height + 4f));
        system = new BulletSystem(world, bullets, new BulletPatterns(context.assets(), types), context.events(), null,
                context.time());
        world.addSystem(system);
        world.addSystem(new Pilot(world));
        sprites.addLayerContent(new BulletRenderer(bullets, context.assets(), "bullets",
                context.renderer().pixelsPerUnit()));
        atlas = context.assets().get("atlas.shooter", TextureAtlas.class);
        ship = world.create();
        world.add(ship, new Transform()).teleport(view.x + view.width / 2f, view.y + 2f);
        Sprite s = world.add(ship, new Sprite());
        s.region = atlas.findRegion("player");
        s.origin.set(s.region.getRegionWidth() / 2f, s.region.getRegionHeight() / 2f);
        s.z = 5f;
        BulletTarget target = world.add(ship, new BulletTarget());
        target.radius = 0.15f;
        target.grazeRadius = 0.6f;
        context.events().on(BulletHit.class, e -> hits++);
        context.events().on(Grazed.class, e -> grazes++);
    }

    @Override
    public int count() {
        return bullets.size();
    }

    int enemies() {
        return enemies.size;
    }

    /** {@code n} is in bullets: about 150 bullets alive per enemy, so n / 150 enemies (at least one). */
    @Override
    public void add(int n) {
        int count = Math.max(1, Math.round(n / 150f));
        for (int i = 0; i < count; i++) {
            int index = enemies.size;
            int e = world.create();
            float x = view.x + 1.5f + MathUtils.random(view.width - 3f);
            float y = view.y + view.height * (0.6f + MathUtils.random(0.35f));
            world.add(e, new Transform()).teleport(x, y);
            Sprite s = world.add(e, new Sprite());
            s.region = atlas.findRegion(ENEMIES[index % ENEMIES.length]);
            s.origin.set(s.region.getRegionWidth() / 2f, s.region.getRegionHeight() / 2f);
            s.z = 4f;
            enemies.add(e);
            handles.add(system.run(PATTERNS[index % PATTERNS.length], e, ship, 2));
        }
    }

    @Override
    public void remove(int n) {
        int count = Math.max(1, Math.round(n / 150f));
        for (int i = 0; i < count && enemies.size > 0; i++) {
            system.stop(handles.pop());
            world.destroy(enemies.pop());
        }
    }

    @Override
    public int step() {
        return 600;
    }

    @Override
    public float rampRate() {
        return 300f;
    }

    @Override
    public void stats(StringBuilder out) {
        out.append("enemies ").append(enemies.size).append("   hits ").append(hits).append("   grazes ").append(grazes);
    }

    @Override
    public String[] options() {
        return new String[] {"ship collision"};
    }

    @Override
    public boolean option(int index) {
        return collide;
    }

    @Override
    public void toggle(int index) {
        collide = !collide;
        if (collide) {
            BulletTarget t = world.add(ship, new BulletTarget());
            t.radius = 0.15f;
            t.grazeRadius = 0.6f;
        } else {
            world.remove(ship, BulletTarget.class);
        }
    }

    /** The ship weaves on its own, so runs are hands-free and repeatable. */
    private final class Pilot extends EntitySystem {
        Pilot(World world) {
            super(Phase.FIXED, world.family(Marker.class));
        }

        @Override
        protected void begin() {
            time += 1f / 60f;
            Transform t = world().get(ship, Transform.class);
            if (t != null) {
                t.position.x = view.x + view.width / 2f + MathUtils.sin(time * 0.9f) * view.width * 0.4f;
                t.position.y = view.y + 2f + MathUtils.sin(time * 1.7f) * 1.2f;
            }
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    /** No entity has it: the pilot only uses begin(). */
    static final class Marker {
    }
}
