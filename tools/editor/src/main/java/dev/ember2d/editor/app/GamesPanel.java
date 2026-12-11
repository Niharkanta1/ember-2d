package dev.ember2d.editor.app;

import dev.ember2d.core.Log;
import dev.ember2d.editor.project.GameTags;
import dev.ember2d.editor.project.ProjectInspector;
import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.flag.ImGuiChildFlags;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiSelectableFlags;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The Games list of the Workspace panel: search by name, a tag filter, projects and demos as collapsible groups in a
 * scrollable box the user can make taller, and tags on each game (its {@code ...} menu, Tags).
 */
final class GamesPanel {

    /** What the list needs from the editor. */
    interface Host {
        /** A Gradle task is running: Run, Open ECS World and Move to Recycle Bin are off. */
        boolean busy();

        boolean isOpen(ProjectInspector.GameProject game);

        void run(ProjectInspector.GameProject game);

        void openWorld(ProjectInspector.GameProject game);

        void delete(ProjectInspector.GameProject game);
    }

    static final float LIST_HEIGHT = 300f;
    private static final Log LOG = Log.get("editor.workspace");

    private final Host host;
    private final GameTags tags;
    private final Set<String> filter = new LinkedHashSet<>();
    private final ImString search = new ImString(64);
    private final ImString newTag = new ImString(GameTags.MAX_LENGTH + 1);
    private String problem;
    /** Tests only: the screen centre of each clickable item, by its label, when not null. */
    Map<String, float[]> spots;

    GamesPanel(Path tagsFile, Host host) {
        this.host = host;
        this.tags = new GameTags(tagsFile);
        try {
            tags.load();
        } catch (IOException | SecurityException e) {
            problem = "Game tags not read: " + e.getMessage();
            LOG.warn(problem, e);
        }
    }

    GameTags tags() {
        return tags;
    }

    /** The ticked filter tags (live). */
    Set<String> filter() {
        return filter;
    }

    ImString search() {
        return search;
    }

    String problem() {
        return problem;
    }

    /** The games the list shows now, in order: projects, then demos. */
    List<ProjectInspector.GameProject> visible(List<ProjectInspector.GameProject> games) {
        List<ProjectInspector.GameProject> shown = tags.filter(games, filter, search.get());
        return Stream.concat(shown.stream().filter(g -> !g.builtInDemo()),
                shown.stream().filter(ProjectInspector.GameProject::builtInDemo)).toList();
    }

    void toggleFilter(String tag) {
        if (!filter.removeIf(t -> t.equalsIgnoreCase(tag))) {
            filter.add(tag);
        }
    }

    void draw(List<ProjectInspector.GameProject> games) {
        drawFilter(games);
        List<ProjectInspector.GameProject> visible = visible(games);
        if (ImGui.beginChild("##gameList", 0f, LIST_HEIGHT, ImGuiChildFlags.Borders | ImGuiChildFlags.ResizeY)) {
            if (visible.isEmpty()) {
                ImGui.textDisabled(games.isEmpty() ? "No games yet. Use Create Game below."
                        : "No games match the search or tag filter.");
            }
            drawGroup("Projects", visible.stream().filter(g -> !g.builtInDemo()).toList(), games);
            drawGroup("Demos", visible.stream().filter(ProjectInspector.GameProject::builtInDemo).toList(), games);
        }
        ImGui.endChild();
        ImGui.textDisabled("Drag the box's lower edge to make it taller.");
    }

    private void save() {
        try {
            tags.save();
            problem = null;
        } catch (IOException | SecurityException e) {
            problem = "Game tags not saved: " + e.getMessage();
            LOG.warn(problem, e);
        }
    }

    /** Search by name and the tag filter (any ticked tag). */
    private void drawFilter(List<ProjectInspector.GameProject> games) {
        ImGui.setNextItemWidth(-ImGui.calcTextSize("Tags (00)").x - 24f);
        ImGui.inputTextWithHint("##gameSearch", "Search games", search);
        ImGui.sameLine();
        String label = filter.isEmpty() ? "Tags" : "Tags (" + filter.size() + ")";
        if (ImGui.button(label + "###gameTagFilter")) {
            ImGui.openPopup("##gameTagFilterPopup");
        }
        spot("Tags");
        ImGui.setItemTooltip("Show only games with any of the ticked tags");
        if (ImGui.beginPopup("##gameTagFilterPopup")) {
            for (String tag : tags.known(games)) {
                long count = games.stream().filter(g -> tags.matches(g, List.of(tag), null)).count();
                boolean on = filtered(tag);
                if (ImGui.selectable((on ? "[x] " : "[ ] ") + tag + "  (" + count + ")##filter-" + tag, on,
                        ImGuiSelectableFlags.NoAutoClosePopups)) {
                    toggleFilter(tag);
                }
                spot("filter " + tag);
            }
            ImGui.separator();
            ImGui.beginDisabled(filter.isEmpty());
            if (ImGui.selectable("Clear filter")) {
                filter.clear();
            }
            ImGui.endDisabled();
            ImGui.endPopup();
        }
        if (!filter.isEmpty()) {
            ImGui.textDisabled("Showing:");
            for (String tag : List.copyOf(filter)) {
                ImGui.sameLine();
                if (ImGui.smallButton(tag + " x##active-" + tag)) {
                    filter.remove(tag);
                }
                ImGui.setItemTooltip("Remove from the filter");
            }
            ImGui.sameLine();
            if (ImGui.smallButton("Clear##clearTagFilter")) {
                filter.clear();
            }
        }
        if (problem != null) {
            Theme.error(problem);
        }
    }

    private void spot(String label) {
        if (spots != null) {
            spots.put(label, new float[] {(ImGui.getItemRectMinX() + ImGui.getItemRectMaxX()) / 2f,
                    (ImGui.getItemRectMinY() + ImGui.getItemRectMaxY()) / 2f});
        }
    }

    private boolean filtered(String tag) {
        return filter.stream().anyMatch(t -> t.equalsIgnoreCase(tag));
    }

    private void drawGroup(String title, List<ProjectInspector.GameProject> shown,
            List<ProjectInspector.GameProject> all) {
        if (shown.isEmpty()) {
            return;
        }
        if (ImGui.treeNodeEx(title + " (" + shown.size() + ")###gameGroup-" + title,
                ImGuiTreeNodeFlags.DefaultOpen | ImGuiTreeNodeFlags.SpanAvailWidth)) {
            drawTable(title, shown, all);
            ImGui.treePop();
        }
    }

    private void drawTable(String id, List<ProjectInspector.GameProject> games, List<ProjectInspector.GameProject> all) {
        // One column so the table stays readable in the narrow left dock: name and kind on the
        // first line, tags on the second, actions on the third.
        if (!ImGui.beginTable("##games-" + id, 1, ImGuiTableFlags.BordersInnerH | ImGuiTableFlags.RowBg)) {
            return;
        }
        ImGui.tableSetupColumn("Game", ImGuiTableColumnFlags.WidthStretch);
        for (ProjectInspector.GameProject game : games) {
            ImGui.tableNextRow();
            ImGui.tableSetColumnIndex(0);
            if (host.isOpen(game)) {
                Theme.accent(game.name());
            } else {
                ImGui.text(game.name());
            }
            ImGui.sameLine();
            ImGui.textDisabled(game.generatedByNewGame() ? "generated" : "built-in demo");
            drawChips(game);
            ImGui.beginDisabled(host.busy());
            if (ImGui.button("Run##" + game.name())) {
                host.run(game);
            }
            ImGui.sameLine();
            if (ImGui.button("Open ECS World##" + game.name())) {
                host.openWorld(game);
            }
            ImGui.endDisabled();
            ImGui.sameLine();
            String popupId = "game-actions##" + game.name();
            if (ImGui.button("...##more-" + game.name())) {
                newTag.set("");
                ImGui.openPopup(popupId);
            }
            spot("... " + game.name());
            ImGui.setItemTooltip("Tags and more actions");
            if (ImGui.beginPopup(popupId)) {
                boolean tagsMenu = ImGui.beginMenu("Tags");
                spot("menu Tags");
                if (tagsMenu) {
                    drawTagEditor(game, all);
                    ImGui.endMenu();
                }
                if (game.generatedByNewGame()) {
                    ImGui.separator();
                    ImGui.beginDisabled(host.busy());
                    if (ImGui.menuItem("Move to Recycle Bin...")) {
                        host.delete(game);
                    }
                    ImGui.endDisabled();
                }
                ImGui.endPopup();
            }
        }
        ImGui.endTable();
    }

    /** A game's tags as small buttons; a click adds the tag to the filter (or takes it out). */
    private void drawChips(ProjectInspector.GameProject game) {
        List<String> list = tags.tags(game);
        if (list.isEmpty()) {
            ImGui.textDisabled("no tags");
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                ImGui.sameLine(0f, 4f);
            }
            String tag = list.get(i);
            boolean on = filtered(tag);
            if (on) {
                ImGui.pushStyleColor(ImGuiCol.Button, ImGui.getStyle().getColor(ImGuiCol.ButtonActive));
            }
            if (ImGui.smallButton(tag + "##chip-" + game.name() + "-" + tag)) {
                toggleFilter(tag);
            }
            spot("chip " + game.name() + " " + tag);
            if (on) {
                ImGui.popStyleColor();
            }
            ImGui.setItemTooltip(on ? "Remove from the filter" : "Show only games tagged " + tag);
        }
    }

    /** The Tags menu of a game: tick preset and custom tags, add a new one, or go back to the defaults. */
    private void drawTagEditor(ProjectInspector.GameProject game, List<ProjectInspector.GameProject> all) {
        List<String> current = tags.tags(game);
        for (String tag : tags.known(all)) {
            boolean on = current.stream().anyMatch(t -> t.equalsIgnoreCase(tag));
            if (ImGui.selectable((on ? "[x] " : "[ ] ") + tag + "##tag-" + tag, on,
                    ImGuiSelectableFlags.NoAutoClosePopups)) {
                if (on) {
                    tags.remove(game, tag);
                } else {
                    tags.add(game, tag);
                }
                save();
            }
            spot("tag " + tag);
        }
        ImGui.separator();
        ImGui.setNextItemWidth(160f);
        boolean enter = ImGui.inputTextWithHint("##newTag", "Custom tag", newTag, ImGuiInputTextFlags.EnterReturnsTrue);
        ImGui.sameLine();
        ImGui.beginDisabled(newTag.get().isBlank());
        if ((ImGui.button("Add##addTag") || enter) && !newTag.get().isBlank()) {
            tags.add(game, newTag.get());
            newTag.set("");
            save();
        }
        ImGui.endDisabled();
        ImGui.separator();
        ImGui.beginDisabled(!tags.edited(game));
        if (ImGui.selectable("Reset to defaults (" + String.join(", ", GameTags.defaults(game)) + ")", false,
                ImGuiSelectableFlags.NoAutoClosePopups)) {
            tags.reset(game);
            save();
        }
        ImGui.endDisabled();
    }
}
