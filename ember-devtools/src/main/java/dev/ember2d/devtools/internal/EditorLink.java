package dev.ember2d.devtools.internal;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.Log;
import dev.ember2d.core.Phase;
import dev.ember2d.core.Time;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.World;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The game's end of the editor link (F-051). When the editor starts a game it sets {@code EMBER_EDITOR_LINK} to
 * {@code <port>:<token>}; this class connects to that loopback port on a daemon thread, says hello with the token and
 * queues the editor's commands. {@link #applyPending} runs them on the render thread at the start of each frame:
 * pause, resume, step and time scale act on {@link Time}; {@code entities}, {@code inspect} and {@code subscribe}
 * answer from the current {@link World} with the same field reads as the F1 Inspector ({@link FieldAccess});
 * {@code systems} lists the world's systems in run order with their families and the phase times (F-052).
 */
final class EditorLink implements Disposable {

    /** What the link reads and controls; the dev tools' state in a game, a fake world in tests. */
    interface Target {
        /** The current world, or null between scenes. */
        World world();

        Time time();

        /** The component registry, or null when there is none; used for the components' data names. */
        ComponentRegistry registry();
    }

    static final int MAX_HZ = 10;
    /** Entities listed in one answer, so the line stays well under {@link LinkProtocol#MAX_LINE}. */
    static final int MAX_ENTITIES = 5000;
    /** Longest text sent for a field the inspector cannot show as a value. */
    static final int MAX_TEXT = 200;
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final Log LOG = Log.get("devtools");

    private final Target target;
    private final String game;
    private final Queue<LinkMessage> pending = new ConcurrentLinkedQueue<>();
    private final Socket socket = new Socket();
    private final Map<Class<?>, String> dataNames = new HashMap<>();
    private final IntArray ids = new IntArray();
    private final List<Object> components = new ArrayList<>();
    private Thread thread;
    private Writer out;
    private volatile boolean connected;
    private volatile boolean closed;
    private boolean stateSent;
    private int subscribedEntity = World.NONE;
    private int subscriptionId;
    private long subscriptionPeriodNanos;
    private long nextSnapshotNanos;

    EditorLink(Target target, String game) {
        this.target = target;
        this.game = game == null ? "" : game;
    }

    /**
     * Connects to the editor named by {@code EMBER_EDITOR_LINK}, or returns null when the variable is absent (the
     * game was not started by the editor) or malformed (one warning).
     */
    static EditorLink startFromEnvironment(DevState state) {
        String value = System.getenv(LinkProtocol.ENVIRONMENT);
        if (value == null || value.isBlank()) {
            return null;
        }
        int colon = value.indexOf(':');
        int port;
        try {
            port = Integer.parseInt(value.substring(0, Math.max(colon, 0)).trim());
        } catch (NumberFormatException e) {
            port = -1;
        }
        String token = colon < 0 ? "" : value.substring(colon + 1).trim();
        if (port <= 0 || port > 65535 || token.isEmpty()) {
            LOG.warn(LinkProtocol.ENVIRONMENT + " is not <port>:<token>; the editor link is off");
            return null;
        }
        EditorLink link = new EditorLink(new Target() {
            private ComponentRegistry registry;
            private boolean registryLooked;

            @Override
            public World world() {
                return state.world();
            }

            @Override
            public Time time() {
                return state.context.time();
            }

            @Override
            public ComponentRegistry registry() {
                if (!registryLooked) {
                    registryLooked = true;
                    try {
                        registry = state.context.prefabs().registry();
                    } catch (IllegalStateException e) {
                        registry = null;   // a context without assets has no prefabs
                    }
                }
                return registry;
            }
        }, gameName());
        link.start(port, token);
        return link;
    }

    private static String gameName() {
        Path dir = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        Path name = dir.getFileName();
        return name == null ? "" : name.toString();
    }

    /** Connects on a daemon thread; commands arrive in {@link #applyPending}. */
    void start(int port, String token) {
        thread = new Thread(() -> run(port, token), "ember-editor-link");
        thread.setDaemon(true);
        thread.start();
    }

    private void run(int port, String token) {
        try {
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), CONNECT_TIMEOUT_MS);
            socket.setTcpNoDelay(true);
            synchronized (this) {
                out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            }
            send(LinkProtocol.encode("hello", 0, map("token", token, "protocol", LinkProtocol.VERSION, "game", game)));
            connected = true;
            LOG.info("Linked to the editor on port " + port);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                    StandardCharsets.UTF_8));
            String line;
            while (!closed && (line = LinkProtocol.readLine(in)) != null) {
                if (line.isBlank()) {
                    continue;
                }
                try {
                    pending.add(LinkProtocol.decode(line));
                } catch (IllegalArgumentException e) {
                    LOG.warn("Editor link: dropped a malformed line (" + e.getMessage() + ")");
                }
            }
        } catch (IOException e) {
            if (!closed) {
                LOG.warn("Editor link " + (connected ? "lost" : "not connected") + ": " + e.getMessage());
            }
        } finally {
            connected = false;
            closeSocket();
        }
    }

    /** Whether the editor is connected. */
    boolean connected() {
        return connected;
    }

    /** Runs the queued commands and sends a due live snapshot. Render thread, once per frame, before the game. */
    void applyPending() {
        if (!connected) {
            pending.clear();
            return;
        }
        if (!stateSent) {
            stateSent = true;
            send(state("ok", 0));
        }
        for (LinkMessage m; (m = pending.poll()) != null; ) {
            try {
                handle(m);
            } catch (RuntimeException e) {
                send(error(m.id(), m.type() + " failed: " + e.getMessage()));
            }
        }
        if (subscribedEntity != World.NONE && System.nanoTime() - nextSnapshotNanos >= 0) {
            nextSnapshotNanos = System.nanoTime() + subscriptionPeriodNanos;
            send(snapshot(subscriptionId, subscribedEntity));
        }
    }

    private void handle(LinkMessage m) {
        Time time = target.time();
        switch (m.type()) {
            case "pause" -> {
                time.setPaused(true);
                send(state("ok", m.id()));
            }
            case "resume" -> {
                time.setPaused(false);
                send(state("ok", m.id()));
            }
            case "step" -> {
                if (!time.paused()) {
                    send(error(m.id(), "step works while the game is paused"));
                } else {
                    time.step();
                    send(state("ok", m.id()));
                }
            }
            case "timeScale" -> {
                float value = m.body().getFloat("value", Float.NaN);
                if (!(value >= 0f && value <= 10f)) {
                    send(error(m.id(), "timeScale needs a value from 0 to 10"));
                } else {
                    time.setTimeScale(value);
                    send(state("ok", m.id()));
                }
            }
            case "entities" -> send(entities(m.id()));
            case "systems" -> send(systems(m.id()));
            case "inspect" -> send(snapshot(m.id(), m.body().getInt("entity", World.NONE)));
            case "subscribe" -> {
                int entity = m.body().getInt("entity", World.NONE);
                int hz = Math.min(MAX_HZ, m.body().getInt("hz", 0));
                if (hz <= 0 || entity == World.NONE) {
                    subscribedEntity = World.NONE;
                    send(state("ok", m.id()));
                } else {
                    subscribedEntity = entity;
                    subscriptionId = m.id();
                    subscriptionPeriodNanos = 1_000_000_000L / hz;
                    nextSnapshotNanos = System.nanoTime() + subscriptionPeriodNanos;
                    send(snapshot(m.id(), entity));
                }
            }
            default -> LOG.warn("Editor link: ignored a '" + m.type() + "' message");
        }
    }

    private String state(String type, int id) {
        Time time = target.time();
        return LinkProtocol.encode(type, id, map("paused", time.paused(), "timeScale", time.timeScale()));
    }

    private static String error(int id, String reason) {
        return LinkProtocol.encode("error", id, map("reason", reason));
    }

    private String entities(int id) {
        World world = target.world();
        List<Map<String, Object>> list = new ArrayList<>();
        boolean truncated = false;
        if (world != null) {
            ids.clear();
            world.entities(ids);
            for (int i = 0; i < ids.size; i++) {
                if (list.size() == MAX_ENTITIES) {
                    truncated = true;
                    break;
                }
                int e = ids.get(i);
                List<String> tags = new ArrayList<>();
                world.tags(e, tags);
                components.clear();
                world.components(e, components);
                List<String> types = new ArrayList<>();
                for (Object c : components) {
                    types.add(dataName(c.getClass()));
                }
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("entity", e);
                entry.put("name", world.name(e));
                entry.put("tags", tags);
                entry.put("components", types);
                list.add(entry);
            }
        }
        Time time = target.time();
        return LinkProtocol.encode("entities", id, map("list", list, "truncated", truncated,
                "paused", time.paused(), "timeScale", time.timeScale()));
    }

    /**
     * The current world's systems (F-052), per phase in {@link Phase} order with the phase's time in the last frame:
     * each system's full class name, index in its phase, enabled, runsWhenPaused, family (data names) and family
     * size. Read only; no world (between scenes) gives every phase with no systems.
     */
    String systems(int id) {
        World world = target.world();
        List<Map<String, Object>> phases = new ArrayList<>();
        List<EntitySystem> all = new ArrayList<>();
        if (world != null) {
            world.systems(all);
        }
        List<Class<?>> types = new ArrayList<>();
        for (Phase phase : Phase.values()) {
            List<Map<String, Object>> list = new ArrayList<>();
            int index = 0;
            for (EntitySystem s : all) {
                if (s.phase() != phase) {
                    continue;
                }
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("class", s.getClass().getName());
                entry.put("index", index++);
                entry.put("enabled", s.enabled);
                entry.put("runsWhenPaused", s.runsWhenPaused());
                types.clear();
                s.family().required(types);
                entry.put("required", dataNames(types));
                types.clear();
                s.family().excluded(types);
                entry.put("excluded", dataNames(types));
                entry.put("entities", s.family().size());
                list.add(entry);
            }
            double millis = world == null ? 0.0 : world.phaseNanos(phase) / 1_000_000.0;
            phases.add(map("phase", phase.name(), "millis", millis, "systems", list));
        }
        Time time = target.time();
        return LinkProtocol.encode("systems", id, map("phases", phases, "paused", time.paused(),
                "timeScale", time.timeScale()));
    }

    private List<String> dataNames(List<Class<?>> types) {
        List<String> out = new ArrayList<>(types.size());
        for (Class<?> t : types) {
            out.add(dataName(t));
        }
        return out;
    }

    /** The entity's components with their public field values, or an error when the entity is gone. */
    private String snapshot(int id, int entity) {
        World world = target.world();
        if (world == null || entity == World.NONE || !world.isAlive(entity)) {
            if (entity == subscribedEntity) {
                subscribedEntity = World.NONE;
            }
            return error(id, "entity " + (entity & 0xFFFFF) + " is gone");
        }
        components.clear();
        world.components(entity, components);
        Map<String, Object> values = new LinkedHashMap<>();
        for (Object component : components) {
            Map<String, Object> fields = new LinkedHashMap<>();
            for (FieldAccess.FieldView field : FieldAccess.fields(component, null)) {
                fields.put(field.name(), wire(field.kind(), field.get(component)));
            }
            values.put(dataName(component.getClass()), fields);
        }
        Time time = target.time();
        return LinkProtocol.encode("components", id, map("entity", entity, "name", world.name(entity),
                "values", values, "paused", time.paused(), "timeScale", time.timeScale()));
    }

    /** A field value in the scene file's JSON forms (F-049), so the editor can show and apply it. */
    static Object wire(FieldAccess.Kind kind, Object value) {
        if (value == null) {
            return null;
        }
        return switch (kind) {
            case INT, LONG, FLOAT, DOUBLE, BOOLEAN, STRING, ENUM -> value;
            case COLOR -> "#" + value;   // Color.toString(): rrggbbaa
            case VECTOR2 -> new float[] {((Vector2) value).x, ((Vector2) value).y};
            case RECTANGLE -> {
                Rectangle r = (Rectangle) value;
                yield map("x", r.x, "y", r.y, "width", r.width, "height", r.height);
            }
            case OTHER -> {
                if (value instanceof float[] floats) {
                    yield floats;
                }
                String text = String.valueOf(value);
                yield text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) + "..." : text;
            }
        };
    }

    private String dataName(Class<?> type) {
        return dataNames.computeIfAbsent(type, t -> {
            ComponentRegistry registry = target.registry();
            if (registry != null) {
                int i = registry.types().indexOf(t);
                if (i >= 0) {
                    return new ArrayList<>(registry.names()).get(i);
                }
            }
            return t.getSimpleName();
        });
    }

    private static Map<String, Object> map(Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            m.put((String) keyValues[i], keyValues[i + 1]);
        }
        return m;
    }

    private void send(String line) {
        synchronized (this) {
            if (out == null || closed) {
                return;
            }
            try {
                out.write(line);
                out.write('\n');
                out.flush();
                return;
            } catch (IOException e) {
                if (!closed) {
                    LOG.warn("Editor link lost: " + e.getMessage());
                }
            }
        }
        connected = false;
        closeSocket();
    }

    private void closeSocket() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // closing anyway
        }
    }

    /** Closes the socket; the link thread ends. */
    @Override
    public void dispose() {
        closed = true;
        connected = false;
        closeSocket();
        Thread t = thread;
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
