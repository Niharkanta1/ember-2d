package dev.ember2d.editor.play;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The editor's end of the docked game view (F-071, decision 1A). {@link #listen} opens a loopback server socket with
 * a random token; the game, given {@link #environmentValue} in {@code EMBER_EDITOR_VIEW}, connects, says hello and
 * then sends its frames. A connection with a wrong token or protocol is closed and another may connect; once a game
 * connected the channel accepts no other.
 *
 * <p>Frames are read on a daemon thread; only the newest is kept ({@link #takeFrame}), so a slow editor never falls
 * behind. Size, dock state and input go to the game with the {@code send...} methods (render thread).
 */
public final class GameViewChannel implements Closeable {

    public enum State { WAITING, CONNECTED, LOST, CLOSED }

    /** One frame: RGBA, rows bottom-up. Hand it back with {@link #release} when uploaded. */
    public record Frame(int width, int height, long sequence, byte[] rgba) {
    }

    static final int HELLO_TIMEOUT_MS = 10_000;

    private final ServerSocket server;
    private final String token;
    private final boolean docked;
    private final Thread thread;
    private final AtomicReference<Frame> latest = new AtomicReference<>();
    private final Queue<byte[]> spare = new ConcurrentLinkedQueue<>();
    private final Queue<String> notes = new ConcurrentLinkedQueue<>();
    private volatile State state = State.WAITING;
    private Socket socket;
    private DataOutputStream out;
    private volatile long received;
    private volatile long dropped;
    private int sentWidth;
    private int sentHeight;

    private GameViewChannel(ServerSocket server, String token, boolean docked) {
        this.server = server;
        this.token = token;
        this.docked = docked;
        thread = new Thread(this::run, "ember-editor-view");
        thread.setDaemon(true);
    }

    /** Opens the listener; {@code docked} is how the game starts (hidden window, frames) or in its own window. */
    public static GameViewChannel listen(boolean docked) throws IOException {
        byte[] random = new byte[16];
        new SecureRandom().nextBytes(random);
        GameViewChannel c = new GameViewChannel(new ServerSocket(0, 1, InetAddress.getLoopbackAddress()),
                HexFormat.of().formatHex(random), docked);
        c.thread.start();
        return c;
    }

    /** The environment variable the game is started with. */
    public static String environmentName() {
        return ViewProtocol.ENVIRONMENT;
    }

    /** {@code <port>:<token>:docked} or {@code ...:window}, the value of {@code EMBER_EDITOR_VIEW}. */
    public String environmentValue() {
        return server.getLocalPort() + ":" + token + (docked ? ":docked" : ":window");
    }

    public State state() {
        return state;
    }

    public boolean connected() {
        return state == State.CONNECTED;
    }

    /** Frames received so far. */
    public long received() {
        return received;
    }

    /** Frames replaced before the editor took them. */
    public long dropped() {
        return dropped;
    }

    /** The newest frame not yet taken, or null. Render thread. */
    public Frame takeFrame() {
        return latest.getAndSet(null);
    }

    /** Returns a taken frame's pixels for reuse. */
    public void release(Frame frame) {
        if (frame != null && spare.size() < 2) {
            spare.add(frame.rgba());
        }
    }

    /** Lines for Task Output: refused connections, the end of the channel. */
    public String pollNote() {
        return notes.poll();
    }

    /** The back-buffer size for the game; sent only when it changed. */
    public void sendSize(int width, int height) {
        if (width < 1 || height < 1 || width > ViewProtocol.MAX_SIDE || height > ViewProtocol.MAX_SIDE
                || width == sentWidth && height == sentHeight) {
            return;
        }
        if (send(o -> ViewProtocol.ints(o, ViewProtocol.SIZE, width, height))) {
            sentWidth = width;
            sentHeight = height;
        }
    }

    /** Docked: the game hides its window and sends frames. Not docked: it shows its window and stops sending. */
    public void setDocked(boolean value) {
        send(o -> {
            o.writeByte(ViewProtocol.DOCK);
            o.writeByte(value ? 1 : 0);
        });
    }

    public void sendKey(int key, int scancode, int action, int mods) {
        send(o -> ViewProtocol.ints(o, ViewProtocol.KEY, key, scancode, action, mods));
    }

    public void sendChar(int codepoint) {
        send(o -> ViewProtocol.ints(o, ViewProtocol.CHAR, codepoint));
    }

    /** Cursor in the game's back-buffer pixels from the top left. */
    public void sendCursor(float x, float y) {
        send(o -> ViewProtocol.floats(o, ViewProtocol.CURSOR, x, y));
    }

    public void sendButton(int button, int action, int mods) {
        send(o -> ViewProtocol.ints(o, ViewProtocol.BUTTON, button, action, mods));
    }

    public void sendScroll(float dx, float dy) {
        send(o -> ViewProtocol.floats(o, ViewProtocol.SCROLL, dx, dy));
    }

    private interface Write {
        void to(DataOutputStream out) throws IOException;
    }

    private synchronized boolean send(Write w) {
        if (state != State.CONNECTED || out == null) {
            return false;
        }
        try {
            w.to(out);
            out.flush();
            return true;
        } catch (IOException e) {
            lost("Game view lost: " + e.getMessage());
            return false;
        }
    }

    private void run() {
        try {
            while (state == State.WAITING) {
                Socket candidate = server.accept();
                DataInputStream in = hello(candidate);
                if (in == null) {
                    closeQuietly(candidate);
                    continue;
                }
                closeQuietly(server);
                read(in);
                return;
            }
        } catch (IOException e) {
            if (state == State.WAITING) {
                notes.add("Game view not connected: " + e.getMessage());
            }
        } finally {
            closeQuietly(server);
        }
    }

    private DataInputStream hello(Socket candidate) {
        try {
            candidate.setSoTimeout(HELLO_TIMEOUT_MS);
            candidate.setTcpNoDelay(true);
            DataInputStream in = new DataInputStream(new BufferedInputStream(candidate.getInputStream(), 1 << 16));
            if (in.readInt() != ViewProtocol.MAGIC) {
                notes.add("Refused a game view connection: not a game view");
                return null;
            }
            int version = in.readInt();
            if (version != ViewProtocol.VERSION) {
                notes.add("Refused a game view connection: protocol " + version + ", expected " + ViewProtocol.VERSION);
                return null;
            }
            int length = in.readInt();
            if (length < 0 || length > ViewProtocol.MAX_TOKEN) {
                notes.add("Refused a game view connection: wrong token");
                return null;
            }
            byte[] sent = new byte[length];
            in.readFully(sent);
            if (!MessageDigest.isEqual(sent, token.getBytes(StandardCharsets.UTF_8))) {
                notes.add("Refused a game view connection: wrong token");
                return null;
            }
            candidate.setSoTimeout(0);
            synchronized (this) {
                if (state != State.WAITING) {
                    return null;
                }
                socket = candidate;
                out = new DataOutputStream(new BufferedOutputStream(candidate.getOutputStream()));
                state = State.CONNECTED;
            }
            return in;
        } catch (SocketTimeoutException e) {
            notes.add("Refused a game view connection: no hello within " + HELLO_TIMEOUT_MS / 1000 + " s");
            return null;
        } catch (IOException e) {
            notes.add("Refused a game view connection: " + e.getMessage());
            return null;
        }
    }

    private void read(DataInputStream in) {
        try {
            while (true) {
                int type = in.read();
                if (type < 0) {
                    throw new EOFException("the game closed the connection");
                }
                if (type != ViewProtocol.FRAME) {
                    throw new IOException("unknown message type " + type);
                }
                int w = in.readInt();
                int h = in.readInt();
                long sequence = in.readLong();
                if (w < 1 || h < 1 || w > ViewProtocol.MAX_SIDE || h > ViewProtocol.MAX_SIDE) {
                    throw new IOException("bad frame size " + w + "x" + h);
                }
                int bytes = w * h * 4;
                byte[] rgba = spare.poll();
                if (rgba == null || rgba.length != bytes) {
                    rgba = new byte[bytes];
                }
                in.readFully(rgba);
                received++;
                Frame old = latest.getAndSet(new Frame(w, h, sequence, rgba));
                if (old != null) {
                    dropped++;
                    release(old);
                }
            }
        } catch (IOException e) {
            lost("Game view ended: " + e.getMessage());
        }
    }

    private synchronized void lost(String note) {
        if (state == State.CONNECTED) {
            state = State.LOST;
            notes.add(note);
        }
        closeQuietly(socket);
    }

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
