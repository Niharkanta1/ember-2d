package dev.ember2d.editor.lighting;

import dev.ember2d.editor.ui.Theme;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.light.LightingStats;
import imgui.ImGui;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.List;

/**
 * The Lighting panel (F-060), a tab beside Problems: the budgets from the lit Scene View's last frame, the render
 * layers the preview uses (editable; the derived list is the default) and the validation findings. It draws what it
 * is given and reports what the user did; the Scene View owns the preview.
 */
public final class LightingPanel {

    /** What the panel shows. {@code stats} and {@code settings} are null before a lit frame. */
    public record View(boolean lightingOn, String failure, LightingStats stats, LightingSettings settings,
            List<String> layers, boolean layersDerived, List<LightingProblem> findings) {
    }

    /** What the user did this frame: new layers (null = no change), back to the derived layers, an entity to select. */
    public record Action(List<String> layers, boolean deriveLayers, String select) {
        static final Action NONE = new Action(null, false, null);
    }

    private final ImString layersInput = new ImString(256);
    private String shownLayers;

    public Action draw(View view) {
        if (!view.lightingOn()) {
            ImGui.textWrapped("Turn on Lighting in the Scene View toolbar to see the budgets and check the scene's "
                    + "lights and occluders.");
            return Action.NONE;
        }
        if (view.failure() != null) {
            Theme.error("Lighting is off: " + view.failure());
        }
        Action action = Action.NONE;
        if (ImGui.collapsingHeader("Budgets", imgui.flag.ImGuiTreeNodeFlags.DefaultOpen)) {
            drawBudgets(view);
        }
        if (ImGui.collapsingHeader("Preview layers", imgui.flag.ImGuiTreeNodeFlags.DefaultOpen)) {
            action = drawLayers(view);
        }
        if (ImGui.collapsingHeader("Checks (" + view.findings().size() + ")",
                imgui.flag.ImGuiTreeNodeFlags.DefaultOpen)) {
            String select = drawFindings(view.findings());
            if (select != null) {
                action = new Action(action.layers(), action.deriveLayers(), select);
            }
        }
        return action;
    }

    private static void drawBudgets(View view) {
        LightingStats s = view.stats();
        LightingSettings settings = view.settings();
        if (s == null || settings == null) {
            ImGui.textDisabled("No lit frame yet.");
            return;
        }
        ImGui.textDisabled("One frame at the view size; the game's resolution may differ.");
        ImGui.text(budgetLine(s, settings));
        ImGui.text("lightmap " + s.lightmapWidth + " x " + s.lightmapHeight + " (scale " + settings.lightmapScale
                + "), " + s.shadowQuads + " shadow quads, " + s.segmentsTested + " segments tested, "
                + s.staticSegments + " static");
    }

    /** "drawn 4 of 256, shadowed 4 of 32, culled 0, draw calls 7, 1.2 ms". */
    static String budgetLine(LightingStats s, LightingSettings settings) {
        return "lights " + s.lights + ", drawn " + s.drawn + " of " + settings.maxLights + ", shadowed " + s.shadowed
                + " of " + settings.maxShadowedLights + ", culled " + s.culled + ", draw calls " + s.drawCalls + ", "
                + String.format(java.util.Locale.ROOT, "%.1f", s.buildMillis) + " ms";
    }

    private Action drawLayers(View view) {
        String joined = String.join(", ", view.layers());
        if (!joined.equals(shownLayers)) {
            shownLayers = joined;
            layersInput.set(joined);
        }
        ImGui.textDisabled(view.layersDerived() ? "Derived from the map and the scene; the game sets its own with "
                + "Renderer.setLayers. Layers after the composite layer are not lit."
                : "Set here for the preview only; the game sets its own with Renderer.setLayers.");
        ImGui.setNextItemWidth(-1f);
        ImGui.inputText("##lightingLayers", layersInput);
        ImGui.setItemTooltip("Render layer names in draw order, separated by commas; Enter or leave the field to apply");
        if (ImGui.isItemDeactivatedAfterEdit()) {
            List<String> parsed = parseLayers(layersInput.get());
            shownLayers = null;
            return parsed.isEmpty() ? new Action(null, true, null) : new Action(parsed, false, null);
        }
        if (!view.layersDerived()) {
            if (ImGui.smallButton("Use the derived layers")) {
                shownLayers = null;
                return new Action(null, true, null);
            }
        }
        return Action.NONE;
    }

    /** Comma-separated names, trimmed, blanks and repeats dropped. */
    static List<String> parseLayers(String text) {
        List<String> out = new ArrayList<>();
        for (String part : text.split(",")) {
            String name = part.strip();
            if (!name.isEmpty() && !out.contains(name)) {
                out.add(name);
            }
        }
        return out;
    }

    private static String drawFindings(List<LightingProblem> findings) {
        if (findings.isEmpty()) {
            ImGui.textDisabled("No problems found.");
            return null;
        }
        String select = null;
        for (int i = 0; i < findings.size(); i++) {
            LightingProblem p = findings.get(i);
            ImGui.bullet();
            ImGui.sameLine();
            if (p.entityId() != null) {
                if (ImGui.selectable(p.message() + "##finding" + i)) {
                    select = p.entityId();
                }
                ImGui.setItemTooltip("Select " + p.entityName());
            } else {
                ImGui.textWrapped(p.message());
            }
        }
        return select;
    }
}
