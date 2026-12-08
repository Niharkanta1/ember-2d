package dev.ember2d.editor.lighting;

import dev.ember2d.editor.scene.SceneLightingDocument;
import dev.ember2d.editor.scene.SceneLightingDocument.Sun;
import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.flag.ImGuiColorEditFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The Lighting part of Scene Settings (F-060): the scene file's {@code settings.lighting} block. Each field shows the
 * value the game will use (the runtime default when the file does not set it, greyed); editing sets it, and the
 * {@code x} button next to a set value removes it from the file. Returns at most one edit per frame.
 */
public final class SceneLightingSection {

    /** One change: the new block (null removes it), the undo label and a merge key for drags (or null). */
    public record Edit(SceneLightingDocument lighting, String label, String mergeKey) { }

    // runtime defaults (LightingEnvironment, DirectionalLight, LightingSettings); LightingDefaultsTest keeps them equal
    static final float[] AMBIENT = {1f, 1f, 1f, 1f};
    static final float AMBIENT_INTENSITY = 1f;
    static final float[] SUN_COLOR = {1f, 0.95f, 0.85f, 1f};
    static final float SUN_INTENSITY = 0.6f;
    static final float SUN_ANGLE = 225f;
    static final float SUN_SHADOW_LENGTH = 1f;
    static final float SUN_SOURCE_SPREAD = 0.1f;
    static final int SUN_SHADOW_LAYERS = 1;
    static final float SUN_ELEVATION = 0.6f;
    static final String[] SCALES = {"1", "0.5", "0.25"};

    private final ImString layerInput = new ImString(64);
    private String syncedLayer;
    private String newPairTexture;
    private String newPairNormal;

    /**
     * Draws the section.
     *
     * @param current  the block, or null when the file has none
     * @param textures texture asset IDs for the normal map pair combos
     * @param readOnly no edits (the widgets are greyed)
     */
    public Edit draw(SceneLightingDocument current, List<String> textures, boolean readOnly) {
        ImGui.spacing();
        if (current == null) {
            ImGui.text("Lighting");
            ImGui.sameLine();
            ImGui.textDisabled("(no lighting block: the game's code decides)");
            ImGui.beginDisabled(readOnly);
            boolean add = ImGui.smallButton("Add lighting block");
            ImGui.endDisabled();
            ImGui.setItemTooltip("Writes settings.lighting; apply it in the game with SceneLighting (F-060)");
            return add ? new Edit(SceneLightingDocument.EMPTY, "Add Lighting Block", null) : null;
        }
        if (!ImGui.collapsingHeader("Lighting##sceneLighting", ImGuiTreeNodeFlags.DefaultOpen)) {
            return null;
        }
        Edit edit = null;
        ImGui.beginDisabled(readOnly);
        ImGui.textDisabled("Applied with SceneLighting.settings(...) and SceneLighting.apply(...); grey = default.");

        // ambient
        float[] ambient = colorOr(current.ambient(), AMBIENT);
        edit = first(edit, color("Ambient", "ambient", ambient, current.ambient() != null,
                hex -> current.withAmbient(hex)));
        edit = first(edit, drag("Ambient intensity", "ambientIntensity", current.ambientIntensity(),
                AMBIENT_INTENSITY, 0.01f, 0f, 4f, current::withAmbientIntensity));

        // sun
        Sun sun = current.sunOrEmpty();
        if (ImGui.treeNode("Sun##sceneLightingSun")) {
            edit = first(edit, check("Enabled##sun", "sun.enabled", sun.enabled(), false,
                    v -> current.withSun(new Sun(v, sun.color(), sun.intensity(), sun.angle(), sun.castShadows(),
                            sun.shadowLength(), sun.sourceSpread(), sun.shadowLayers(), sun.elevation()))));
            edit = first(edit, color("Colour##sun", "sun.color", colorOr(sun.color(), SUN_COLOR), sun.color() != null,
                    hex -> current.withSun(new Sun(sun.enabled(), hex, sun.intensity(), sun.angle(),
                            sun.castShadows(), sun.shadowLength(), sun.sourceSpread(), sun.shadowLayers(),
                            sun.elevation()))));
            edit = first(edit, drag("Intensity##sun", "sun.intensity", sun.intensity(), SUN_INTENSITY, 0.01f, 0f, 4f,
                    v -> current.withSun(new Sun(sun.enabled(), sun.color(), v, sun.angle(), sun.castShadows(),
                            sun.shadowLength(), sun.sourceSpread(), sun.shadowLayers(), sun.elevation()))));
            edit = first(edit, drag("Angle##sun", "sun.angle", sun.angle(), SUN_ANGLE, 1f, -360f, 720f,
                    v -> current.withSun(new Sun(sun.enabled(), sun.color(), sun.intensity(), v, sun.castShadows(),
                            sun.shadowLength(), sun.sourceSpread(), sun.shadowLayers(), sun.elevation()))));
            edit = first(edit, check("Cast shadows##sun", "sun.castShadows", sun.castShadows(), true,
                    v -> current.withSun(new Sun(sun.enabled(), sun.color(), sun.intensity(), sun.angle(), v,
                            sun.shadowLength(), sun.sourceSpread(), sun.shadowLayers(), sun.elevation()))));
            edit = first(edit, drag("Shadow length##sun", "sun.shadowLength", sun.shadowLength(), SUN_SHADOW_LENGTH,
                    0.05f, 0f, 1000f,
                    v -> current.withSun(new Sun(sun.enabled(), sun.color(), sun.intensity(), sun.angle(),
                            sun.castShadows(), v, sun.sourceSpread(), sun.shadowLayers(), sun.elevation()))));
            edit = first(edit, drag("Source spread##sun", "sun.sourceSpread", sun.sourceSpread(), SUN_SOURCE_SPREAD,
                    0.01f, 0f, 1000f,
                    v -> current.withSun(new Sun(sun.enabled(), sun.color(), sun.intensity(), sun.angle(),
                            sun.castShadows(), sun.shadowLength(), v, sun.shadowLayers(), sun.elevation()))));
            edit = first(edit, integer("Shadow layers##sun", "sun.shadowLayers", sun.shadowLayers(),
                    SUN_SHADOW_LAYERS, 0, Integer.MAX_VALUE,
                    v -> current.withSun(new Sun(sun.enabled(), sun.color(), sun.intensity(), sun.angle(),
                            sun.castShadows(), sun.shadowLength(), sun.sourceSpread(), v, sun.elevation()))));
            edit = first(edit, drag("Elevation##sun", "sun.elevation", sun.elevation(), SUN_ELEVATION, 0.01f, 0f, 1f,
                    v -> current.withSun(new Sun(sun.enabled(), sun.color(), sun.intensity(), sun.angle(),
                            sun.castShadows(), sun.shadowLength(), sun.sourceSpread(), sun.shadowLayers(), v))));
            ImGui.treePop();
        }

        // settings
        edit = first(edit, check("Normal maps", "normalMaps", current.normalMaps(), false, current::withNormalMaps));
        edit = first(edit, integer("Bands", "bands", current.bands(), 0, 0, 255, current::withBands));
        String mode = current.mode() == null ? SceneLightingDocument.MODES.get(0) : current.mode();
        greyIfDefault(current.mode() == null);
        if (ImGui.beginCombo("Mode", mode)) {
            for (String m : SceneLightingDocument.MODES) {
                if (ImGui.selectable(m, m.equals(mode)) && !m.equals(current.mode())) {
                    edit = first(edit, new Edit(current.withMode(m), "Edit Lighting Mode", null));
                }
            }
            ImGui.endCombo();
        }
        endGrey(current.mode() == null);
        edit = first(edit, reset("mode", current.mode() != null, () -> current.withMode(null)));
        String scale = current.lightmapScale() == null ? "1" : number(current.lightmapScale());
        greyIfDefault(current.lightmapScale() == null);
        if (ImGui.beginCombo("Lightmap scale", scale)) {
            for (String s : SCALES) {
                if (ImGui.selectable(s, s.equals(scale))) {
                    edit = first(edit, new Edit(current.withLightmapScale(Float.parseFloat(s)),
                            "Edit Lightmap Scale", null));
                }
            }
            ImGui.endCombo();
        }
        endGrey(current.lightmapScale() == null);
        edit = first(edit, reset("lightmapScale", current.lightmapScale() != null,
                () -> current.withLightmapScale(null)));
        if (!Objects.equals(syncedLayer, current.compositeLayerOrDefault())) {   // undo, another file
            syncedLayer = current.compositeLayerOrDefault();
            layerInput.set(syncedLayer);
        }
        greyIfDefault(current.compositeLayer() == null);
        if (ImGui.inputText("Composite layer", layerInput) && !layerInput.get().isBlank()
                && !Objects.equals(layerInput.get().strip(), current.compositeLayerOrDefault())) {
            syncedLayer = layerInput.get().strip();
            edit = first(edit, new Edit(current.withCompositeLayer(syncedLayer), "Edit Composite Layer",
                    "lighting:compositeLayer"));
        }
        endGrey(current.compositeLayer() == null);
        ImGui.setItemTooltip("The render layer where the lightmap is applied: layers before it are lit");
        edit = first(edit, reset("compositeLayer", current.compositeLayer() != null,
                () -> current.withCompositeLayer(null)));

        edit = first(edit, pairs(current, textures));

        for (String problem : current.problems()) {
            Theme.warning(problem);
        }
        if (ImGui.smallButton("Remove lighting block")) {
            edit = first(edit, new Edit(null, "Remove Lighting Block", null));
        }
        ImGui.endDisabled();
        return edit;
    }

    private Edit pairs(SceneLightingDocument current, List<String> textures) {
        Edit edit = null;
        ImGui.text("Normal map pairs");
        ImGui.sameLine();
        ImGui.textDisabled("(texture -> normal map; tileset normalMap properties are applied too)");
        int flags = ImGuiTableFlags.Borders | ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingStretchProp;
        if (ImGui.beginTable("##normalMapPairs", 3, flags)) {
            ImGui.tableSetupColumn("Texture");
            ImGui.tableSetupColumn("Normal map");
            ImGui.tableSetupColumn("", 0, 0.2f);
            ImGui.tableHeadersRow();
            int row = 0;
            for (Map.Entry<String, String> pair : current.normalMapPairs().entrySet()) {
                ImGui.tableNextRow();
                ImGui.tableSetColumnIndex(0);
                ImGui.text(pair.getKey());
                ImGui.tableSetColumnIndex(1);
                String chosen = combo("##pairNormal" + row, pair.getValue(), textures);
                if (!chosen.equals(pair.getValue())) {
                    edit = first(edit, new Edit(current.withNormalMapPair(pair.getKey(), chosen),
                            "Edit Normal Map Pair", null));
                }
                ImGui.tableSetColumnIndex(2);
                if (ImGui.smallButton("Remove##pair" + row)) {
                    edit = first(edit, new Edit(current.withNormalMapPair(pair.getKey(), null),
                            "Remove Normal Map Pair", null));
                }
                row++;
            }
            ImGui.tableNextRow();
            ImGui.tableSetColumnIndex(0);
            newPairTexture = combo("##newPairTexture", newPairTexture == null ? "" : newPairTexture, textures);
            ImGui.tableSetColumnIndex(1);
            newPairNormal = combo("##newPairNormal", newPairNormal == null ? "" : newPairNormal, textures);
            ImGui.tableSetColumnIndex(2);
            boolean ready = newPairTexture != null && !newPairTexture.isEmpty() && newPairNormal != null
                    && !newPairNormal.isEmpty() && !current.normalMapPairs().containsKey(newPairTexture);
            ImGui.beginDisabled(!ready);
            if (ImGui.smallButton("Add##pair")) {
                edit = first(edit, new Edit(current.withNormalMapPair(newPairTexture, newPairNormal),
                        "Add Normal Map Pair", null));
                newPairTexture = null;
                newPairNormal = null;
            }
            ImGui.endDisabled();
            ImGui.endTable();
        }
        return edit;
    }

    private static String combo(String id, String value, List<String> options) {
        String chosen = value;
        if (ImGui.beginCombo(id, value.isEmpty() ? "(choose)" : value)) {
            for (String option : options) {
                if (ImGui.selectable(option, option.equals(value))) {
                    chosen = option;
                }
            }
            if (options.isEmpty()) {
                ImGui.textDisabled("No textures in the manifest.");
            }
            ImGui.endCombo();
        }
        return chosen;
    }

    // ---- field widgets ----

    private interface Set<T> {
        SceneLightingDocument apply(T value);
    }

    private Edit color(String label, String key, float[] rgba, boolean set, Set<String> setter) {
        greyIfDefault(!set);
        boolean changed = ImGui.colorEdit4(label, rgba, ImGuiColorEditFlags.AlphaBar);
        endGrey(!set);
        Edit edit = changed ? new Edit(setter.apply(SceneLightingDocument.hex(rgba[0], rgba[1], rgba[2], rgba[3])),
                "Edit Lighting " + key, "lighting:" + key) : null;
        return first(edit, reset(key, set, () -> setter.apply(null)));
    }

    private Edit drag(String label, String key, Float value, float fallback, float speed, float min, float max,
            Set<Float> setter) {
        float[] v = {value == null ? fallback : value};
        greyIfDefault(value == null);
        boolean changed = ImGui.dragFloat(label, v, speed, min, max, "%.2f");
        endGrey(value == null);
        Edit edit = changed ? new Edit(setter.apply(Math.max(min, Math.min(max, v[0]))), "Edit Lighting " + key,
                "lighting:" + key) : null;
        return first(edit, reset(key, value != null, () -> setter.apply(null)));
    }

    private Edit integer(String label, String key, Integer value, int fallback, int min, int max, Set<Integer> setter) {
        ImInt v = new ImInt(value == null ? fallback : value);
        greyIfDefault(value == null);
        boolean changed = ImGui.inputInt(label, v);
        endGrey(value == null);
        Edit edit = changed ? new Edit(setter.apply(Math.max(min, Math.min(max, v.get()))), "Edit Lighting " + key,
                "lighting:" + key) : null;
        return first(edit, reset(key, value != null, () -> setter.apply(null)));
    }

    private Edit check(String label, String key, Boolean value, boolean fallback, Set<Boolean> setter) {
        greyIfDefault(value == null);
        boolean changed = ImGui.checkbox(label, value == null ? fallback : value);
        endGrey(value == null);
        Edit edit = changed ? new Edit(setter.apply(!(value == null ? fallback : value)), "Edit Lighting " + key, null)
                : null;
        return first(edit, reset(key, value != null, () -> setter.apply(null)));
    }

    private interface Removal {
        SceneLightingDocument apply();
    }

    private static Edit reset(String key, boolean set, Removal removal) {
        if (!set) {
            return null;
        }
        ImGui.sameLine();
        boolean clicked = ImGui.smallButton("x##reset-" + key);
        ImGui.setItemTooltip("Remove " + key + " from the file (use the default)");
        return clicked ? new Edit(removal.apply(), "Reset Lighting " + key, null) : null;
    }

    private static void greyIfDefault(boolean isDefault) {
        if (isDefault) {
            ImGui.pushStyleVar(imgui.flag.ImGuiStyleVar.Alpha, ImGui.getStyle().getAlpha() * 0.6f);
        }
    }

    private static void endGrey(boolean isDefault) {
        if (isDefault) {
            ImGui.popStyleVar();
        }
    }

    private static float[] colorOr(String hex, float[] fallback) {
        float[] c = SceneLightingDocument.parseColor(hex);
        return c == null ? fallback.clone() : c;
    }

    static String number(float f) {
        return f == (long) f ? Long.toString((long) f) : Float.toString(f);
    }

    private static Edit first(Edit a, Edit b) {
        return a != null ? a : b;
    }
}
