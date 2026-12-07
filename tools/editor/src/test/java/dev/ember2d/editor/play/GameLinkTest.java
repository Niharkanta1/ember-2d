package dev.ember2d.editor.play;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** The editor's end of the link (F-051): loopback only, a token, one game. This test plays the game. */
@Timeout(20)
class GameLinkTest {

    private GameLink link;
    private final List<Socket> sockets = new ArrayList<>();

    @AfterEach
    void close() throws IOException {
        if (link != null) {
            link.close();
        }
        for (Socket s : sockets) {
            s.close();
        }
    }

    private Socket game(String helloLine) throws IOException {
        int port = Integer.parseInt(link.environmentValue().split(":")[0]);
        Socket socket = new Socket(InetAddress.getLoopbackAddress(), port);
        socket.setSoTimeout(10_000);
        sockets.add(socket);
        Writer out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
        out.write(helloLine + "\n");
        out.flush();
        return socket;
    }

    private String token() {
        return link.environmentValue().split(":")[1];
    }

    private static String hello(String token, int protocol) {
        return "{\"type\":\"hello\",\"token\":\"" + token + "\",\"protocol\":" + protocol + ",\"game\":\"g\"}";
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
    void listensOnLoopbackWithARandomToken() throws IOException {
        link = GameLink.listen();
        GameLink other = GameLink.listen();
        try {
            assertThat(link.environmentValue()).matches("\\d+:[0-9a-f]{32}");
            assertThat(token()).isNotEqualTo(other.environmentValue().split(":")[1]);
        } finally {
            other.close();
        }
        assertThat(link.state()).isEqualTo(GameLink.State.WAITING);
        assertThat(link.pause()).as("nothing is sent before the game connects").isZero();
    }

    @Test
    void aWrongTokenOrProtocolIsRefusedAndTheRightGameConnects() throws IOException {
        link = GameLink.listen();
        Socket wrong = game(hello("0".repeat(32), 1));
        assertThat(wrong.getInputStream().read()).as("closed by the editor").isEqualTo(-1);
        Socket oldProtocol = game(hello(token(), 2));
        assertThat(oldProtocol.getInputStream().read()).isEqualTo(-1);
        assertThat(link.connected()).isFalse();
        assertThat(link.drainNotes()).containsExactly("Refused a link connection: wrong token",
                "Refused a link connection: protocol 2, expected 1");

        Socket game = game(hello(token(), 1));
        waitFor(link::connected);
        assertThat(link.game()).isEqualTo("g");
        assertThat(link.drain()).extracting(LinkMessage::type).containsExactly("hello");

        BufferedReader in = new BufferedReader(new InputStreamReader(game.getInputStream(), StandardCharsets.UTF_8));
        int id = link.timeScale(0.5f);
        assertThat(id).isPositive();
        LinkMessage request = LinkProtocol.decode(in.readLine());
        assertThat(request.type()).isEqualTo("timeScale");
        assertThat(request.id()).isEqualTo(id);
        assertThat(request.body().getFloat("value")).isEqualTo(0.5f);
        link.subscribe(12, 60);
        assertThat(LinkProtocol.decode(in.readLine()).body().getInt("hz")).as("at most 10 Hz").isEqualTo(10);
    }

    @Test
    void messagesAreQueuedForTheRenderThreadAndALostGameIsReported() throws IOException {
        link = GameLink.listen();
        Socket game = game(hello(token(), 1));
        waitFor(link::connected);
        Writer out = new OutputStreamWriter(game.getOutputStream(), StandardCharsets.UTF_8);
        out.write("{\"type\":\"ok\",\"id\":1,\"paused\":true,\"timeScale\":1.0}\n");
        out.write("garbage\n");
        out.write("{\"type\":\"error\",\"id\":2,\"reason\":\"entity 3 is gone\"}\n");
        out.flush();
        List<LinkMessage> received = new ArrayList<>();
        waitFor(() -> {
            received.addAll(link.drain());
            return received.size() == 3;
        });
        assertThat(received).extracting(LinkMessage::type).containsExactly("hello", "ok", "error");

        game.close();
        waitFor(() -> link.state() == GameLink.State.LOST);
        assertThat(link.drainNotes()).hasSize(2).last().asString().startsWith("Link lost");
        assertThat(link.pause()).isZero();
        link.close();
        assertThat(link.state()).isEqualTo(GameLink.State.CLOSED);
    }
}
