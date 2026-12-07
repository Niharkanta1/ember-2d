package dev.ember2d.editor.animation;

import imgui.ImGui;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;

/**
 * {@code File › New Animation…} (F-058): a state machine for a clip set, written next to it as
 * {@code <name>.asm.json} with one state per clip, the first one initial, and no transitions.
 */
public final class NewAnimationDialog {

    /** What the dialog asks of the editor. */
    public interface Host {
        /** The file was written; the editor updates the manifest and opens it. */
        void created(Path file);
    }

    private static final String TITLE = "New Animation";

    private final ImString name = new ImString("hero", 64);
    private Path assetsDir;
    private List<Path> clipSets = List.of();
    private Function<Path, String> idFor;
    private Path clipSet;
    private boolean openRequested;
    private String problem;
    private Path readFor;
    private ClipsDocument read;
    private String readProblem;

    /** Opens the dialog; {@code idFor} gives a clip set file's manifest ID. */
    public void open(Path gameAssetsDir, Function<Path, String> clipSetId) {
        assetsDir = gameAssetsDir;
        idFor = clipSetId;
        clipSets = AnimationFiles.animations(gameAssetsDir).stream().filter(AnimationFiles::isClips).toList();
        clipSet = clipSets.isEmpty() ? null : clipSets.get(0);
        if (clipSet != null) {
            name.set(baseName(clipSet));
        }
        problem = null;
        readFor = null;
        openRequested = true;
    }

    /** The clip set read once per selection. */
    private ClipsDocument clips(Path p) {
        if (!p.equals(readFor)) {
            readFor = p;
            try {
                read = ClipsDocument.load(p);
                readProblem = null;
            } catch (IOException | RuntimeException e) {
                read = null;
                readProblem = e.getMessage();
            }
        }
        return read;
    }

    private static String baseName(Path clips) {
        String n = clips.getFileName().toString();
        return n.substring(0, n.length() - AnimationFiles.CLIPS.length());
    }

    public void draw(Host host) {
        if (openRequested) {
            ImGui.openPopup(TITLE);
            openRequested = false;
        }
        if (!ImGui.beginPopupModal(TITLE)) {
            return;
        }
        ImGui.pushItemWidth(240f);
        String preview = clipSet == null ? "(none)" : AnimationFiles.relative(assetsDir, clipSet);
        if (ImGui.beginCombo("Clip set", preview)) {
            for (Path p : clipSets) {
                if (ImGui.selectable(AnimationFiles.relative(assetsDir, p), p.equals(clipSet))) {
                    clipSet = p;
                    name.set(baseName(p));
                }
            }
            if (clipSets.isEmpty()) {
                ImGui.textDisabled("The game has no *.clips.json yet: run Make Clips first.");
            }
            ImGui.endCombo();
        }
        ImGui.inputText("Name", name);
        ImGui.setItemTooltip("Lower case; the file is <name>.asm.json beside the clip set, with ID asm.<name>");
        ImGui.popItemWidth();
        Path folder = clipSet == null ? assetsDir.resolve("anim") : clipSet.getParent();
        String id = clipSet == null ? null : idFor.apply(clipSet);
        List<String> problems = AnimationFiles.newAsmProblems(assetsDir, folder, name.get().trim(), id);
        ClipsDocument clips = clipSet == null ? null : clips(clipSet);
        if (clipSet != null && (clips == null || clips.clipNames().isEmpty())) {
            problems = new java.util.ArrayList<>(problems);
            problems.add(clips == null ? "Cannot read the clip set: " + readProblem : "The clip set has no clips");
        }
        for (String p : problems) {
            ImGui.textColored(0.95f, 0.76f, 0.31f, 1f, p);
        }
        if (problem != null) {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, problem);
        }
        if (clips != null && !clips.clipNames().isEmpty()) {
            ImGui.textDisabled("States: " + String.join(", ", clips.clipNames()) + " (initial: "
                    + clips.clipNames().get(0) + "). Writes "
                    + AnimationFiles.relative(assetsDir, folder.resolve(name.get().trim() + AnimationFiles.ASM))
                    + " and runs the assetManifest task.");
        }
        ImGui.beginDisabled(!problems.isEmpty());
        if (ImGui.button("Create")) {
            try {
                Path file = AnimationFiles.createAsm(folder, name.get().trim(), id, clips.clipNames());
                ImGui.closeCurrentPopup();
                host.created(file);
            } catch (IOException | RuntimeException e) {
                problem = e.getMessage();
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
