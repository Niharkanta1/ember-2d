package dev.ember2d.editor.play;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.core.Phase;
import dev.ember2d.editor.play.SystemPipelineModel.PhaseRow;
import dev.ember2d.editor.play.SystemPipelineModel.SystemRow;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The System Pipeline panel's model (F-052): reading, sorting and rejecting the game's {@code systems} reply. */
class SystemPipelineModelTest {

    private static final String REPLY = "{\"type\":\"systems\",\"id\":9,\"paused\":true,\"timeScale\":1,\"phases\":["
            + "{\"phase\":\"UPDATE\",\"millis\":0.125,\"systems\":["
            + "{\"class\":\"com.example.AnimSystem\",\"index\":1,\"enabled\":true,\"runsWhenPaused\":false,"
            + "\"required\":[\"Sprite\"],\"excluded\":[],\"entities\":4},"
            + "{\"class\":\"com.example.Game$CameraSystem\",\"index\":0,\"enabled\":true,\"runsWhenPaused\":true,"
            + "\"required\":[],\"excluded\":[],\"entities\":0}]},"
            + "{\"phase\":\"FIXED\",\"millis\":0.41,\"systems\":["
            + "{\"class\":\"com.example.MoveSystem\",\"index\":0,\"enabled\":false,\"runsWhenPaused\":false,"
            + "\"required\":[\"Transform\",\"Actor\"],\"excluded\":[\"Hidden\"],\"entities\":3}]},"
            + "{\"phase\":\"INPUT\",\"millis\":0,\"systems\":[]}]}";

    @Test
    void readsPhasesAndSystemsInRunOrder() {
        List<PhaseRow> phases = SystemPipelineModel.fromLink(LinkProtocol.decode(REPLY).body());

        assertThat(phases).extracting(PhaseRow::phase).containsExactly(Phase.INPUT, Phase.FIXED, Phase.UPDATE);
        assertThat(phases.get(1).label()).isEqualTo("FIXED  0.41 ms  (1 system)");
        SystemRow move = phases.get(1).systems().get(0);
        assertThat(move.simpleName()).isEqualTo("MoveSystem");
        assertThat(move.family()).isEqualTo("Transform, Actor − Hidden");
        assertThat(move.enabled()).isFalse();
        assertThat(move.entities()).isEqualTo(3);
        assertThat(move.stopsWhenPaused()).as("FIXED does not pause").isFalse();

        List<SystemRow> update = phases.get(2).systems();
        assertThat(update).extracting(SystemRow::simpleName).containsExactly("CameraSystem", "AnimSystem");
        assertThat(update.get(0).family()).isEqualTo("(any entity)");
        assertThat(update.get(0).stopsWhenPaused()).isFalse();
        assertThat(update.get(1).stopsWhenPaused()).isTrue();
        assertThat(update.get(1).className()).isEqualTo("com.example.AnimSystem");
    }

    @Test
    void theLiveSessionKeepsTheLastGoodListWhenAReplyIsMalformed() {
        LiveSession live = new LiveSession();
        live.handle(LinkProtocol.decode(REPLY));
        assertThat(live.pipeline()).hasSize(3);
        assertThat(live.paused()).isTrue();

        live.handle(LinkProtocol.decode("{\"type\":\"systems\",\"id\":10,\"phases\":[{\"phase\":\"LATER\"}]}"));
        assertThat(live.pipelineError()).isEqualTo("Unknown phase \"LATER\" in the game's systems reply");
        assertThat(live.pipeline()).as("the last good list stays").hasSize(3);

        live.handle(LinkProtocol.decode(REPLY));
        assertThat(live.pipelineError()).isNull();
        live.reset();
        assertThat(live.pipeline()).isNull();
    }

    @Test
    void malformedRepliesAreRejected() {
        assertThatThrownBy(() -> SystemPipelineModel.fromLink(LinkProtocol.decode("{\"type\":\"systems\"}").body()))
                .hasMessage("The game's systems reply has no phases");
        assertThatThrownBy(() -> SystemPipelineModel.fromLink(LinkProtocol.decode(
                "{\"type\":\"systems\",\"phases\":[{\"millis\":1}]}").body()))
                .hasMessageContaining("has no name");
        assertThatThrownBy(() -> SystemPipelineModel.fromLink(LinkProtocol.decode(
                "{\"type\":\"systems\",\"phases\":[{\"phase\":\"FIXED\",\"systems\":[{\"index\":0}]}]}").body()))
                .hasMessage("A system in FIXED has no class name");
    }
}
