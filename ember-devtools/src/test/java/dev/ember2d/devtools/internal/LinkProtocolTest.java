package dev.ember2d.devtools.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.StringReader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The editor link's wire format, game side (F-051). The editor's {@code LinkProtocolTest} checks its own copy against
 * the same sample lines.
 */
class LinkProtocolTest {

    /** The same lines as the editor's test. */
    static final String HELLO = "{\"type\":\"hello\",\"token\":\"3f9c\",\"protocol\":1,\"game\":\"My Game\"}";
    static final String PAUSE = "{\"type\":\"pause\",\"id\":4}";
    static final String OK = "{\"type\":\"ok\",\"id\":4,\"paused\":true,\"timeScale\":1.0}";
    static final String COMPONENTS = "{\"type\":\"components\",\"id\":6,\"entity\":12,\"values\":"
            + "{\"Transform\":{\"position\":[3.5,2.0],\"rotation\":0.0},\"Label\":{\"text\":\"a \\\"b\\\"\\n\"}}}";

    @Test
    void encodesTheSampleLines() {
        assertThat(LinkProtocol.encode("hello", 0, map("token", "3f9c", "protocol", 1, "game", "My Game")))
                .isEqualTo(HELLO);
        assertThat(LinkProtocol.encode("pause", 4, Map.of())).isEqualTo(PAUSE);
        assertThat(LinkProtocol.encode("ok", 4, map("paused", true, "timeScale", 1f))).isEqualTo(OK);
        Map<String, Object> values = map("Transform", map("position", new float[] {3.5f, 2f}, "rotation", 0f),
                "Label", map("text", "a \"b\"\n"));
        assertThat(LinkProtocol.encode("components", 6, map("entity", 12, "values", values))).isEqualTo(COMPONENTS);
    }

    @Test
    void decodesTheSampleLines() {
        LinkMessage hello = LinkProtocol.decode(HELLO);
        assertThat(hello.type()).isEqualTo("hello");
        assertThat(hello.id()).isZero();
        assertThat(hello.body().getString("token")).isEqualTo("3f9c");
        assertThat(hello.body().getInt("protocol")).isEqualTo(LinkProtocol.VERSION);

        assertThat(LinkProtocol.decode(PAUSE).id()).isEqualTo(4);
        LinkMessage components = LinkProtocol.decode(COMPONENTS);
        assertThat(components.body().get("values").get("Transform").get("position").asFloatArray())
                .containsExactly(3.5f, 2f);
        assertThat(components.body().get("values").get("Label").getString("text")).isEqualTo("a \"b\"\n");
        // a decoded tree encodes back to the same line
        assertThat(LinkProtocol.encode("components", 6, map("entity", 12, "values",
                components.body().get("values")))).isEqualTo(COMPONENTS);
    }

    @Test
    void rejectsUnknownTypesAndBadLines() {
        assertThatThrownBy(() -> LinkProtocol.decode("{\"type\":\"format\",\"id\":1}"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unknown message type");
        assertThatThrownBy(() -> LinkProtocol.encode("format", 1, Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LinkProtocol.decode("{\"id\":1}")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LinkProtocol.decode("[1, 2]")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LinkProtocol.decode("{\"type\":\"pause\",\"id\":\"x\"}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LinkProtocol.decode("{\"type\": ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LinkProtocol.encode("ok", 1, map("x", new Object())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void overLongLinesAreRejectedWithoutBeingKept() throws IOException {
        String longLine = "{\"type\":\"error\",\"reason\":\"" + "x".repeat(LinkProtocol.MAX_LINE) + "\"}";
        StringReader in = new StringReader(longLine + "\n" + PAUSE + "\r\n");
        String first = LinkProtocol.readLine(in);
        assertThat(first).hasSize(LinkProtocol.MAX_LINE + 1);
        assertThatThrownBy(() -> LinkProtocol.decode(first)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("longer than");
        assertThat(LinkProtocol.readLine(in)).isEqualTo(PAUSE);   // the next line is read normally
        assertThat(LinkProtocol.readLine(in)).isNull();
        assertThat(List.of(LinkProtocol.TYPES.size())).containsExactly(12);
    }

    private static Map<String, Object> map(Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            m.put((String) keyValues[i], keyValues[i + 1]);
        }
        return m;
    }
}
