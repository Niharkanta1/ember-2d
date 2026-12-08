package dev.ember2d.editor.log;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import dev.ember2d.core.LogConfig;
import dev.ember2d.core.LogLevel;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.type.ImInt;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the guard in a real ImGui context without a window: a panel that throws mid-window must not end the editor. */
class FrameGuardTest {

    private final List<String> errors = new ArrayList<>();
    private final dev.ember2d.core.LogSink sink = (level, category, message, error) -> {
        if (level == LogLevel.ERROR) {
            errors.add(category + " " + message);
        }
    };
    private final AtomicLong now = new AtomicLong();

    @BeforeEach
    void setUp() {
        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setDisplaySize(1280, 720);
        io.setDeltaTime(1f / 60f);
        io.setConfigErrorRecovery(true);
        io.setConfigErrorRecoveryEnableAssert(false);
        io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
        LogConfig.addSink(sink);
    }

    @AfterEach
    void tearDown() {
        LogConfig.removeSink(sink);
        ImGui.destroyContext();
    }

    private boolean frame(FrameGuard guard, Runnable body) {
        ImGui.newFrame();
        boolean ok = guard.run(body);
        guard.drawDialog(new FrameGuard.Actions() {
            @Override
            public void openLogFolder() {
            }

            @Override
            public void saveAllAndExit() {
            }
        });
        ImGui.render();
        return ok;
    }

    private static void broken() {
        ImGui.begin("Broken");
        ImGui.beginChild("inner");
        throw new IllegalStateException("boom");
    }

    @Test
    void panelErrorIsLoggedSkippedAndTheFrameRecovers() {
        FrameGuard guard = new FrameGuard(now::get);
        int[] good = new int[1];
        Runnable body = () -> {
            guard.panel("Broken", FrameGuardTest::broken);
            guard.panel("Good", () -> {
                ImGui.begin("Good");
                ImGui.text("fine");
                ImGui.end();
                good[0]++;
            });
        };
        assertThatCode(() -> {
            assertThat(frame(guard, body)).isFalse();
            assertThat(frame(guard, body)).isTrue();
            assertThat(frame(guard, body)).isTrue();
        }).doesNotThrowAnyException();
        assertThat(guard.failed("Broken")).isTrue();
        assertThat(good[0]).isEqualTo(2);
        assertThat(errors).singleElement().asString().startsWith("editor.ui Error while drawing Broken")
                .contains("boom");
        assertThat(guard.lastError()).contains("IllegalStateException: boom").contains("FrameGuardTest.broken");
    }

    @Test
    void keepWorkingDrawsThePanelAgainAndRepeatsAreRateLimited() {
        FrameGuard guard = new FrameGuard(now::get);
        Runnable body = () -> guard.panel("Broken", FrameGuardTest::broken);
        frame(guard, body);
        guard.resume();
        now.set(500);
        frame(guard, body);
        assertThat(errors).hasSize(1);
        guard.resume();
        now.set(1600);
        frame(guard, body);
        assertThat(errors).hasSize(2);
    }

    @Test
    void errorsOutsidePanelsAreNamed() {
        FrameGuard guard = new FrameGuard(now::get);
        assertThat(frame(guard, () -> {
            throw new NoSuchMethodError("menu");
        })).isFalse();
        assertThat(errors).singleElement().asString().contains("the editor");
    }
}
