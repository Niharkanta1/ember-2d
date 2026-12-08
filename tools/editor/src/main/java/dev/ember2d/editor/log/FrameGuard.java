package dev.ember2d.editor.log;

import dev.ember2d.core.Log;
import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Keeps the editor running after an error while drawing (F-069, decision 2A). Each panel draws through
 * {@link #panel}, which records its name; an exception is logged with the panel and its stack trace, the rest of
 * that frame is not drawn, the panel is skipped from the next frame until {@link #resume}, and the error dialog opens. ImGui's error
 * recovery ({@code ConfigErrorRecovery}, asserts off) closes what the panel left open when the frame ends.
 */
public final class FrameGuard {

    /** What the error dialog's buttons do. */
    public interface Actions {
        void openLogFolder();

        void saveAllAndExit();
    }

    private static final Log LOG = Log.get("editor.ui");
    private static final String DIALOG = "Something went wrong##frameGuard";

    private final LongSupplier clock;
    private final Set<String> failed = new HashSet<>();
    private final Map<String, Long> lastLogged = new HashMap<>();
    private String current;
    private String dialogPanel;
    private String dialogText;
    private boolean openDialog;

    public FrameGuard() {
        this(System::currentTimeMillis);
    }

    FrameGuard(LongSupplier clock) {
        this.clock = clock;
    }

    /** Thrown by {@link #panel} after it logged an error, to end the frame early. */
    static final class FrameAborted extends RuntimeException {
        FrameAborted() {
            super(null, null, false, false);
        }
    }

    /**
     * Runs a whole frame's drawing. An error ends the frame's drawing early (the panels after it are drawn again from
     * the next frame); returns false then. The caller still ends the ImGui frame, whose error recovery closes what was
     * left open. Never throws a {@link RuntimeException}.
     */
    public boolean run(Runnable frame) {
        try {
            frame.run();
            return true;
        } catch (FrameAborted e) {
            return false;
        } catch (RuntimeException | LinkageError e) {
            fail(current == null ? "the editor" : current, e);
            return false;
        } finally {
            current = null;
        }
    }

    /**
     * Draws a panel; skips it while it is marked failed. An error is logged with the panel's name and ends the frame
     * (inside {@link #run}).
     */
    public void panel(String name, Runnable draw) {
        if (failed.contains(name)) {
            return;
        }
        String outer = current;
        current = name;
        try {
            draw.run();
        } catch (FrameAborted e) {
            throw e;
        } catch (RuntimeException | LinkageError e) {
            fail(name, e);
            throw new FrameAborted();
        }
        current = outer;
    }

    /** The panel being drawn, or null. */
    public String current() {
        return current;
    }

    /** Whether a panel is skipped after an error. */
    public boolean failed(String name) {
        return failed.contains(name);
    }

    /** Draws failed panels again (the dialog's Keep Working). */
    public void resume() {
        failed.clear();
    }

    void fail(String panel, Throwable e) {
        failed.add(panel);
        String key = panel + ":" + e;
        long now = clock.getAsLong();
        Long last = lastLogged.get(key);
        if (last == null || now - last >= 1000L) {
            lastLogged.put(key, now);
            LOG.error("Error while drawing " + panel + ": " + e, e);
        }
        dialogPanel = panel;
        StringWriter trace = new StringWriter();
        e.printStackTrace(new PrintWriter(trace));
        dialogText = trace.toString();
        openDialog = true;
    }

    /** Draws the error dialog; call once per frame outside any window. */
    public void drawDialog(Actions actions) {
        if (openDialog) {
            ImGui.openPopup(DIALOG);
            openDialog = false;
        }
        ImGui.setNextWindowSize(ImGui.getFontSize() * 40f, 0f, imgui.flag.ImGuiCond.Appearing);
        if (!ImGui.beginPopupModal(DIALOG, imgui.flag.ImGuiWindowFlags.None)) {
            return;
        }
        try {
            ImGui.textWrapped("Something went wrong in " + dialogPanel + ". The error is in the log. That panel is "
                    + "paused; your other work is still here and can be saved.");
            String first = dialogText == null ? "" : dialogText.lines().findFirst().orElse("");
            Theme.error(first);
            if (ImGui.button("Copy Details")) {
                ImGui.setClipboardText(dialogText == null ? "" : dialogText);
            }
            ImGui.sameLine();
            if (ImGui.button("Open Log Folder")) {
                actions.openLogFolder();
            }
            ImGui.sameLine();
            if (ImGui.button("Keep Working")) {
                resume();
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.button("Save All and Exit")) {
                ImGui.closeCurrentPopup();
                actions.saveAllAndExit();
            }
        } finally {
            ImGui.endPopup();
        }
    }

    /** The text of the last error, for tests. */
    String lastError() {
        return dialogText;
    }
}
