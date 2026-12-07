package dev.ember2d.box2d;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.Body;
import com.badlogic.gdx.physics.box2d.BodyDef;
import com.badlogic.gdx.physics.box2d.Box2D;
import com.badlogic.gdx.physics.box2d.CircleShape;
import com.badlogic.gdx.physics.box2d.Contact;
import com.badlogic.gdx.physics.box2d.ContactImpulse;
import com.badlogic.gdx.physics.box2d.ContactListener;
import com.badlogic.gdx.physics.box2d.Fixture;
import com.badlogic.gdx.physics.box2d.FixtureDef;
import com.badlogic.gdx.physics.box2d.Manifold;
import com.badlogic.gdx.physics.box2d.PolygonShape;
import com.badlogic.gdx.physics.box2d.Shape;
import com.badlogic.gdx.physics.box2d.WorldManifold;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntIntMap;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.IntSet;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember2d.collision.RayHit;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.collision.TriggerEntered;
import dev.ember2d.collision.TriggerExited;
import dev.ember2d.core.Log;
import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.core.Time;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.tilemap.TileShape;
import dev.ember2d.tilemap.TileShapeUse;
import dev.ember2d.tilemap.TileShapes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Steps a Box2D world in the fixed phase (F-006B). Every step it makes bodies for new {@code Transform} +
 * {@link RigidBody} entities, destroys the bodies of entities that are gone or lost their {@code RigidBody}, steps
 * the simulation and writes dynamic and kinematic bodies back into their {@code Transform}. Sensor overlaps are
 * queued as {@code TriggerEntered}/{@code TriggerExited}, solid contacts as {@link ContactBegan}/{@link ContactEnded}.
 *
 * <p>Call {@link #dispose()} in the scene's {@code exit()}; it destroys the Box2D world and every body.
 */
@PublicApi
public final class Box2dSystem extends EntitySystem implements Disposable {

    private static final Log LOG = Log.get("box2d");

    private static final int VELOCITY_ITERATIONS = 8;
    private static final int POSITION_ITERATIONS = 3;
    private static boolean initialised;

    private final EventBus events;
    private final Time time;
    private final com.badlogic.gdx.physics.box2d.World physics;
    private final IntMap<Body> bodies = new IntMap<>();
    private final IntSet seen = new IntSet();
    private final List<Body> tileBodies = new ArrayList<>();
    private final List<Object> pending = new ArrayList<>();
    private final Vector2 tmp = new Vector2();
    private final Vector2 tmp2 = new Vector2();
    /** One-way contacts that started as "passing": they stay off until the bodies separate. */
    private final ObjectMap<Fixture, ObjectSet<Fixture>> passing = new ObjectMap<>();
    private final IntIntMap dropping = new IntIntMap();
    private final IntSet queryFound = new IntSet();
    private long steps;
    private final Joints joints;
    private final Water water = new Water();
    private final IntSet breaking = new IntSet();
    private final IntArray breakList = new IntArray();
    private final Map<String, Object> shardOverrides = new HashMap<>();
    private PrefabLibrary prefabs;
    private boolean disposed;

    /** Marks one-way fixtures (their user data). */
    static final Object ONE_WAY = new Object() {
        @Override
        public String toString() {
            return "oneWay";
        }
    };

    public Box2dSystem(World world, EventBus events, Time time, float gravityX, float gravityY) {
        super(Phase.FIXED, world.family(Transform.class, RigidBody.class));
        this.events = Objects.requireNonNull(events, "events");
        this.time = Objects.requireNonNull(time, "time");
        init();
        physics = new com.badlogic.gdx.physics.box2d.World(new Vector2(gravityX, gravityY), true);
        physics.setContactListener(new Contacts());
        joints = new Joints(physics, bodies, pending);
    }

    /** The prefabs {@link Breakable} bodies spawn their shards from; without it, broken bodies leave no shards. */
    public void setPrefabs(PrefabLibrary prefabs) {
        this.prefabs = prefabs;
    }

    /** Joints that exist in the Box2D world. */
    public int jointCount() {
        return joints.count();
    }

    private static synchronized void init() {
        if (!initialised) {
            Box2D.init();
            initialised = true;
        }
    }

    /**
     * Adds the grid's solid cells as static boxes, one per run of solid cells in a row; runs of one-way cells become
     * one-way fixtures (F-033). Tile bodies produce no contact events.
     */
    public void addTileGrid(TileGrid grid) {
        Objects.requireNonNull(grid, "grid");
        requireOpen();
        float cw = grid.cellWidth();
        float ch = grid.cellHeight();
        PolygonShape box = new PolygonShape();
        try {
            for (int y = 0; y < grid.height(); y++) {
                int x = 0;
                while (x < grid.width()) {
                    if (!grid.solid(x, y) && !grid.oneWay(x, y)) {
                        x++;
                        continue;
                    }
                    boolean oneWay = grid.oneWay(x, y);
                    int start = x;
                    while (x < grid.width() && oneWay == grid.oneWay(x, y) && (oneWay || grid.solid(x, y))) {
                        x++;
                    }
                    BodyDef def = new BodyDef();
                    def.type = BodyDef.BodyType.StaticBody;
                    def.position.set((start + x) * cw / 2f, (y + 0.5f) * ch);
                    Body body = physics.createBody(def);
                    box.setAsBox((x - start) * cw / 2f, ch / 2f);
                    Fixture fixture = body.createFixture(box, 0f);
                    fixture.setFriction(0.6f);
                    if (oneWay) {
                        fixture.setUserData(ONE_WAY);
                    }
                    tileBodies.add(body);
                }
            }
        } finally {
            box.dispose();
        }
    }

    /**
     * Adds every COLLISION shape drawn on the map's tiles (F-067) as a fixture of one static body: rectangles and convex
     * polygons of up to 8 points become polygons, circles become circles, and larger or concave polygons, ellipses and
     * polylines become chains. A shape with {@code oneWay=true} becomes a one-way fixture. Shapes too small for Box2D
     * are skipped with a warning. Returns the number of fixtures.
     */
    public int addTileShapes(TileShapes shapes) {
        Objects.requireNonNull(shapes, "shapes");
        requireOpen();
        Body body = null;
        int fixtures = 0;
        int skipped = 0;
        for (int i = 0; i < shapes.size(); i++) {
            TileShape s = shapes.get(i);
            if (!s.has(TileShapeUse.COLLISION)) {
                continue;
            }
            Shape shape = TileShapeFixtures.shape(s);
            if (shape == null) {
                skipped++;
                continue;
            }
            try {
                if (body == null) {
                    BodyDef def = new BodyDef();
                    def.type = BodyDef.BodyType.StaticBody;
                    body = physics.createBody(def);
                    tileBodies.add(body);
                }
                Fixture fixture = body.createFixture(shape, 0f);
                fixture.setFriction(0.6f);
                if (s.oneWay()) {
                    fixture.setUserData(ONE_WAY);
                }
                fixtures++;
            } finally {
                shape.dispose();
            }
        }
        if (skipped > 0) {
            LOG.warn("Tile shapes: " + skipped + " collision shape(s) too small or degenerate for Box2D, skipped");
        }
        return fixtures;
    }

    /** Bodies of entities (tile bodies not counted). */
    public int bodyCount() {
        return bodies.size;
    }

    @Override
    protected void begin() {
        seen.clear();
    }

    @Override
    protected void process(int entity, float delta) {
        if (disposed) {
            return;
        }
        seen.add(entity);
        if (!bodies.containsKey(entity)) {
            create(entity, world().get(entity, Transform.class), world().get(entity, RigidBody.class));
        }
        joints.collect(world(), entity);
    }

    @Override
    protected void end() {
        if (disposed) {
            return;
        }
        // Bodies whose entity is gone or lost its RigidBody.
        IntMap.Keys keys = bodies.keys();
        List<Integer> stale = new ArrayList<>();
        while (keys.hasNext) {
            int entity = keys.next();
            if (!seen.contains(entity)) {
                stale.add(entity);
            }
        }
        joints.validate(world());
        for (int entity : stale) {
            destroy(entity);
        }
        joints.make(world());
        water.apply(world(), bodies, physics.getGravity());

        physics.step(time.fixedDelta(), VELOCITY_ITERATIONS, POSITION_ITERATIONS);
        steps++;
        countDownDrops();
        joints.checkBreaks(1f / time.fixedDelta());
        breakBodies();

        for (IntMap.Entry<Body> e : bodies) {
            Body body = e.value;
            if (body.getType() == BodyDef.BodyType.StaticBody) {
                continue;
            }
            Transform t = world().get(e.key, Transform.class);
            if (t != null) {
                Vector2 p = body.getPosition();
                t.position.set(p.x, p.y);
                t.rotation = body.getAngle() * MathUtils.radiansToDegrees;
            }
        }
        flushEvents();
    }

    private void create(int entity, Transform t, RigidBody rb) {
        BodyDef def = new BodyDef();
        def.type = switch (rb.type) {
            case STATIC -> BodyDef.BodyType.StaticBody;
            case KINEMATIC -> BodyDef.BodyType.KinematicBody;
            case DYNAMIC -> rb.kinematicOverride ? BodyDef.BodyType.KinematicBody : BodyDef.BodyType.DynamicBody;
        };
        def.position.set(t.position);
        def.angle = t.rotation * MathUtils.degreesToRadians;
        def.fixedRotation = rb.fixedRotation;
        def.bullet = rb.bullet;
        def.gravityScale = rb.gravityScale;
        def.linearDamping = rb.linearDamping;
        def.angularDamping = rb.angularDamping;
        def.linearVelocity.set(rb.velocityX, rb.velocityY);
        def.angularVelocity = rb.angularVelocity * MathUtils.degreesToRadians;
        Body body = physics.createBody(def);
        body.setUserData(entity);

        Shape shape;
        if (rb.shape == BodyShape.CIRCLE) {
            CircleShape circle = new CircleShape();
            circle.setRadius(rb.radius);
            circle.setPosition(rb.offset);
            shape = circle;
        } else {
            PolygonShape box = new PolygonShape();
            float hw = rb.width / 2f;
            float hh = rb.height / 2f;
            float c = Math.min(rb.chamfer, Math.min(hw, hh) * 0.9f);
            if (c > 0f) {
                float ox = rb.offset.x;
                float oy = rb.offset.y;
                box.set(new float[] {
                    ox - hw + c, oy - hh, ox + hw - c, oy - hh, ox + hw, oy - hh + c, ox + hw, oy + hh - c,
                    ox + hw - c, oy + hh, ox - hw + c, oy + hh, ox - hw, oy + hh - c, ox - hw, oy - hh + c});
            } else {
                box.setAsBox(hw, hh, rb.offset, 0f);
            }
            shape = box;
        }
        try {
            FixtureDef fd = new FixtureDef();
            fd.shape = shape;
            fd.density = rb.density;
            fd.friction = rb.friction;
            fd.restitution = rb.restitution;
            fd.isSensor = rb.sensor;
            fd.filter.categoryBits = (short) rb.category;
            fd.filter.maskBits = (short) rb.mask;
            fd.filter.groupIndex = (short) rb.group;
            Fixture fixture = body.createFixture(fd);
            if (rb.oneWay) {
                fixture.setUserData(ONE_WAY);
            }
        } finally {
            shape.dispose();
        }
        rb.body = body;
        rb.transform = t;
        bodies.put(entity, body);
    }

    private void destroy(int entity) {
        Body body = bodies.remove(entity);
        dropping.remove(entity, 0);
        if (body == null) {
            return;
        }
        joints.forgetBody(body);
        if (water.isWater(entity)) {
            water.forgetWater(entity);
        }
        for (Fixture f : body.getFixtureList()) {
            forgetPassing(f);
        }
        RigidBody rb = world().isAlive(entity) ? world().get(entity, RigidBody.class) : null;
        if (rb != null && rb.body == body) {
            rb.body = null;
        }
        physics.destroyBody(body);
    }

    private void flushEvents() {
        for (Object event : pending) {
            if (alive(event)) {
                events.queue(event);
            }
        }
        pending.clear();
    }

    private boolean alive(Object event) {
        World w = world();
        if (event instanceof TriggerEntered e) {
            return w.isAlive(e.trigger()) && w.isAlive(e.actor());
        } else if (event instanceof TriggerExited e) {
            return w.isAlive(e.trigger()) && w.isAlive(e.actor());
        } else if (event instanceof ContactBegan e) {
            return w.isAlive(e.a()) && w.isAlive(e.b());
        } else if (event instanceof ContactEnded e) {
            return w.isAlive(e.a()) && w.isAlive(e.b());
        } else if (event instanceof EnteredWater e) {
            return w.isAlive(e.entity()) && w.isAlive(e.water());
        } else if (event instanceof LeftWater e) {
            return w.isAlive(e.entity()) && w.isAlive(e.water());
        } else if (event instanceof JointBroken e) {
            return w.isAlive(e.entity());
        } else if (event instanceof BodyBroken) {
            return true;   // the entity is being destroyed: the event is its last word
        }
        return false;
    }

    /** Destroys the {@link Breakable} bodies hit hard enough in this step, spawning their shards. */
    private void breakBodies() {
        if (breaking.size == 0) {
            return;
        }
        breakList.clear();
        IntSet.IntSetIterator it = breaking.iterator();
        while (it.hasNext) {
            breakList.add(it.next());
        }
        breaking.clear();
        for (int i = 0; i < breakList.size; i++) {
            int entity = breakList.get(i);
            Body body = bodies.get(entity);
            Breakable b = world().isAlive(entity) ? world().get(entity, Breakable.class) : null;
            if (body == null || b == null) {
                continue;
            }
            Vector2 p = body.getPosition();
            float x = p.x;
            float y = p.y;
            Vector2 v = body.getLinearVelocity();
            float vx = v.x;
            float vy = v.y;
            if (prefabs != null && b.shardPrefab != null && b.shards > 0) {
                RigidBody rb = world().get(entity, RigidBody.class);
                float spreadX = rb == null ? 0.25f : rb.width / 4f;
                float spreadY = rb == null ? 0.25f : rb.height / 4f;
                for (int s = 0; s < b.shards; s++) {
                    shardOverrides.clear();
                    shardOverrides.put("RigidBody.velocityX", vx + MathUtils.random(-1.5f, 1.5f));
                    shardOverrides.put("RigidBody.velocityY", vy + MathUtils.random(0.5f, 2.5f));
                    shardOverrides.put("RigidBody.angularVelocity", MathUtils.random(-360f, 360f));
                    prefabs.spawn(world(), b.shardPrefab, x + MathUtils.random(-spreadX, spreadX),
                            y + MathUtils.random(-spreadY, spreadY), shardOverrides);
                }
            }
            world().destroy(entity);
            pending.add(new BodyBroken(entity, x, y, vx, vy));
        }
    }

    // ---- body API (F-033) ----

    /** How many steps the world has taken; contacts and positions change only when this does. */
    public long steps() {
        return steps;
    }

    /** Fills {@code out} with the entity's touching contacts after the last step; returns how many. */
    public int contacts(int entity, ContactList out) {
        out.clear();
        Body body = disposed ? null : bodies.get(entity);
        if (body == null) {
            return 0;
        }
        for (Contact contact : physics.getContactList()) {
            if (!contact.isTouching() || !contact.isEnabled()) {
                continue;
            }
            Fixture fa = contact.getFixtureA();
            Fixture fb = contact.getFixtureB();
            boolean isA = fa.getBody() == body;
            if (!isA && fb.getBody() != body) {
                continue;
            }
            if (fa.isSensor() || fb.isSensor()) {
                continue;
            }
            Fixture otherFixture = isA ? fb : fa;
            Body other = otherFixture.getBody();
            WorldManifold m = contact.getWorldManifold();
            Vector2 n = m.getNormal();   // from A to B
            float nx = isA ? -n.x : n.x;
            float ny = isA ? -n.y : n.y;
            float px;
            float py;
            int points = m.getNumberOfContactPoints();
            if (points == 0) {
                px = body.getPosition().x;
                py = body.getPosition().y;
            } else {
                Vector2[] ps = m.getPoints();
                px = points == 2 ? (ps[0].x + ps[1].x) / 2f : ps[0].x;
                py = points == 2 ? (ps[0].y + ps[1].y) / 2f : ps[0].y;
            }
            Vector2 v = other.getLinearVelocityFromWorldPoint(tmp2.set(px, py));
            boolean dynamic = other.getType() == BodyDef.BodyType.DynamicBody;
            out.add(entityOf(other), nx, ny, px, py, v.x, v.y, dynamic ? other.getMass() : 0f, dynamic,
                    otherFixture.getUserData() == ONE_WAY);
        }
        return out.size();
    }

    /**
     * Adds the entities whose fixtures' bounding boxes overlap the area and whose category matches {@code mask}
     * (each once; tiles not included). Returns how many were added.
     */
    public int queryBox(float x0, float y0, float x1, float y1, int mask, IntArray out) {
        if (disposed) {
            return 0;
        }
        int before = out.size;
        queryFound.clear();
        physics.QueryAABB(fixture -> {
            int e = entityOf(fixture.getBody());
            if (e != World.NONE && (fixture.getFilterData().categoryBits & mask) != 0 && queryFound.add(e)) {
                out.add(e);
            }
            return true;
        }, Math.min(x0, x1), Math.min(y0, y1), Math.max(x0, x1), Math.max(y0, y1));
        return out.size - before;
    }

    /**
     * The closest non-sensor fixture along the ray whose category matches {@code mask}. Tiles always count (reported
     * with {@code tile = true}).
     */
    public boolean raycast(float x0, float y0, float x1, float y1, int mask, RayHit out) {
        if (disposed || (x0 == x1 && y0 == y1)) {
            return false;
        }
        boolean[] hit = {false};
        float length = (float) Math.hypot(x1 - x0, y1 - y0);
        physics.rayCast((fixture, point, normal, fraction) -> {
            if (fixture.isSensor()) {
                return -1f;
            }
            int e = entityOf(fixture.getBody());
            if (e != World.NONE && (fixture.getFilterData().categoryBits & mask) == 0) {
                return -1f;
            }
            hit[0] = true;
            out.entity = e;
            out.tile = e == World.NONE;
            out.x = point.x;
            out.y = point.y;
            out.normalX = normal.x;
            out.normalY = normal.y;
            out.distance = fraction * length;
            return fraction;   // keep looking for something closer
        }, tmp.set(x0, y0), tmp2.set(x1, y1));
        return hit[0];
    }

    /** One-way fixtures let the entity's body through for the next {@code ticks} steps (drop through a platform). */
    public void dropThrough(int entity, int ticks) {
        if (ticks > 0) {
            dropping.put(entity, ticks);
        }
    }

    private void countDownDrops() {
        if (dropping.size == 0) {
            return;
        }
        IntIntMap.Entries entries = dropping.entries();
        while (entries.hasNext) {
            IntIntMap.Entry e = entries.next();
            if (e.value <= 1) {
                entries.remove();
            } else {
                dropping.put(e.key, e.value - 1);
            }
        }
    }

    static int entityOf(Body body) {
        return body.getUserData() instanceof Integer e ? e : World.NONE;
    }

    private boolean isPassing(Fixture a, Fixture b) {
        ObjectSet<Fixture> set = passing.get(a);
        return set != null && set.contains(b);
    }

    private void markPassing(Fixture a, Fixture b) {
        ObjectSet<Fixture> set = passing.get(a);
        if (set == null) {
            set = new ObjectSet<>(4);
            passing.put(a, set);
        }
        set.add(b);
    }

    private void unmarkPassing(Fixture a, Fixture b) {
        ObjectSet<Fixture> set = passing.get(a);
        if (set != null) {
            set.remove(b);
            if (set.isEmpty()) {
                passing.remove(a);
            }
        }
    }

    private void forgetPassing(Fixture f) {
        passing.remove(f);
        for (ObjectSet<Fixture> set : passing.values()) {
            set.remove(f);
        }
    }

    /**
     * The one-way rule: the contact is solid only when the other body is above the platform surface (the normal
     * from the platform points along its up vector) and not moving up through it. A contact that starts as passing
     * stays off until the bodies separate, so nothing is snapped up halfway through.
     */
    private void oneWay(Contact contact, Fixture platform, Fixture other, boolean platformIsA) {
        if (isPassing(platform, other)) {
            contact.setEnabled(false);
            return;
        }
        int e = entityOf(other.getBody());
        if (e != World.NONE && dropping.containsKey(e)) {
            markPassing(platform, other);
            contact.setEnabled(false);
            return;
        }
        Body pb = platform.getBody();
        float angle = pb.getAngle();
        float upX = -MathUtils.sin(angle);
        float upY = MathUtils.cos(angle);
        Vector2 n = contact.getWorldManifold().getNormal();
        float nx = platformIsA ? n.x : -n.x;   // from the platform to the other body
        float ny = platformIsA ? n.y : -n.y;
        Body ob = other.getBody();
        Vector2 vo = ob.getLinearVelocity();
        float vox = vo.x;
        float voy = vo.y;
        Vector2 vp = pb.getLinearVelocityFromWorldPoint(ob.getWorldCenter());
        float rising = (vox - vp.x) * upX + (voy - vp.y) * upY;
        if (nx * upX + ny * upY < 0.7f || rising > 0.5f) {
            markPassing(platform, other);
            contact.setEnabled(false);
        }
    }

    /** Visits every joint (debug drawing). */
    void forEachJoint(Consumer<com.badlogic.gdx.physics.box2d.Joint> visitor) {
        if (!disposed) {
            joints.forEach(visitor);
        }
    }

    /** Visits every body, including tile bodies (debug drawing). */
    void forEachBody(Consumer<Body> visitor) {
        if (disposed) {
            return;
        }
        Array<Body> all = new Array<>(physics.getBodyCount());
        physics.getBodies(all);
        for (Body body : all) {
            visitor.accept(body);
        }
    }

    /** Destroys the Box2D world and every body; the system does nothing afterwards. Safe to call twice. */
    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        for (IntMap.Entry<Body> e : bodies) {
            RigidBody rb = world().isAlive(e.key) ? world().get(e.key, RigidBody.class) : null;
            if (rb != null) {
                rb.body = null;
            }
        }
        bodies.clear();
        tileBodies.clear();
        passing.clear();
        dropping.clear();
        joints.dispose();
        water.clear();
        breaking.clear();
        pending.clear();
        physics.dispose();
    }

    private void requireOpen() {
        if (disposed) {
            throw new IllegalStateException("The Box2D world was disposed");
        }
    }

    /** Collects contact events during the step; they are queued after it, for entities that still exist. */
    private final class Contacts implements ContactListener {

        @Override
        public void beginContact(Contact contact) {
            record(contact, true);
        }

        @Override
        public void endContact(Contact contact) {
            unmarkPassing(contact.getFixtureA(), contact.getFixtureB());
            unmarkPassing(contact.getFixtureB(), contact.getFixtureA());
            record(contact, false);
        }

        private void record(Contact contact, boolean began) {
            Fixture fa = contact.getFixtureA();
            Fixture fb = contact.getFixtureB();
            Object ua = fa.getBody().getUserData();
            Object ub = fb.getBody().getUserData();
            if (!(ua instanceof Integer a) || !(ub instanceof Integer b)) {
                return;   // tile bodies
            }
            if (fa.isSensor() || fb.isSensor()) {
                if (fa.isSensor()) {
                    pending.add(began ? new TriggerEntered(a, b) : new TriggerExited(a, b));
                    water(a, fb, began);
                }
                if (fb.isSensor()) {
                    pending.add(began ? new TriggerEntered(b, a) : new TriggerExited(b, a));
                    water(b, fa, began);
                }
            } else {
                pending.add(began ? new ContactBegan(a, b) : new ContactEnded(a, b));
            }
        }

        /** A solid fixture entering or leaving a sensor that may be water. */
        private void water(int sensor, Fixture other, boolean began) {
            if (other.isSensor() || other.getBody().getType() != BodyDef.BodyType.DynamicBody) {
                return;
            }
            int entity = entityOf(other.getBody());
            if (began) {
                if (world().isAlive(sensor) && world().get(sensor, Buoyancy.class) != null
                        && water.enter(sensor, other)) {
                    pending.add(new EnteredWater(entity, sensor));
                }
            } else if (water.leave(sensor, other)) {
                pending.add(new LeftWater(entity, sensor));
            }
        }

        @Override
        public void preSolve(Contact contact, Manifold oldManifold) {
            Fixture fa = contact.getFixtureA();
            Fixture fb = contact.getFixtureB();
            if (fa.getUserData() == ONE_WAY && fb.getUserData() != ONE_WAY) {
                oneWay(contact, fa, fb, true);
            } else if (fb.getUserData() == ONE_WAY && fa.getUserData() != ONE_WAY) {
                oneWay(contact, fb, fa, false);
            }
        }

        @Override
        public void postSolve(Contact contact, ContactImpulse impulse) {
            int n = impulse.getCount();
            if (n == 0) {
                return;
            }
            float[] normal = impulse.getNormalImpulses();
            float max = 0f;
            for (int i = 0; i < n; i++) {
                max = Math.max(max, normal[i]);
            }
            checkBreak(contact.getFixtureA().getBody(), max);
            checkBreak(contact.getFixtureB().getBody(), max);
        }

        private void checkBreak(Body body, float impulse) {
            int entity = entityOf(body);
            if (entity == World.NONE || breaking.contains(entity) || !world().isAlive(entity)) {
                return;
            }
            Breakable b = world().get(entity, Breakable.class);
            if (b != null && impulse > b.threshold) {
                breaking.add(entity);
            }
        }
    }
}
