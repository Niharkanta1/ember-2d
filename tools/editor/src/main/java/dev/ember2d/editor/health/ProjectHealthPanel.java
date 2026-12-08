package dev.ember2d.editor.health;

import dev.ember2d.editor.assets.AssetIndex;
import dev.ember2d.editor.assets.AssetReferenceIndex;
import dev.ember2d.editor.assets.Opener;
import imgui.ImGui;
import imgui.flag.ImGuiTreeNodeFlags;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The Project Health window (F-055): the rows of {@link ProjectHealth} in groups. Read-only. */
public final class ProjectHealthPanel {

    /** What the panel asks of the editor. */
    public interface Host {
        /** Opens a row's source. */
        void open(Opener opener);

        /** Reads the assets folder and references again (the Refresh button). */
        void refresh();
    }

    private final Path projectRoot;
    private BuildChecks.Result build;
    private List<HealthItem> items = List.of();
    private AssetReferenceIndex checkedRefs;
    private String checkedSchema;
    private String checkedAt = "";

    public ProjectHealthPanel(Path projectRoot) {
        this.projectRoot = projectRoot;
        this.build = BuildChecks.check(projectRoot, System.getenv());
    }

    /** Rebuilds the rows when the references or the schema problem changed since the last check. */
    public void update(AssetIndex assets, AssetReferenceIndex refs, String schemaProblem) {
        if (refs == checkedRefs && Objects.equals(schemaProblem, checkedSchema)) {
            return;
        }
        checkedRefs = refs;
        checkedSchema = schemaProblem;
        items = ProjectHealth.check(assets, refs, schemaProblem, build);
        checkedAt = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
    }

    /** The number of problem rows (not unused assets or build notes). */
    public int problemCount() {
        return (int) items.stream().filter(i -> ProjectHealth.isProblem(i, build)).count();
    }

    public List<HealthItem> items() {
        return items;
    }

    public void draw(Host host) {
        if (ImGui.button("Refresh")) {
            build = BuildChecks.check(projectRoot, System.getenv());
            checkedRefs = null;
            host.refresh();
        }
        ImGui.sameLine();
        ImGui.textDisabled("Checked " + checkedAt + ". Read-only: nothing here changes a file.");
        Map<HealthItem.Group, List<HealthItem>> groups = new EnumMap<>(HealthItem.Group.class);
        for (HealthItem item : items) {
            groups.computeIfAbsent(item.group(), g -> new ArrayList<>()).add(item);
        }
        if (ImGui.beginChild("##healthRows")) {
            for (HealthItem.Group group : HealthItem.Group.values()) {
                List<HealthItem> rows = groups.getOrDefault(group, List.of());
                if (rows.isEmpty() && group != HealthItem.Group.MISSING_ID) {
                    continue;
                }
                int flags = group == HealthItem.Group.UNUSED ? ImGuiTreeNodeFlags.None : ImGuiTreeNodeFlags.DefaultOpen;
                boolean problem = rows.stream().anyMatch(r -> ProjectHealth.isProblem(r, build));
                if (problem) {
                    ImGui.pushStyleColor(imgui.flag.ImGuiCol.Text, 1f, 0.45f, 0.4f, 1f);
                }
                boolean open = ImGui.treeNodeEx(group.title + " (" + rows.size() + ")##" + group.name(), flags);
                if (problem) {
                    ImGui.popStyleColor();
                }
                if (!open) {
                    continue;
                }
                if (rows.isEmpty()) {
                    ImGui.textDisabled("None.");
                }
                for (int i = 0; i < rows.size(); i++) {
                    HealthItem row = rows.get(i);
                    if (row.opener() == null) {
                        ImGui.bulletText(row.message());
                    } else if (ImGui.selectable(row.message() + "##" + group.name() + i)) {
                        host.open(row.opener());
                    }
                }
                ImGui.treePop();
            }
        }
        ImGui.endChild();
    }
}
