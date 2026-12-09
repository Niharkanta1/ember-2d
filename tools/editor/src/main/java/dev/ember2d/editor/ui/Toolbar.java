package dev.ember2d.editor.ui;

import imgui.ImGui;
import imgui.ImGuiViewport;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiHoveredFlags;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import java.util.List;

/**
 * The row under the menu bar (F-068): Save, Undo, Redo on the left; Play, Pause, Step, Stop in the centre; the open
 * game and the running task on the right. The buttons call the same actions as the menus.
 */
public final class Toolbar {

    /** What the buttons do. */
    public interface Actions {
        void save();

        void undo();

        void redo();

        void play();

        void pause();

        void step();

        void stop();
    }

    /** What the toolbar shows this frame. */
    public record State(boolean canSave, boolean canUndo, boolean canRedo, boolean canPlay, boolean playing,
                        boolean linked, boolean paused, String game, String task) {
    }

    /** One button: what it shows and whether it is enabled or highlighted. */
    public record Button(String id, String icon, String text, String tooltip, boolean enabled, boolean active) {
    }

    private static final int FLAGS = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoDocking
            | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoScrollbar
            | ImGuiWindowFlags.NoNavFocus | ImGuiWindowFlags.NoBringToFrontOnFocus;

    private Toolbar() {
    }

    /** The left group. */
    public static List<Button> editButtons(State s) {
        return List.of(
                new Button("save", Icons.SAVE, "Save", "Save (Ctrl+S)", s.canSave(), false),
                new Button("undo", Icons.UNDO, "Undo", "Undo (Ctrl+Z)", s.canUndo(), false),
                new Button("redo", Icons.REDO, "Redo", "Redo (Ctrl+Y)", s.canRedo(), false));
    }

    /** The centre group. */
    public static List<Button> playButtons(State s) {
        return List.of(
                new Button("play", Icons.PLAY, "Play", "Play (F5)", s.canPlay() && !s.playing(), s.playing()),
                new Button("pause", Icons.PAUSE, "Pause", s.paused() ? "Resume (F6)" : "Pause (F6)", s.linked(),
                        s.paused()),
                new Button("step", Icons.STEP, "Step", "Step one frame (F7)", s.linked() && s.paused(), false),
                new Button("stop", Icons.STOP, "Stop", "Stop (Shift+F5)", s.playing(), false));
    }

    /** The toolbar's height at the current style. */
    public static float height() {
        return ImGui.getFrameHeight() + ImGui.getStyle().getFramePaddingY() * 2f + 2f;
    }

    /** Draws the toolbar as a fixed window at the top of the work area. */
    public static void draw(Actions actions, State state) {
        draw(actions, state, null);
    }

    /** As {@link #draw(Actions, State)}, with {@code afterPlay} drawing more controls after Stop (F-071). */
    public static void draw(Actions actions, State state, Runnable afterPlay) {
        ImGuiViewport viewport = ImGui.getMainViewport();
        float h = height();
        ImGui.setNextWindowPos(viewport.getWorkPosX(), viewport.getWorkPosY());
        ImGui.setNextWindowSize(viewport.getWorkSizeX(), h);
        ImGui.setNextWindowViewport(viewport.getID());
        Theme.Palette p = Theme.palette();
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowBorderSize, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 8f, ImGui.getStyle().getFramePaddingY());
        ImGui.pushStyleColor(ImGuiCol.WindowBg, Theme.r(p.bg0()), Theme.g(p.bg0()), Theme.b(p.bg0()), 1f);
        boolean open = ImGui.begin("##EditorToolbar", FLAGS);
        ImGui.popStyleColor();
        ImGui.popStyleVar(3);
        try {
            if (!open) {
                return;
            }
            group(editButtons(state), actions);
            List<Button> play = playButtons(state);
            float width = groupWidth(play);
            ImGui.sameLine(Math.max(ImGui.getCursorPosX() + 24f, (ImGui.getWindowWidth() - width) / 2f));
            group(play, actions);
            if (afterPlay != null) {
                afterPlay.run();
            }
            String right = (state.task() == null ? "" : Icons.label(Icons.SPINNER, state.task()) + "     ")
                    + (state.game() == null ? "" : Icons.label(Icons.GAME, state.game()));
            if (!right.isEmpty()) {
                float w = ImGui.calcTextSizeX(right);
                ImGui.sameLine(Math.max(ImGui.getCursorPosX() + 24f, ImGui.getWindowWidth() - w - 12f));
                ImGui.alignTextToFramePadding();
                ImGui.textDisabled(right);
            }
        } finally {
            ImGui.end();
        }
    }

    private static float groupWidth(List<Button> buttons) {
        float w = 0f;
        for (Button b : buttons) {
            w += ImGui.calcTextSizeX(face(b)) + ImGui.getStyle().getFramePaddingX() * 2f
                    + ImGui.getStyle().getItemSpacingX();
        }
        return w;
    }

    private static String face(Button b) {
        return Icons.available() ? b.icon() : b.text();
    }

    private static void group(List<Button> buttons, Actions actions) {
        boolean first = true;
        for (Button b : buttons) {
            if (!first) {
                ImGui.sameLine();
            }
            first = false;
            if (button(b)) {
                run(b.id(), actions);
            }
        }
    }

    private static boolean button(Button b) {
        Theme.Palette p = Theme.palette();
        boolean highlighted = b.active();
        if (highlighted) {
            ImGui.pushStyleColor(ImGuiCol.Button, Theme.r(p.accent()), Theme.g(p.accent()), Theme.b(p.accent()), 0.35f);
        } else {
            ImGui.pushStyleColor(ImGuiCol.Button, 0f, 0f, 0f, 0f);
        }
        ImGui.beginDisabled(!b.enabled());
        boolean clicked = ImGui.button(face(b) + "##toolbar." + b.id());
        ImGui.endDisabled();
        ImGui.popStyleColor();
        if (ImGui.isItemHovered(ImGuiHoveredFlags.AllowWhenDisabled | ImGuiHoveredFlags.DelayShort)) {
            ImGui.setTooltip(b.tooltip());
        }
        return clicked && b.enabled();
    }

    static void run(String id, Actions actions) {
        switch (id) {
            case "save" -> actions.save();
            case "undo" -> actions.undo();
            case "redo" -> actions.redo();
            case "play" -> actions.play();
            case "pause" -> actions.pause();
            case "step" -> actions.step();
            case "stop" -> actions.stop();
            default -> throw new IllegalArgumentException(id);
        }
    }
}
