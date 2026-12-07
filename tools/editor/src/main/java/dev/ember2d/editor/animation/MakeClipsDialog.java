package dev.ember2d.editor.animation;

import imgui.ImGui;
import imgui.type.ImString;
import java.nio.file.Path;
import java.util.List;

/**
 * {@code Make Clips…} (F-058): runs the {@code makeClips} task (F-028), the import path for sprite strips and Aseprite
 * exports. The editor opens the new {@code anim/<name>.clips.json} when the task succeeds.
 */
public final class MakeClipsDialog {

    /** What the dialog asks of the editor. */
    public interface Host {
        /** Starts the task; returns null, or why it could not start (another task is running). */
        String run(String from, String name, String frame, String duration, Path output);
    }

    private static final String TITLE = "Make Clips";

    private final ImString from = new ImString("gfx/", 128);
    private final ImString name = new ImString(64);
    private final ImString frame = new ImString(16);
    private final ImString duration = new ImString(16);
    private Path assetsDir;
    private boolean openRequested;
    private String problem;

    public void open(Path gameAssetsDir) {
        assetsDir = gameAssetsDir;
        problem = null;
        openRequested = true;
    }

    public void draw(Host host) {
        if (openRequested) {
            ImGui.openPopup(TITLE);
            openRequested = false;
        }
        if (!ImGui.beginPopupModal(TITLE)) {
            return;
        }
        ImGui.textWrapped("Writes anim/<name>.clips.json from a folder of PNG strips (one clip per image; the frame "
                + "size from \"run (32x32).png\" or below) or from an Aseprite JSON export (one clip per tag).");
        ImGui.pushItemWidth(240f);
        ImGui.inputText("From", from);
        ImGui.setItemTooltip("Relative to the game's assets: gfx/hero or gfx/hero.json");
        ImGui.inputTextWithHint("Name", "the folder or file name", name);
        ImGui.inputTextWithHint("Frame", "32x32 (strips only)", frame);
        ImGui.inputTextWithHint("Duration", "0.1 s (strips only)", duration);
        ImGui.popItemWidth();
        List<String> problems = AnimationFiles.makeClipsProblems(assetsDir, from.get(), name.get(), frame.get(),
                duration.get());
        for (String p : problems) {
            ImGui.textColored(0.95f, 0.76f, 0.31f, 1f, p);
        }
        if (problem != null) {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, problem);
        }
        Path output = AnimationFiles.makeClipsOutput(assetsDir, from.get(), name.get());
        if (output != null) {
            ImGui.textDisabled("Writes " + AnimationFiles.relative(assetsDir, output) + "; see Task Output.");
        }
        ImGui.beginDisabled(!problems.isEmpty());
        if (ImGui.button("Make Clips")) {
            problem = host.run(from.get(), name.get(), frame.get(), duration.get(), output);
            if (problem == null) {
                ImGui.closeCurrentPopup();
            }
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }
}
