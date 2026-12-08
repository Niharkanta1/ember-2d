package dev.ember2d.devtools.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.app.EngineConfig;
import dev.ember2d.app.EngineContext;
import dev.ember2d.core.Phase;
import dev.ember2d.core.Time;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The game's end of the editor link (F-051), headless: this test plays the editor on a loopback socket and drives a
 * real {@link World} and {@link Time}.
 */
@Timeout(20)
class LinkServerTest {

    /** A game component that is not registered: sent under its simple class name. */
    public static final class Glow {
        public float radius = 2.5f;
        public final Color tint = new Color(1f, 0f, 0f, 1f);
        public Object other = "not a value";
    }

    private final World world = new World(true);
    private final Time time = new EngineContext.Builder(new EngineConfig()).build().time();
    private final ComponentRegistry registry = new ComponentRegistry();
    private ServerSocket editor;
    private Socket connection;
    private BufferedReader in;
    private Writer out;
    private EditorLink link;

    @AfterEach
    void close() throws IOException {
        if (link != null) {
            link.dispose();
        }
        if (connection != null) {
            connection.close();
        }
        if (editor != null) {
            editor.close();
        }
    }

    LinkServerTest() {
        world.registerComponent(Glow.class, Glow::new);
    }

    private void connect() throws IOException {
        editor = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        link = new EditorLink(new EditorLink.Target() {
            @Override
            public World world() {
                return world;
            }

            @Override
            public Time time() {
                return time;
            }

            @Override
            public ComponentRegistry registry() {
                return registry;
            }
        }, "test-game");
        link.start(editor.getLocalPort(), "secret");
        connection = editor.accept();
        connection.setSoTimeout(10_000);   // a missing answer fails the test instead of hanging it
        in = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8));
        out = new OutputStreamWriter(connection.getOutputStream(), StandardCharsets.UTF_8);
        waitFor(link::connected);
    }

    private JsonValue read() throws IOException {
        return LinkProtocol.decode(in.readLine()).body();
    }

    /** Runs frames until the game has answered, then reads the answer. */
    private JsonValue next() throws IOException {
        frames(() -> {
            try {
                return in.ready();
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        });
        return read();
    }

    private void send(String line) throws IOException {
        out.write(line + "\n");
        out.flush();
    }

    /** Runs frames until the condition holds. */
    private void frames(BooleanSupplier done) {
        waitFor(() -> {
            link.applyPending();
            return done.getAsBoolean();
        });
    }

    private static void waitFor(BooleanSupplier condition) {
        long end = System.nanoTime() + 10_000_000_000L;
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("timed out");
            }
            Thread.onSpinWait();
        }
    }

    @Test
    void saysHelloWithTheTokenAndQueuesCommandsUntilTheFrame() throws Exception {
        connect();
        JsonValue hello = read();
        assertThat(hello.getString("type")).isEqualTo("hello");
        assertThat(hello.getString("token")).isEqualTo("secret");
        assertThat(hello.getInt("protocol")).isEqualTo(1);
        assertThat(hello.getString("game")).isEqualTo("test-game");

        send("{\"type\":\"pause\",\"id\":1}");
        Thread.sleep(200);
        assertThat(time.paused()).as("nothing runs off the render thread").isFalse();
        frames(time::paused);
        JsonValue state = read();   // the first frame sends the current state
        assertThat(state.getString("type")).isEqualTo("ok");
        assertThat(state.getInt("id", 0)).isZero();
        JsonValue ok = read();
        assertThat(ok.getInt("id")).isEqualTo(1);
        assertThat(ok.getBoolean("paused")).isTrue();
    }

    @Test
    void pauseStepAndTimeScaleReachTheGameTime() throws Exception {
        connect();
        read();   // hello
        send("{\"type\":\"step\",\"id\":1}");
        next();   // the first frame sends the current state
        assertThat(next().getString("type")).as("step needs a paused game").isEqualTo("error");

        send("{\"type\":\"pause\",\"id\":2}");
        send("{\"type\":\"step\",\"id\":3}");
        send("{\"type\":\"timeScale\",\"id\":4,\"value\":0.5}");
        assertThat(next().getInt("id")).isEqualTo(2);
        JsonValue step = next();
        assertThat(step.getString("type")).isEqualTo("ok");
        assertThat(step.getInt("id")).isEqualTo(3);
        assertThat(next().getFloat("timeScale")).isEqualTo(0.5f);
        assertThat(time.paused()).isTrue();

        send("{\"type\":\"timeScale\",\"id\":5,\"value\":50}");
        send("{\"type\":\"resume\",\"id\":6}");
        assertThat(next().getString("type")).isEqualTo("error");
        assertThat(next().getBoolean("paused")).isFalse();
        assertThat(time.timeScale()).isEqualTo(0.5f);
    }

    @Test
    void entitiesAndInspectAnswerFromTheWorld() throws Exception {
        int player = world.create();
        world.setName(player, "Player");
        world.tag(player, "player");
        world.add(player, Transform.class).position.set(3.5f, 2f);
        int lamp = world.create();
        world.add(lamp, Glow.class);
        connect();
        read();   // hello

        send("{\"type\":\"entities\",\"id\":7}");
        next();   // the first frame sends the current state
        JsonValue entities = next();
        assertThat(entities.getInt("id")).isEqualTo(7);
        JsonValue first = entities.get("list").child;
        assertThat(first.getInt("entity")).isEqualTo(player);
        assertThat(first.getString("name")).isEqualTo("Player");
        assertThat(first.get("tags").asStringArray()).containsExactly("player");
        assertThat(first.get("components").asStringArray()).containsExactly("Transform");
        assertThat(first.next.get("components").asStringArray()).containsExactly("Glow");

        send("{\"type\":\"inspect\",\"id\":8,\"entity\":" + player + "}");
        JsonValue transform = next().get("values").get("Transform");
        assertThat(transform.get("position").asFloatArray()).containsExactly(3.5f, 2f);
        assertThat(transform.getFloat("rotation")).isZero();

        send("{\"type\":\"inspect\",\"id\":9,\"entity\":" + lamp + "}");
        JsonValue glow = next().get("values").get("Glow");
        assertThat(glow.getFloat("radius")).isEqualTo(2.5f);
        assertThat(glow.getString("tint")).isEqualTo("#ff0000ff");
        assertThat(glow.getString("other")).isEqualTo("not a value");

        world.destroy(lamp);
        send("{\"type\":\"inspect\",\"id\":10,\"entity\":" + lamp + "}");
        JsonValue gone = next();
        assertThat(gone.getString("type")).isEqualTo("error");
        assertThat(gone.getString("reason")).isEqualTo("entity " + (lamp & 0xFFFFF) + " is gone");
    }

    /** A game system in FIXED over Transform without Glow. */
    static final class MoveSystem extends EntitySystem {
        MoveSystem(World world) {
            super(Phase.FIXED, world.family(Transform.class).exclude(Glow.class));
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    /** A game system in UPDATE that keeps running while paused. */
    static final class GlowSystem extends EntitySystem {
        GlowSystem(World world) {
            super(Phase.UPDATE, world.family(Glow.class));
        }

        @Override
        public boolean runsWhenPaused() {
            return true;
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    @Test
    void systemsAreListedPerPhaseInRunOrder() throws Exception {
        world.add(world.create(), Transform.class);
        world.add(world.create(), Glow.class);
        world.addSystem(new GlowSystem(world));
        MoveSystem move = new MoveSystem(world);
        move.enabled = false;
        world.addSystem(move);
        connect();
        read();   // hello

        send("{\"type\":\"systems\",\"id\":9}");
        next();   // the first frame sends the current state
        JsonValue reply = next();
        assertThat(reply.getString("type")).isEqualTo("systems");
        assertThat(reply.getInt("id")).isEqualTo(9);
        JsonValue phases = reply.get("phases");
        assertThat(phases.size).isEqualTo(Phase.values().length);
        JsonValue fixed = phases.get(Phase.FIXED.ordinal());
        assertThat(fixed.getString("phase")).isEqualTo("FIXED");
        assertThat(fixed.getDouble("millis")).isGreaterThanOrEqualTo(0.0);
        JsonValue m = fixed.get("systems").child;
        assertThat(m.getString("class")).isEqualTo(MoveSystem.class.getName());
        assertThat(m.getInt("index")).isZero();
        assertThat(m.getBoolean("enabled")).isFalse();
        assertThat(m.getBoolean("runsWhenPaused")).isFalse();
        assertThat(m.get("required").asStringArray()).containsExactly("Transform");
        assertThat(m.get("excluded").asStringArray()).containsExactly("Glow");
        assertThat(m.getInt("entities")).isEqualTo(1);
        JsonValue g = phases.get(Phase.UPDATE.ordinal()).get("systems").child;
        assertThat(g.getString("class")).endsWith("GlowSystem");
        assertThat(g.getBoolean("runsWhenPaused")).isTrue();
        assertThat(g.getBoolean("enabled")).isTrue();
        assertThat(phases.get(Phase.INPUT.ordinal()).get("systems").size).isZero();
    }

    @Test
    void aSubscriptionSendsSnapshotsAtMostTenTimesASecond() throws Exception {
        int player = world.create();
        Transform t = world.add(player, Transform.class);
        connect();
        read();   // hello
        send("{\"type\":\"subscribe\",\"id\":11,\"entity\":" + player + ",\"hz\":60}");
        next();   // the first frame sends the current state
        assertThat(next().getInt("id")).as("first snapshot at once").isEqualTo(11);
        t.position.set(1f, 1f);
        long start = System.nanoTime();
        int[] sent = {0};
        frames(() -> {
            try {
                if (in.ready()) {
                    JsonValue snapshot = read();
                    assertThat(snapshot.getInt("id")).isEqualTo(11);
                    assertThat(snapshot.get("values").get("Transform").get("position").asFloatArray())
                            .containsExactly(1f, 1f);
                    sent[0]++;
                }
            } catch (IOException e) {
                throw new AssertionError(e);
            }
            return sent[0] == 2;
        });
        assertThat(System.nanoTime() - start).as("two periods of 100 ms").isGreaterThanOrEqualTo(150_000_000L);

        send("{\"type\":\"subscribe\",\"id\":12,\"entity\":" + player + ",\"hz\":0}");
        JsonValue stopped = next();
        while (stopped.getInt("id") == 11) {   // a snapshot sent before the request arrived
            stopped = next();
        }
        assertThat(stopped.getString("type")).isEqualTo("ok");
        assertThat(stopped.getInt("id")).isEqualTo(12);
    }

    @Test
    void aClosedEditorEndsTheLinkAndMalformedLinesAreDropped() throws Exception {
        connect();
        read();   // hello
        send("not json");
        send("{\"type\":\"pause\",\"id\":1}");
        frames(time::paused);
        assertThat(link.connected()).isTrue();
        connection.close();
        waitFor(() -> !link.connected());
        link.applyPending();   // nothing to do; no error
    }

    @Test
    void betweenScenesEveryPhaseIsEmpty() {
        EditorLink between = new EditorLink(new EditorLink.Target() {
            @Override
            public World world() {
                return null;
            }

            @Override
            public Time time() {
                return time;
            }

            @Override
            public ComponentRegistry registry() {
                return null;
            }
        }, "test-game");
        JsonValue reply = LinkProtocol.decode(between.systems(3)).body();
        assertThat(reply.get("phases").size).isEqualTo(Phase.values().length);
        for (JsonValue phase = reply.get("phases").child; phase != null; phase = phase.next) {
            assertThat(phase.get("systems").size).isZero();
            assertThat(phase.getDouble("millis")).isZero();
        }
        between.dispose();
    }

    @Test
    void wireFormsMatchTheSceneFile() {
        assertThat(EditorLink.wire(FieldAccess.Kind.VECTOR2, new Vector2(1f, 2f))).isEqualTo(new float[] {1f, 2f});
        assertThat(EditorLink.wire(FieldAccess.Kind.COLOR, new Color(0f, 1f, 0f, 0.5f))).isEqualTo("#00ff007f");
        assertThat(EditorLink.wire(FieldAccess.Kind.OTHER, "x".repeat(300))).asString()
                .hasSize(EditorLink.MAX_TEXT + 3);
    }
}
