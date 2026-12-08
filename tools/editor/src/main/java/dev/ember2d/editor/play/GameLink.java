package dev.ember2d.editor.play;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The editor's end of the link to a game it started (F-051). {@link #listen} opens a loopback server socket on a free
 * port with a random token; the game, given {@link #environmentValue} in {@code EMBER_EDITOR_LINK}, connects back and
 * says hello with the token. A connection with a wrong token or protocol is closed. One game per link: when the
 * connection ends the link is {@link State#LOST} and does not accept another. Messages are read on a daemon thread
 * and handed to the render thread by {@link #drain}.
 */
public final class GameLink implements Closeable {

    public enum State { WAITING, CONNECTED, LOST, CLOSED }

    /** How long a new connection has to say hello. */
    static final int HELLO_TIMEOUT_MS = 10_000;

    private final ServerSocket server;
    private final String token;
    private final Queue<LinkMessage> inbox = new ConcurrentLinkedQueue<>();
    private final Queue<String> notes = new ConcurrentLinkedQueue<>();
    private final Thread thread;
    private volatile State state = State.WAITING;
    private volatile String game;
    private Socket socket;
    private Writer out;
    private int nextId;

    private GameLink(ServerSocket server, String token) {
        this.server = server;
        this.token = token;
        thread = new Thread(this::run, "ember-editor-link");
        thread.setDaemon(true);
    }

    /** Opens the loopback listener and waits for the game on a daemon thread. */
    public static GameLink listen() throws IOException {
        byte[] random = new byte[16];
        new SecureRandom().nextBytes(random);
        GameLink link = new GameLink(new ServerSocket(0, 1, InetAddress.getLoopbackAddress()),
                HexFormat.of().formatHex(random));
        link.thread.start();
        return link;
    }

    /** {@code <port>:<token>}, the value of {@code EMBER_EDITOR_LINK} for the game. */
    public String environmentValue() {
        return server.getLocalPort() + ":" + token;
    }

    public State state() {
        return state;
    }

    public boolean connected() {
        return state == State.CONNECTED;
    }

    /** The name the game sent in its hello, or null before it connected. */
    String game() {
        return game;
    }

    public int pause() {
        return send("pause", Map.of());
    }

    public int resume() {
        return send("resume", Map.of());
    }

    public int step() {
        return send("step", Map.of());
    }

    public int timeScale(float scale) {
        return send("timeScale", Map.of("value", scale));
    }

    public int requestEntities() {
        return send("entities", Map.of());
    }

    /** Asks for the game's systems in run order (F-052); the answer is a {@code systems} message. */
    public int requestSystems() {
        return send("systems", Map.of());
    }

    int inspect(int entity) {
        return send("inspect", Map.of("entity", entity));
    }

    /** Live snapshots of one entity, replacing any earlier subscription; {@code hz} 0 stops them (at most 10). */
    public int subscribe(int entity, int hz) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("entity", entity);
        fields.put("hz", Math.max(0, Math.min(10, hz)));
        return send("subscribe", fields);
    }

    /** The messages received since the last call. Render thread. */
    public List<LinkMessage> drain() {
        List<LinkMessage> out = new ArrayList<>();
        for (LinkMessage m; (m = inbox.poll()) != null; ) {
            out.add(m);
        }
        return out;
    }

    /** Lines for Task Output: refused connections, dropped lines, a lost link. Render thread. */
    public List<String> drainNotes() {
        List<String> out = new ArrayList<>();
        for (String n; (n = notes.poll()) != null; ) {
            out.add(n);
        }
        return out;
    }

    /** Sends a request; returns its id, or 0 when the game is not connected. */
    private synchronized int send(String type, Map<String, ?> fields) {
        if (state != State.CONNECTED || out == null) {
            return 0;
        }
        int id = ++nextId;
        try {
            out.write(LinkProtocol.encode(type, id, fields));
            out.write('\n');
            out.flush();
            return id;
        } catch (IOException e) {
            lost("Link lost: " + e.getMessage());
            return 0;
        }
    }

    private void run() {
        try {
            while (state == State.WAITING) {
                Socket candidate = server.accept();
                BufferedReader in = hello(candidate);
                if (in == null) {
                    candidate.close();
                    continue;
                }
                read(candidate, in);
                return;
            }
        } catch (IOException e) {
            if (state == State.WAITING) {
                notes.add("Link not connected: " + e.getMessage());
            }
        } finally {
            closeQuietly(server);
        }
    }

    /** Reads the first line; the connection's reader when it is a hello with this link's token and protocol. */
    private BufferedReader hello(Socket candidate) {
        try {
            candidate.setSoTimeout(HELLO_TIMEOUT_MS);
            BufferedReader in = new BufferedReader(new InputStreamReader(candidate.getInputStream(),
                    StandardCharsets.UTF_8));
            String line = LinkProtocol.readLine(in);
            LinkMessage m = line == null ? null : LinkProtocol.decode(line);
            if (m == null || !m.type().equals("hello")) {
                notes.add("Refused a link connection: it did not say hello");
                return null;
            }
            if (m.body().getInt("protocol", -1) != LinkProtocol.VERSION) {
                notes.add("Refused a link connection: protocol " + m.body().getInt("protocol", -1) + ", expected "
                        + LinkProtocol.VERSION);
                return null;
            }
            String sent = m.body().getString("token", "");
            if (!MessageDigest.isEqual(sent.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
                notes.add("Refused a link connection: wrong token");
                return null;
            }
            candidate.setSoTimeout(0);
            synchronized (this) {
                if (state != State.WAITING) {
                    return null;   // closed meanwhile
                }
                socket = candidate;
                out = new BufferedWriter(new OutputStreamWriter(candidate.getOutputStream(), StandardCharsets.UTF_8));
                game = m.body().getString("game", "");
                state = State.CONNECTED;
            }
            inbox.add(m);
            return in;
        } catch (SocketTimeoutException e) {
            notes.add("Refused a link connection: no hello within " + HELLO_TIMEOUT_MS / 1000 + " s");
            return null;
        } catch (IOException | IllegalArgumentException e) {
            notes.add("Refused a link connection: " + e.getMessage());
            return null;
        }
    }

    private void read(Socket connected, BufferedReader in) {
        try {
            String line;
            while ((line = LinkProtocol.readLine(in)) != null) {
                if (line.isBlank()) {
                    continue;
                }
                try {
                    inbox.add(LinkProtocol.decode(line));
                } catch (IllegalArgumentException e) {
                    notes.add("Link: dropped a malformed line (" + e.getMessage() + ")");
                }
            }
            lost("Link lost: the game closed the connection");
        } catch (IOException e) {
            lost("Link lost: " + e.getMessage());
        } finally {
            closeQuietly(connected);
        }
    }

    private synchronized void lost(String note) {
        if (state == State.CONNECTED) {
            state = State.LOST;
            notes.add(note);
        }
        closeQuietly(socket);
    }

    /** Closes the listener and the connection; the link thread ends. */
    @Override
    public void close() {
        synchronized (this) {
            state = State.CLOSED;
            closeQuietly(socket);
        }
        closeQuietly(server);
        try {
            thread.join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void closeQuietly(Closeable c) {
        if (c == null) {
            return;
        }
        try {
            c.close();
        } catch (IOException ignored) {
            // closing anyway
        }
    }
}
