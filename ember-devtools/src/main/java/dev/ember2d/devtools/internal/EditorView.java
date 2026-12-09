package dev.ember2d.devtools.internal;

import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.Log;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The game's end of the docked game view (F-071, decision 1A). When the editor plays a game docked it sets
 * {@code EMBER_EDITOR_VIEW}; this class connects to that loopback port on a daemon thread, and then:
 * <ul>
 *   <li>{@link #afterFrame} reads the finished frame back (at most 60 times a second, only while docked) and hands it
 *       to a sender thread; when the sender is still busy with the last frame the new one is dropped, so frames never
 *       queue up;</li>
 *   <li>{@link #beforeFrame} applies the editor's messages on the render thread: back-buffer size, docked or not (the
 *       window is hidden while docked), and the forwarded keyboard, mouse and scroll input.</li>
 * </ul>
 * If the editor cannot be reached or the connection ends, the window is shown again so the game is never left
 * invisible. Dev builds only.
 */
final class EditorView implements Disposable {

    /** The game's window: GLFW in a game ({@link GlfwGameWindow}), a fake in tests. Render thread only. */
    interface Window {
        /** Back-buffer width in pixels. */
        int width();

        int height();

        /** Asks for a back buffer of this size; the game gets its usual resize. */
        void resize(int width, int height);

        void setVisible(boolean visible);

        void key(int key, int scancode, int action, int mods);

        void character(int codepoint);

        /** Cursor position in back-buffer pixels from the top left. */
        void cursor(float x, float y);

        void button(int button, int action, int mods);

        void scroll(float dx, float dy);

        /** Reads the back buffer into {@code rgba} (width*height*4 bytes from its position, rows bottom-up). */
        void read(ByteBuffer rgba, int width, int height);
    }

    static final long MIN_FRAME_NANOS = 1_000_000_000L / 60;
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final Log LOG = Log.get("devtools");

    private final Window window;
    private final Queue<ViewProtocol.Message> pending = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean busy = new AtomicBoolean();
    private final Thread connector;
    private final Thread sender;
    private final Object sendLock = new Object();
    private volatile Socket socket;
    private volatile DataOutputStream out;
    private volatile boolean connected;
    private volatile boolean ended;
    private boolean docked;
    private boolean visible = true;
    private long lastFrame;
    private long sequence;
    private ByteBuffer pixels;
    private byte[] copy;
    private int frameWidth;
    private int frameHeight;
    private long dropped;

    private EditorView(int port, String token, boolean docked, Window window) {
        this.window = window;
        this.docked = docked;
        if (docked) {
            setVisible(false);
        }
        connector = new Thread(() -> connectAndRead(port, token), "ember-view-link");
        connector.setDaemon(true);
        sender = new Thread(this::sendLoop, "ember-view-send");
        sender.setDaemon(true);
        connector.start();
        sender.start();
    }

    /** Connects as {@code EMBER_EDITOR_VIEW} says, or returns null when it is absent or malformed (one warning). */
    static EditorView startFromEnvironment(Window window) {
        return start(System.getenv(ViewProtocol.ENVIRONMENT), window);
    }

    /** {@code value} is {@code <port>:<token>} with an optional {@code :docked} or {@code :window} (default docked). */
    static EditorView start(String value, Window window) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String[] parts = value.trim().split(":");
        int port;
        try {
            port = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            port = -1;
        }
        String token = parts.length > 1 ? parts[1] : "";
        boolean docked = parts.length < 3 || !"window".equals(parts[2]);
        if (port <= 0 || port > 65535 || token.isEmpty() || token.length() > ViewProtocol.MAX_TOKEN
                || parts.length > 3) {
            LOG.warn(ViewProtocol.ENVIRONMENT + " is not <port>:<token>[:docked|:window]; the game view is off");
            return null;
        }
        return new EditorView(port, token, docked, window);
    }

    boolean connected() {
        return connected;
    }

    boolean docked() {
        return docked;
    }

    /** Frames skipped because the editor was still receiving the previous one. */
    long dropped() {
        return dropped;
    }

    /** Applies the editor's messages; call at the start of each frame on the render thread. */
    void beforeFrame() {
        if (ended && !visible) {
            setVisible(true);   // never leave the game without a window
        }
        for (ViewProtocol.Message m; (m = pending.poll()) != null; ) {
            switch (m.type()) {
                case ViewProtocol.SIZE -> {
                    if (m.a() != window.width() || m.b() != window.height()) {
                        window.resize(m.a(), m.b());
                    }
                }
                case ViewProtocol.DOCK -> {
                    docked = m.a() != 0;
                    setVisible(!docked);
                }
                case ViewProtocol.KEY -> window.key(m.a(), m.b(), m.c(), m.d());
                case ViewProtocol.CHAR -> window.character(m.a());
                case ViewProtocol.CURSOR -> window.cursor(m.x(), m.y());
                case ViewProtocol.BUTTON -> window.button(m.a(), m.b(), m.c());
                case ViewProtocol.SCROLL -> window.scroll(m.x(), m.y());
                default -> {
                }
            }
        }
    }

    /** Reads back and sends the finished frame when docked, connected, due and the sender is free. Render thread. */
    void afterFrame() {
        if (!docked || !connected) {
            return;
        }
        long now = System.nanoTime();
        if (lastFrame != 0 && now - lastFrame < MIN_FRAME_NANOS) {
            return;
        }
        if (busy.get()) {
            dropped++;
            return;
        }
        int w = window.width();
        int h = window.height();
        if (w < 1 || h < 1 || w > ViewProtocol.MAX_SIDE || h > ViewProtocol.MAX_SIDE) {
            return;
        }
        int bytes = w * h * 4;
        if (pixels == null || pixels.capacity() < bytes) {
            pixels = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
            copy = new byte[bytes];
        }
        pixels.clear();
        window.read(pixels, w, h);
        pixels.position(0).limit(bytes);
        pixels.get(copy, 0, bytes);
        lastFrame = now;
        frameWidth = w;
        frameHeight = h;
        sequence++;
        synchronized (sendLock) {
            busy.set(true);
            sendLock.notifyAll();
        }
    }

    private void sendLoop() {
        try {
            while (!ended) {
                synchronized (sendLock) {
                    while (!busy.get() && !ended) {
                        sendLock.wait();
                    }
                }
                if (ended) {
                    return;
                }
                DataOutputStream o = out;
                try {
                    if (o != null) {
                        ViewProtocol.writeFrameHeader(o, frameWidth, frameHeight, sequence);
                        o.write(copy, 0, frameWidth * frameHeight * 4);
                        o.flush();
                    }
                } catch (IOException e) {
                    lost("the editor closed the game view (" + e.getMessage() + ")");
                } finally {
                    busy.set(false);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void connectAndRead(int port, String token) {
        try {
            Socket s = new Socket();
            s.setTcpNoDelay(true);
            s.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), CONNECT_TIMEOUT_MS);
            socket = s;
            DataOutputStream o = new DataOutputStream(new BufferedOutputStream(s.getOutputStream(), 1 << 16));
            ViewProtocol.writeHello(o, token);
            out = o;
            connected = true;
            DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            while (!ended) {
                pending.add(ViewProtocol.read(in));
            }
        } catch (IOException e) {
            lost(connected ? "the game view link ended (" + e.getMessage() + ")"
                    : "could not reach the editor's game view (" + e.getMessage() + "); showing the window");
        }
    }

    private void lost(String why) {
        if (!ended) {
            ended = true;
            connected = false;
            LOG.info("Game view: " + why);
        }
        close(socket);
        synchronized (sendLock) {
            sendLock.notifyAll();
        }
    }

    private void setVisible(boolean value) {
        visible = value;
        window.setVisible(value);
    }

    @Override
    public void dispose() {
        ended = true;
        connected = false;
        close(socket);
        synchronized (sendLock) {
            sendLock.notifyAll();
        }
    }

    private static void close(Socket s) {
        if (s == null) {
            return;
        }
        try {
            s.close();
        } catch (IOException ignored) {
            // closing anyway
        }
    }
}
