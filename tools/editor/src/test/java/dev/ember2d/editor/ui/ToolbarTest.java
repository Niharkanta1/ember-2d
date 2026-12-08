package dev.ember2d.editor.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.type.ImInt;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ToolbarTest {

    private static final Toolbar.State IDLE = new Toolbar.State(true, true, false, true, false, false, false,
            "demo-platformer", null);
    private static final Toolbar.State RUNNING = new Toolbar.State(false, false, false, false, true, true, false,
            "demo-platformer", ":demo-platformer:desktop:run");
    private static final Toolbar.State PAUSED = new Toolbar.State(false, false, false, false, true, true, true,
            "demo-platformer", ":demo-platformer:desktop:run");
    private static final Toolbar.State EMPTY = new Toolbar.State(false, false, false, false, false, false, false,
            null, null);

    private final List<String> calls = new ArrayList<>();
    private final Toolbar.Actions actions = new Toolbar.Actions() {
        @Override
        public void save() {
            calls.add("save");
        }

        @Override
        public void undo() {
            calls.add("undo");
        }

        @Override
        public void redo() {
            calls.add("redo");
        }

        @Override
        public void play() {
            calls.add("play");
        }

        @Override
        public void pause() {
            calls.add("pause");
        }

        @Override
        public void step() {
            calls.add("step");
        }

        @Override
        public void stop() {
            calls.add("stop");
        }
    };

    @BeforeEach
    void createContext() {
        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setDisplaySize(1280, 720);
        io.setDeltaTime(1f / 60f);
    }

    @AfterEach
    void destroyContext() {
        Icons.setAvailable(false);
        ImGui.destroyContext();
    }

    private static List<String> enabled(List<Toolbar.Button> buttons) {
        return buttons.stream().filter(Toolbar.Button::enabled).map(Toolbar.Button::id).toList();
    }

    private static List<String> active(List<Toolbar.Button> buttons) {
        return buttons.stream().filter(Toolbar.Button::active).map(Toolbar.Button::id).toList();
    }

    @Test
    void buttonsFollowTheState() {
        assertThat(enabled(Toolbar.editButtons(IDLE))).containsExactly("save", "undo");
        assertThat(enabled(Toolbar.playButtons(IDLE))).containsExactly("play");
        assertThat(active(Toolbar.playButtons(IDLE))).isEmpty();
        assertThat(enabled(Toolbar.playButtons(RUNNING))).containsExactly("pause", "stop");
        assertThat(active(Toolbar.playButtons(RUNNING))).containsExactly("play");
        assertThat(enabled(Toolbar.playButtons(PAUSED))).containsExactly("pause", "step", "stop");
        assertThat(active(Toolbar.playButtons(PAUSED))).containsExactly("play", "pause");
        assertThat(Toolbar.playButtons(PAUSED).get(1).tooltip()).startsWith("Resume");
        assertThat(enabled(Toolbar.editButtons(EMPTY))).isEmpty();
        assertThat(enabled(Toolbar.playButtons(EMPTY))).isEmpty();
    }

    @Test
    void eachButtonCallsItsAction() {
        for (String id : List.of("save", "undo", "redo", "play", "pause", "step", "stop")) {
            Toolbar.run(id, actions);
        }
        assertThat(calls).containsExactly("save", "undo", "redo", "play", "pause", "step", "stop");
    }

    @Test
    void drawsInEveryStateWithAndWithoutIcons() {
        for (boolean bundled : new boolean[] {true, false}) {
            ImGui.destroyContext();
            ImGui.createContext();
            ImGuiIO io = ImGui.getIO();
            io.setDisplaySize(1280, 720);
            io.setDeltaTime(1f / 60f);
            if (bundled) {
                Fonts.load(io, 1f);
            } else {
                Icons.setAvailable(false);
            }
            io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
            for (Theme.Kind kind : Theme.Kind.values()) {
                Theme.apply(ImGui.getStyle(), kind, 1.25f);
                for (Toolbar.State state : List.of(IDLE, RUNNING, PAUSED, EMPTY)) {
                    assertThatCode(() -> {
                        ImGui.newFrame();
                        Toolbar.draw(actions, state);
                        ImGui.render();
                    }).doesNotThrowAnyException();
                }
            }
        }
        assertThat(calls).isEmpty();
        assertThat(ImGui.getStyle().getFontScaleMain()).isEqualTo(1.25f);
    }
}
