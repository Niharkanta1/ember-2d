package dev.ember2d.editor.play;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * The docked game view end to end (F-071), without a window: the dev tools' {@code ViewTestGame} (the game's
 * {@code EditorView} on a fake window whose frames report the input it received) runs in its own JVM with
 * {@code EMBER_EDITOR_VIEW} set, as Play starts a docked game.
 */
@Timeout(90)
class GameViewChannelEndToEndTest {

    private static final String CLASSPATH = classpath();

    @TempDir
    Path dir;

    private GameViewChannel channel;
    private Process game;

    private static String classpath() {
        String file = System.getProperty("ember.linkTestGameClasspathFile");
        try {
            return file == null ? null : Files.readString(Path.of(file), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return null;
        }
    }

    @AfterEach
    void stop() throws InterruptedException {
        if (channel != null) {
            channel.close();
        }
        if (game != null) {
            game.destroyForcibly();
            game.waitFor();
        }
    }

    private void start(GameViewChannel c) throws IOException {
        assumeThat(CLASSPATH).as("run through Gradle, which passes the game's class path").isNotNull();
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        ProcessBuilder builder = new ProcessBuilder(java, "-cp", CLASSPATH, "dev.ember2d.devtools.internal.ViewTestGame",
                "60000");
        builder.directory(dir.toFile());
        builder.redirectErrorStream(true);
        builder.redirectOutput(dir.resolve("game.log").toFile());
        builder.environment().put(GameViewChannel.environmentName(), c.environmentValue());
        game = builder.start();
    }

    /** The fake window's report in a frame: keys, lastKey, chars, lastChar, x*100, y*100, buttons, scroll*100, visible. */
    static int[] report(GameViewChannel.Frame f) {
        ByteBuffer b = ByteBuffer.wrap(f.rgba());
        int[] out = new int[9];
        for (int i = 0; i < out.length; i++) {
            out[i] = b.getInt(i * 4);
        }
        return out;
    }

    private GameViewChannel.Frame frameWhere(Predicate<GameViewChannel.Frame> test) throws Exception {
        long end = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < end) {
            GameViewChannel.Frame f = channel.takeFrame();
            if (f != null) {
                try {
                    if (test.test(f)) {
                        return f;
                    }
                } finally {
                    channel.release(f);
                }
            }
            Thread.sleep(5);
        }
        throw new AssertionError("no such frame; game log:\n" + Files.readString(dir.resolve("game.log")));
    }

    @Test
    void framesArriveInOrderAndSizeAndInputReachTheGame() throws Exception {
        channel = GameViewChannel.listen(true);
        assertThat(channel.environmentValue()).matches("\\d+:[0-9a-f]{32}:docked");
        // a stranger with the wrong token is refused, and the game can still connect
        int port = Integer.parseInt(channel.environmentValue().split(":")[0]);
        try (Socket s = new Socket(InetAddress.getLoopbackAddress(), port)) {
            DataOutputStream o = new DataOutputStream(s.getOutputStream());
            o.writeInt(ViewProtocol.MAGIC);
            o.writeInt(ViewProtocol.VERSION);
            o.writeInt(5);
            o.write("wrong".getBytes(StandardCharsets.UTF_8));
            o.flush();
            assertThat(s.getInputStream().read()).as("closed by the editor").isEqualTo(-1);
        }
        assertThat(channel.pollNote()).isEqualTo("Refused a game view connection: wrong token");
        start(channel);

        long[] last = {-1};
        GameViewChannel.Frame first = frameWhere(f -> true);
        assertThat(first.width()).isEqualTo(64);
        assertThat(report(first)[8]).as("docked: the window is hidden").isZero();
        for (int i = 0; i < 5; i++) {
            frameWhere(f -> {
                boolean newer = f.sequence() > last[0];
                last[0] = f.sequence();
                return newer;
            });
        }

        channel.sendSize(320, 180);
        assertThat(frameWhere(f -> f.width() == 320).height()).isEqualTo(180);

        channel.sendKey(65, 30, 1, 0);       // GLFW_KEY_A, press
        channel.sendKey(65, 30, 0, 0);       // release
        channel.sendChar('a');
        channel.sendCursor(100.5f, 50.25f);
        channel.sendButton(0, 1, 0);
        channel.sendScroll(0f, -1f);
        int[] r = report(frameWhere(f -> report(f)[7] == -100));
        assertThat(r[0]).as("key events").isEqualTo(2);
        assertThat(r[1]).isEqualTo(65);
        assertThat(r[3]).isEqualTo('a');
        assertThat(r[4]).isEqualTo(10050);
        assertThat(r[5]).isEqualTo(5025);
        assertThat(r[6]).isEqualTo(1);

        // a slow reader: wait, then only the newest frame is there
        long before = channel.received();
        Thread.sleep(300);
        GameViewChannel.Frame newest = channel.takeFrame();
        assertThat(channel.received() - before).isGreaterThan(1);
        assertThat(newest).isNotNull();
        assertThat(channel.dropped()).isPositive();
        channel.release(newest);

        // pop out: the game shows its window and stops sending frames
        channel.setDocked(false);
        Thread.sleep(300);
        channel.takeFrame();
        long count = channel.received();
        Thread.sleep(300);
        assertThat(channel.received()).isEqualTo(count);
        channel.setDocked(true);
        assertThat(report(frameWhere(f -> true))[8]).isZero();

        game.destroyForcibly();
        game.waitFor();
        long end = System.currentTimeMillis() + 10_000;
        while (channel.connected() && System.currentTimeMillis() < end) {
            Thread.sleep(20);
        }
        assertThat(channel.state()).isEqualTo(GameViewChannel.State.LOST);
    }
}
