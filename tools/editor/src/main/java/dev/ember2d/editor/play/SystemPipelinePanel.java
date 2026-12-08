package dev.ember2d.editor.play;

import dev.ember2d.core.Phase;
import dev.ember2d.editor.play.SystemPipelineModel.PhaseRow;
import dev.ember2d.editor.play.SystemPipelineModel.SystemRow;
import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.flag.ImGuiSelectableFlags;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiTreeNodeFlags;

/**
 * View › System Pipeline (F-052): the linked game's systems by phase, in run order, with their families, entity
 * counts, disabled and paused badges, and each phase's time. Read-only: nothing here changes the game.
 */
public final class SystemPipelinePanel {

    public static final String WINDOW = "System Pipeline";

    private String selectedClass;

    /**
     * Draws the panel's contents (inside its window). {@code refresh} asks the game for a new list.
     *
     * @param linked whether a game is linked now
     */
    public void draw(LiveSession live, boolean linked, Runnable refresh) {
        if (!linked) {
            ImGui.textDisabled("Run the game (F5) to see its systems.");
            selectedClass = null;
            return;
        }
        if (ImGui.smallButton("Refresh")) {
            refresh.run();
        }
        ImGui.sameLine();
        ImGui.textDisabled("Updates every second" + (live.paused() ? "; the game is paused" : "") + ". Read-only.");
        if (live.pipelineError() != null) {
            Theme.error(live.pipelineError());
        }
        if (live.pipeline() == null) {
            ImGui.textDisabled("Waiting for the game...");
            return;
        }
        for (PhaseRow phase : live.pipeline()) {
            if (!ImGui.collapsingHeader(phase.label() + "##phase" + phase.phase(), ImGuiTreeNodeFlags.DefaultOpen)) {
                continue;
            }
            if (phase.systems().isEmpty()) {
                ImGui.textDisabled("  No systems.");
                continue;
            }
            if (ImGui.beginTable("##systems" + phase.phase(), 5,
                    ImGuiTableFlags.RowBg | ImGuiTableFlags.BordersInnerV | ImGuiTableFlags.SizingStretchProp)) {
                ImGui.tableSetupColumn("#", ImGuiTableColumnFlags.WidthFixed, 22f);
                ImGui.tableSetupColumn("System");
                ImGui.tableSetupColumn("Family");
                ImGui.tableSetupColumn("Entities", ImGuiTableColumnFlags.WidthFixed, 56f);
                ImGui.tableSetupColumn("State", ImGuiTableColumnFlags.WidthFixed, 70f);
                ImGui.tableHeadersRow();
                for (SystemRow s : phase.systems()) {
                    ImGui.tableNextRow();
                    ImGui.tableNextColumn();
                    boolean selected = s.className().equals(selectedClass);
                    if (ImGui.selectable(Integer.toString(s.index()) + "##" + s.className(), selected,
                            ImGuiSelectableFlags.SpanAllColumns)) {
                        selectedClass = selected ? null : s.className();
                    }
                    ImGui.tableNextColumn();
                    if (s.enabled()) {
                        ImGui.text(s.simpleName());
                    } else {
                        ImGui.textDisabled(s.simpleName());
                    }
                    ImGui.tableNextColumn();
                    ImGui.textWrapped(s.family());
                    ImGui.tableNextColumn();
                    ImGui.text(Integer.toString(s.entities()));
                    ImGui.tableNextColumn();
                    if (!s.enabled()) {
                        Theme.warning("disabled");
                    } else if (live.paused() && s.stopsWhenPaused()) {
                        Theme.accent("paused");
                    } else if (s.runsWhenPaused() && (s.phase() == Phase.UPDATE || s.phase() == Phase.LATE)) {
                        ImGui.textDisabled("runs paused");
                    }
                }
                ImGui.endTable();
            }
        }
        if (selectedClass != null) {
            ImGui.separator();
            ImGui.textWrapped(selectedClass);
            ImGui.sameLine();
            if (ImGui.smallButton("Copy")) {
                ImGui.setClipboardText(selectedClass);
            }
        }
    }
}
