package dev.ember2d.editor.scene;

import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.type.ImBoolean;
import imgui.type.ImDouble;
import imgui.type.ImFloat;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.List;

/**
 * Draws a component's typed field rows (F-049) and returns at most one edit per frame. All value logic lives in
 * {@link TypedFieldEditor}; this class only maps rows to ImGui widgets. Unset fields show their default dimmed.
 */
public final class TypedFieldsPanel {

    /** A field edit: {@code valueJson} is the new JSON value, or null to remove the field (reset or unknown field). */
    public record Edit(String field, String valueJson) {
        public boolean removes() {
            return valueJson == null;
        }
    }

    private static final float UNSET_ALPHA = 0.55f;

    private TypedFieldsPanel() {
    }

    public static Edit draw(List<TypedFieldEditor.Row> rows) {
        Edit edit = null;
        int flags = ImGuiTableFlags.SizingStretchProp | ImGuiTableFlags.RowBg;
        if (ImGui.beginTable("##typedFields", 3, flags)) {
            ImGui.tableSetupColumn("Field", ImGuiTableColumnFlags.WidthFixed, 0f);
            ImGui.tableSetupColumn("Value", ImGuiTableColumnFlags.WidthStretch, 1f);
            ImGui.tableSetupColumn("##reset", ImGuiTableColumnFlags.WidthFixed, 0f);
            for (TypedFieldEditor.Row row : rows) {
                ImGui.tableNextRow();
                ImGui.pushID(row.name());
                ImGui.tableNextColumn();
                ImGui.alignTextToFramePadding();
                if (row.set()) {
                    ImGui.text(row.name());
                } else {
                    ImGui.textDisabled(row.name());
                }
                if (row.field() != null) {
                    ImGui.setItemTooltip(row.field().kind() + (row.set() ? "" : " (default)"));
                }
                ImGui.tableNextColumn();
                ImGui.setNextItemWidth(-1f);
                if (!row.set()) {
                    ImGui.pushStyleVar(ImGuiStyleVar.Alpha, ImGui.getStyle().getAlpha() * UNSET_ALPHA);
                }
                String changed = row.unknown() ? unknown(row) : widget(row);
                if (!row.set()) {
                    ImGui.popStyleVar();
                }
                if (row.error() != null) {
                    Theme.error(row.error());
                }
                ImGui.tableNextColumn();
                if (row.set() && !row.unknown()) {
                    if (ImGui.smallButton("x")) {
                        edit = new Edit(row.name(), null);
                    }
                    ImGui.setItemTooltip("Reset to the default (removes the field from the payload)");
                } else if (row.unknown()) {
                    if (ImGui.smallButton("Remove")) {
                        edit = new Edit(row.name(), null);
                    }
                }
                if (changed != null && edit == null) {
                    edit = new Edit(row.name(), changed);
                }
                ImGui.popID();
            }
            ImGui.endTable();
        }
        return edit;
    }

    /** Draws the widget for a known field; returns the new JSON value when the user changed it. */
    private static String widget(TypedFieldEditor.Row row) {
        String value = row.valueJson();
        ComponentSchemaDocument.FieldSchema field = row.field();
        switch (field.kind()) {
            case "INT": {
                ImInt v = new ImInt((int) TypedFieldEditor.numberOf(value));
                return ImGui.inputInt("##v", v) ? Integer.toString(v.get()) : null;
            }
            case "LONG": {
                ImDouble v = new ImDouble(Math.rint(TypedFieldEditor.numberOf(value)));
                return ImGui.inputDouble("##v", v, 1d, 10d, "%.0f")
                        ? Long.toString(Math.round(v.get())) : null;
            }
            case "FLOAT": {
                ImFloat v = new ImFloat((float) TypedFieldEditor.numberOf(value));
                return ImGui.inputFloat("##v", v, 0f, 0f, "%g") ? TypedFieldEditor.number(v.get()) : null;
            }
            case "DOUBLE": {
                ImDouble v = new ImDouble(TypedFieldEditor.numberOf(value));
                return ImGui.inputDouble("##v", v, 0d, 0d, "%g") ? Double.toString(v.get()) : null;
            }
            case "BOOLEAN": {
                ImBoolean v = new ImBoolean(TypedFieldEditor.booleanOf(value));
                return ImGui.checkbox("##v", v) ? Boolean.toString(v.get()) : null;
            }
            case "STRING": {
                String text = TypedFieldEditor.text(value);
                ImString v = new ImString(text, text.length() + 1024);
                return ImGui.inputText("##v", v) ? TypedFieldEditor.string(v.get()) : null;
            }
            case "ENUM": {
                String current = TypedFieldEditor.text(value);
                String result = null;
                if (ImGui.beginCombo("##v", current.isEmpty() ? "(none)" : current)) {
                    if (!row.set()) {
                        ImGui.popStyleVar();   // the popup is not dimmed like an unset row
                    }
                    for (String option : field.values()) {
                        if (ImGui.selectable(option, option.equals(current))) {
                            result = TypedFieldEditor.string(option);
                        }
                    }
                    if (!row.set()) {
                        ImGui.pushStyleVar(ImGuiStyleVar.Alpha, ImGui.getStyle().getAlpha() * UNSET_ALPHA);
                    }
                    ImGui.endCombo();
                }
                return result;
            }
            case "COLOR": {
                float[] c = TypedFieldEditor.colorOf(value);
                float[] rgba = c == null ? new float[] {1f, 1f, 1f, 1f} : c;
                return ImGui.colorEdit4("##v", rgba) ? TypedFieldEditor.colorJson(rgba) : null;
            }
            case "VECTOR2": {
                float[] v = TypedFieldEditor.vectorOf(value);
                float[] xy = v == null ? new float[2] : v;
                return ImGui.inputFloat2("##v", xy, "%g") ? TypedFieldEditor.vectorJson(xy) : null;
            }
            case "RECTANGLE": {
                float[] r = TypedFieldEditor.rectangleOf(value);
                float[] rect = r == null ? new float[4] : r;
                ImGui.setItemTooltip("x, y, width, height");
                return ImGui.inputFloat4("##v", rect, "%g") ? TypedFieldEditor.rectangleJson(rect) : null;
            }
            case "FLOATS":
                return floats(value);
            case "MATERIAL_PARAMS":
            case "STRING_MAP": {
                String text = value == null || "null".equals(value) ? "{}" : value;   // no default: null
                ImString v = new ImString(text, text.length() + 2048);
                if (ImGui.inputTextMultiline("##v", v, -1f, ImGui.getTextLineHeight() * 4f)) {
                    try {
                        TypedFieldEditor.set("{}", "x", v.get());   // only valid JSON is applied
                        return v.get();
                    } catch (IllegalArgumentException e) {
                        return null;
                    }
                }
                return null;
            }
            case "ENTITY_REF":
                ImGui.textDisabled("Set from a Tiled object reference or code");
                return null;
            default:
                ImGui.textDisabled("Not settable from data"
                        + (field.type() == null ? "" : " (" + field.type() + ")"));
                return null;
        }
    }

    private static String floats(String value) {
        float[] values = TypedFieldEditor.floatsOf(value);
        float[] list = values == null ? new float[0] : values;
        String result = null;
        for (int i = 0; i < list.length; i++) {
            ImGui.pushID(i);
            ImFloat v = new ImFloat(list[i]);
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() - ImGui.getFrameHeight() - 4f);
            if (ImGui.inputFloat("##e", v, 0f, 0f, "%g")) {
                float[] copy = list.clone();
                copy[i] = v.get();
                result = TypedFieldEditor.floatsJson(copy);
            }
            ImGui.sameLine();
            if (ImGui.smallButton("-")) {
                float[] copy = new float[list.length - 1];
                System.arraycopy(list, 0, copy, 0, i);
                System.arraycopy(list, i + 1, copy, i, list.length - i - 1);
                result = TypedFieldEditor.floatsJson(copy);
            }
            ImGui.popID();
        }
        if (ImGui.smallButton("+ value")) {
            float[] copy = java.util.Arrays.copyOf(list, list.length + 1);
            result = TypedFieldEditor.floatsJson(copy);
        }
        return result;
    }

    private static String unknown(TypedFieldEditor.Row row) {
        ImGui.textWrapped(row.valueJson());
        return null;
    }
}
