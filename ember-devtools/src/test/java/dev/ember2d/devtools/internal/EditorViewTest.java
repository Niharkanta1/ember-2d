package dev.ember2d.devtools.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** The game's end of the docked game view (F-071): messages, input, size, dock state and frames. */
@Timeout(30)
class EditorViewTest {

    static void pump(EditorView view, BooleanSupplier until) throws InterruptedException {
        for (int i = 0; i < 2000 && !until.getAsBoolean(); i++) {
            view.beforeFrame();
            view.afterFrame();
            Thread.sleep(5);
        }
        assertThat(until.getAsBoolean()).as("condition reached").isTrue();
    }

    @Test
    void everyEditorMessageDecodesAndUnknownOnesAreRefused() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte('S');
        out.writeInt(640);
        out.writeInt(360);
        out.writeByte('D');
        out.writeByte(0);
        out.writeByte('K');
        out.writeInt(32);
        out.writeInt(57);
        out.writeInt(1);
        out.writeInt(2);
        out.writeByte('C');
        out.writeInt(0x263A);
        out.writeByte('M');
        out.writeFloat(10.5f);
        out.writeFloat(20f);
        out.writeByte('B');
        out.writeInt(1);
        out.writeInt(0);
        out.writeInt(0);
        out.writeByte('W');
        out.writeFloat(0f);
        out.writeFloat(-1f);
        out.writeByte('Z');
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        assertThat(ViewProtocol.read(in)).isEqualTo(new ViewProtocol.Message((byte) 'S', 640, 360, 0, 0, 0f, 0f));
        assertThat(ViewProtocol.read(in).a()).isZero();
        assertThat(ViewProtocol.read(in)).isEqualTo(new ViewProtocol.Message((byte) 'K', 32, 57, 1, 2, 0f, 0f));
        assertThat(ViewProtocol.read(in).a()).isEqualTo(0x263A);
        assertThat(ViewProtocol.read(in)).isEqualTo(new ViewProtocol.Message((byte) 'M', 0, 0, 0, 0, 10.5f, 20f));
        assertThat(ViewProtocol.read(in).a()).isEqualTo(1);
        assertThat(ViewProtocol.read(in).y()).isEqualTo(-1f);
        assertThatThrownBy(() -> ViewProtocol.read(in)).hasMessageContaining("unknown message type");
        DataInputStream tooBig = new DataInputStream(new ByteArrayInputStream(new byte[] {'S', 0, 0, 0x7f, 0, 0, 0, 0,
                1}));
        assertThatThrownBy(() -> ViewProtocol.read(tooBig)).hasMessageContaining("bad size");
    }

    @Test
    void aMissingOrMalformedVariableLeavesTheViewOff() {
        FakeGameWindow w = new FakeGameWindow();
        assertThat(EditorView.start(null, w)).isNull();
        assertThat(EditorView.start("", w)).isNull();
        assertThat(EditorView.start("abc:token", w)).isNull();
        assertThat(EditorView.start("1234", w)).isNull();
        assertThat(EditorView.start("1234:t:docked:x", w)).isNull();
        assertThat(w.events).isEmpty();
    }

    @Test
    void anUnreachableEditorShowsTheWindowAgain() throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = s.getLocalPort();
        }
        FakeGameWindow w = new FakeGameWindow();
        EditorView view = EditorView.start(port + ":tok", w);
        assertThat(w.visible).as("docked by default: hidden at once").isFalse();
        pump(view, () -> w.visible);
        assertThat(w.events).containsExactly("hide", "show");
        view.dispose();
    }

    @Test
    void helloThenInputSizeDockAndFrames() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            FakeGameWindow w = new FakeGameWindow();
            EditorView view = EditorView.start(server.getLocalPort() + ":secret:docked", w);
            try (Socket s = server.accept()) {
                DataInputStream in = new DataInputStream(s.getInputStream());
                DataOutputStream out = new DataOutputStream(s.getOutputStream());
                assertThat(in.readInt()).isEqualTo(ViewProtocol.MAGIC);
                assertThat(in.readInt()).isEqualTo(ViewProtocol.VERSION);
                byte[] token = new byte[in.readInt()];
                in.readFully(token);
                assertThat(new String(token, StandardCharsets.UTF_8)).isEqualTo("secret");

                out.writeByte('S');
                out.writeInt(32);
                out.writeInt(16);
                out.writeByte('K');
                out.writeInt(65);
                out.writeInt(30);
                out.writeInt(1);
                out.writeInt(0);
                out.writeByte('M');
                out.writeFloat(3f);
                out.writeFloat(4f);
                out.flush();
                pump(view, () -> w.keys == 1 && w.width == 32 && w.cursorY == 4f);
                assertThat(w.events).containsExactly("hide", "resize 32x16", "key 65 1 0", "cursor 3.0,4.0");

                // frames come after the size change: 32x16, sequence rising, reporting the key it received
                Thread pumpThread = new Thread(() -> {
                    try {
                        while (!Thread.currentThread().isInterrupted()) {
                            view.beforeFrame();
                            view.afterFrame();
                            Thread.sleep(5);
                        }
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                });
                pumpThread.start();
                long seq = -1;
                int resized = 0;
                for (int i = 0; i < 200 && resized < 3; i++) {   // frames sent before the resize may come first
                    assertThat(in.readByte()).isEqualTo((byte) 'F');
                    int fw = in.readInt();
                    int fh = in.readInt();
                    long sequence = in.readLong();
                    assertThat(sequence).isGreaterThan(seq);
                    seq = sequence;
                    byte[] rgba = new byte[fw * fh * 4];
                    in.readFully(rgba);
                    if (fw == 32) {
                        assertThat(fh).isEqualTo(16);
                        assertThat(java.nio.ByteBuffer.wrap(rgba).getInt(0)).as("keys seen").isEqualTo(1);
                        resized++;
                    } else {
                        assertThat(resized).as("no old size after the new one").isZero();
                    }
                }
                assertThat(resized).isEqualTo(3);
                pumpThread.interrupt();
                pumpThread.join();

                out.writeByte('D');
                out.writeByte(0);
                out.flush();
                pump(view, () -> w.visible);
                assertThat(view.docked()).isFalse();
            }
            pump(view, () -> !view.connected());
            assertThat(w.visible).isTrue();
            view.dispose();
        }
    }
}
