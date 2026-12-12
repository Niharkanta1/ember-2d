package dev.ember2d.editor.levelgen;

import dev.ember2d.editor.io.JsonLayout;
import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.ui.Theme;
import dev.ember2d.kit.procgen.ParamInfo;
import dev.ember2d.kit.procgen.StepInfo;
import imgui.ImGui;
import imgui.type.ImBoolean;
import imgui.type.ImString;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Level Graph tab's node form (F-075): one widget per {@link ParamInfo} of the node's step, a link button per
 * field that sets a {@code {"$": "<param>"}} reference to a declared graph parameter, and raw JSON fields for what
 * the step's info does not describe (kept as they are). Values are written on Enter or when a field loses focus, one
 * undo step each.
 */
final class NodeForm {

    private final Map<String, ImString> inputs = new HashMap<>();
    private final Map<String, float[]> floats = new HashMap<>();
    private final Map<String, int[]> ints = new HashMap<>();
    private String inputsKey;
    private final ImString newField = new ImString(64);
    private final ImString newValue = new ImString(256);
    private String error;

    // ------------------------------------------------------------------ values (tested)

    /** The name of a {@code {"$": "<name>"}} reference, or null when the value is not one. */
    static String reference(JsonTree.Node v) {
        if (v == null || v.type != JsonTree.Type.OBJECT || v.fields.size() != 1) {
            return null;
        }
        JsonTree.Node r = v.get("$");
        return r != null && r.type == JsonTree.Type.STRING ? r.text : null;
    }

    static JsonTree.Node referenceTo(String param) {
        JsonTree.Node r = JsonTree.Node.object();
        r.put("$", JsonTree.Node.string(param));
        return r;
    }

    /**
     * The JSON value a field's text gives for its type, or null for blank text (the field is removed: the step's
     * default).
     *
     * @throws IllegalArgumentException when the text is not a value of the type (the message says what is wanted)
     */
    static JsonTree.Node value(ParamInfo.Type type, String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String t = text.trim();
        switch (type) {
            case INT -> {
                try {
                    return JsonTree.Node.number(Long.parseLong(t));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("a whole number (was " + t + ")");
                }
            }
            case FLOAT -> {
                float f;
                try {
                    f = Float.parseFloat(t);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("a number (was " + t + ")");
                }
                if (Float.isNaN(f) || Float.isInfinite(f)) {
                    throw new IllegalArgumentException("a finite number (was " + t + ")");
                }
                return JsonTree.Node.number(RoomSetDocument.format(f));
            }
            case BOOL -> {
                if (!t.equals("true") && !t.equals("false")) {
                    throw new IllegalArgumentException("true or false (was " + t + ")");
                }
                return JsonTree.Node.bool(Boolean.parseBoolean(t));
            }
            case KIND_LIST -> {
                JsonTree.Node arr = JsonTree.Node.array();
                for (String s : t.split(",")) {
                    if (!s.isBlank()) {
                        arr.items.add(JsonTree.Node.string(s.trim()));
                    }
                }
                return arr;
            }
            case LIST, OBJECT -> {
                JsonTree.Node n;
                try {
                    n = JsonTree.parse(t, "field");
                } catch (IOException e) {
                    throw new IllegalArgumentException("JSON " + (type == ParamInfo.Type.LIST ? "list" : "object")
                            + ": " + e.getMessage());
                }
                if (type == ParamInfo.Type.LIST && n.type != JsonTree.Type.ARRAY
                        || type == ParamInfo.Type.OBJECT && n.type != JsonTree.Type.OBJECT) {
                    throw new IllegalArgumentException("a JSON " + (type == ParamInfo.Type.LIST ? "list [...]"
                            : "object {...}"));
                }
                return n;
            }
            default -> {
                return JsonTree.Node.string(t);
            }
        }
    }

    /** Any JSON value from text (raw fields): JSON when it parses, else the text as a string. */
    static JsonTree.Node raw(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return JsonTree.parse(text.trim(), "field");
        } catch (IOException e) {
            return JsonTree.Node.string(text.trim());
        }
    }

    /** A value as a form shows it: strings bare, kind lists as "a, b", the rest as one-line JSON. */
    static String text(ParamInfo.Type type, JsonTree.Node v) {
        if (v == null) {
            return "";
        }
        if (v.type == JsonTree.Type.STRING || v.type == JsonTree.Type.NUMBER || v.type == JsonTree.Type.BOOLEAN) {
            return v.text;
        }
        if (type == ParamInfo.Type.KIND_LIST && v.type == JsonTree.Type.ARRAY) {
            boolean plain = true;
            List<String> parts = new ArrayList<>();
            for (JsonTree.Node i : v.items) {
                plain &= i.type == JsonTree.Type.STRING;
                parts.add(i.text);
            }
            if (plain) {
                return String.join(", ", parts);
            }
        }
        return oneLine(v);
    }

    static String oneLine(JsonTree.Node v) {
        return JsonLayout.DEFAULT.write(v).replaceAll("\\s*\\n\\s*", " ").trim();
    }

    /** Whether a declared parameter's type can stand for a field of this type. */
    static boolean compatible(ParamInfo.Type field, String paramType) {
        String p = paramType == null ? "" : paramType.toLowerCase(Locale.ROOT);
        return switch (field) {
            case INT -> p.equals("int");
            case FLOAT -> p.equals("float") || p.equals("int");
            case BOOL -> p.equals("bool");
            case LIST, OBJECT, KIND_LIST -> false;
            default -> p.equals("string");
        };
    }

    // ------------------------------------------------------------------ drawing

    /**
     * Draws the form of one node.
     *
     * @param info the step's description, or null (raw fields only)
     */
    void draw(GraphDocument doc, String nodeId, StepInfo info, boolean gameStep) {
        GraphDocument.Node node = doc.node(nodeId);
        if (node == null) {
            ImGui.textDisabled("Select a node.");
            return;
        }
        String key = nodeId + "@" + doc.version();
        if (!key.equals(inputsKey)) {
            inputs.clear();
            floats.clear();
            ints.clear();
            inputsKey = key;
        }
        ImGui.text(node.type());
        if (info != null && !info.help().isEmpty()) {
            ImGui.sameLine();
            ImGui.textDisabled(info.category() + ": " + info.help());
        } else if (gameStep) {
            ImGui.sameLine();
            ImGui.textDisabled("a game's own step (no description: fields as JSON)");
        }
        ImString id = input("#id", node.id());
        ImGui.setNextItemWidth(160);
        ImGui.inputText("ID", id);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            apply(() -> doc.renameNode(node.id(), id.get().trim()));
        }
        ImString label = input("#label", node.label().equals(node.id()) ? "" : node.label());
        ImGui.setNextItemWidth(160);
        ImGui.inputTextWithHint("Label", node.id(), label);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            apply(() -> doc.setLabel(node.id(), label.get()));
        }
        ImBoolean bypass = new ImBoolean(!node.enabled());
        if (ImGui.checkbox("Bypass", bypass)) {
            apply(() -> doc.setEnabled(node.id(), !bypass.get()));
        }
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip("The first input passes through unchanged (a source gives an empty level).");
        }
        if (!node.inputs().isEmpty()) {
            ImGui.textDisabled("Inputs: " + node.inputs());
        }
        if (error != null) {
            Theme.errorWrapped(error);
        }
        ImGui.separator();

        Map<String, JsonTree.Node> fields = doc.params(node.id());
        List<GraphDocument.Param> declared = doc.params();
        List<String> kinds = doc.kinds();
        if (info != null) {
            for (ParamInfo p : info.params()) {
                drawField(doc, node.id(), p, fields.get(p.name()), declared, kinds);
            }
        }
        // fields the info does not describe (or every field, without info)
        boolean header = false;
        for (Map.Entry<String, JsonTree.Node> f : fields.entrySet()) {
            if (info != null && info.param(f.getKey()) != null) {
                continue;
            }
            if (!header) {
                ImGui.separator();
                ImGui.textDisabled(info == null ? "Fields" : info.freeFields() ? "Other fields" : "Other fields "
                        + "(not read by the step)");
                header = true;
            }
            drawRaw(doc, node.id(), f.getKey(), f.getValue());
        }
        if (info == null || info.freeFields()) {
            ImGui.setNextItemWidth(90);
            ImGui.inputTextWithHint("##newField", "field", newField);
            ImGui.sameLine();
            ImGui.setNextItemWidth(140);
            ImGui.inputTextWithHint("##newValue", "value", newValue);
            ImGui.sameLine();
            ImGui.beginDisabled(newField.get().isBlank());
            if (ImGui.smallButton("+ field")) {
                String name = newField.get().trim();
                String v = newValue.get();
                apply(() -> doc.setParam(node.id(), name, raw(v.isBlank() ? "\"\"" : v)));
                newField.set("");
                newValue.set("");
            }
            ImGui.endDisabled();
        }
    }

    private void drawField(GraphDocument doc, String nodeId, ParamInfo p, JsonTree.Node value,
            List<GraphDocument.Param> declared, List<String> kinds) {
        ImGui.pushID(p.name());
        String ref = reference(value);
        String hint = p.defaultValue() == null ? "" : p.defaultValue();
        float w = 170f;
        if (ref != null) {
            ImGui.setNextItemWidth(w);
            ImGui.textColored(0.95f, 0.75f, 0.35f, 1f, "$ " + ref);
            ImGui.sameLine();
            if (ImGui.smallButton("unlink")) {
                apply(() -> doc.setParam(nodeId, p.name(), null));
            }
        } else {
            switch (p.type()) {
                case BOOL -> {
                    boolean def = "true".equals(p.defaultValue());
                    boolean cur = value != null && value.type == JsonTree.Type.BOOLEAN ? Boolean.parseBoolean(
                            value.text) : def;
                    ImBoolean b = new ImBoolean(cur);
                    if (ImGui.checkbox("##v", b)) {
                        apply(() -> doc.setParam(nodeId, p.name(), b.get() == def && value == null ? null
                                : JsonTree.Node.bool(b.get())));
                    }
                }
                case KIND -> {
                    String cur = value == null ? null : value.text;
                    ImGui.setNextItemWidth(w);
                    if (ImGui.beginCombo("##v", cur == null ? "(" + hint + ")" : cur)) {
                        if (ImGui.selectable("(default" + (hint.isEmpty() ? "" : ": " + hint) + ")", cur == null)) {
                            apply(() -> doc.setParam(nodeId, p.name(), null));
                        }
                        for (String k : kinds) {
                            if (ImGui.selectable(k, k.equals(cur))) {
                                apply(() -> doc.setParam(nodeId, p.name(), JsonTree.Node.string(k)));
                            }
                        }
                        ImGui.endCombo();
                    }
                }
                case FLOAT -> {
                    if (p.min() != null && p.max() != null && (value == null || value.type
                            == JsonTree.Type.NUMBER)) {
                        float[] f = floats.computeIfAbsent(p.name(), k -> new float[] {value != null
                                ? Float.parseFloat(value.text) : p.defaultValue() == null ? p.min()
                                : Float.parseFloat(p.defaultValue())});
                        ImGui.setNextItemWidth(w);
                        ImGui.sliderFloat("##v", f, p.min(), p.max(), value == null ? "(%.3f)" : "%.3f");
                        if (ImGui.isItemDeactivatedAfterEdit()) {
                            apply(() -> doc.setParam(nodeId, p.name(), value(ParamInfo.Type.FLOAT,
                                    Float.toString(f[0]))));
                        }
                    } else {
                        textField(doc, nodeId, p, value, hint, w);
                    }
                }
                case INT -> {
                    if (p.min() != null && p.max() != null && p.max() - p.min() <= 1000 && (value == null
                            || value.type == JsonTree.Type.NUMBER)) {
                        int[] v = ints.computeIfAbsent(p.name(), k -> new int[] {value != null
                                ? (int) Double.parseDouble(value.text) : p.defaultValue() == null
                                ? (int) (float) p.min() : Integer.parseInt(p.defaultValue())});
                        ImGui.setNextItemWidth(w);
                        ImGui.sliderInt("##v", v, (int) (float) p.min(), (int) (float) p.max(), value == null
                                ? "(%d)" : "%d");
                        if (ImGui.isItemDeactivatedAfterEdit()) {
                            apply(() -> doc.setParam(nodeId, p.name(), JsonTree.Node.number(v[0])));
                        }
                    } else {
                        textField(doc, nodeId, p, value, hint, w);
                    }
                }
                default -> textField(doc, nodeId, p, value, hint, w);
            }
        }
        ImGui.sameLine();
        List<GraphDocument.Param> fit = new ArrayList<>();
        for (GraphDocument.Param d : declared) {
            if (d.name() != null && compatible(p.type(), d.type())) {
                fit.add(d);
            }
        }
        ImGui.beginDisabled(fit.isEmpty());
        if (ImGui.smallButton("$")) {
            ImGui.openPopup("link");
        }
        ImGui.endDisabled();
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip(fit.isEmpty() ? "Declare a graph parameter of a fitting type to link this field"
                    : "Link to a graph parameter");
        }
        if (ImGui.beginPopup("link")) {
            for (GraphDocument.Param d : fit) {
                if (ImGui.selectable(d.name() + " (" + d.type() + ", default " + d.defaultValue() + ")")) {
                    apply(() -> doc.setParam(nodeId, p.name(), referenceTo(d.name())));
                }
            }
            ImGui.endPopup();
        }
        ImGui.sameLine();
        ImGui.text(p.name());
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip(p.help() + (p.defaultValue() == null ? "" : "\ndefault: " + p.defaultValue())
                    + (p.min() == null ? "" : "\nrange: " + fmt(p.min()) + " to " + fmt(p.max())));
        }
        ImGui.popID();
    }

    private void textField(GraphDocument doc, String nodeId, ParamInfo p, JsonTree.Node value, String hint,
            float w) {
        ImString s = input(p.name(), text(p.type(), value));
        ImGui.setNextItemWidth(w);
        ImGui.inputTextWithHint("##v", hint, s);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            String t = s.get();
            apply(() -> doc.setParam(nodeId, p.name(), value(p.type(), t)));
        }
    }

    private void drawRaw(GraphDocument doc, String nodeId, String field, JsonTree.Node value) {
        ImGui.pushID("raw:" + field);
        ImString s = input("raw:" + field, text(ParamInfo.Type.OBJECT, value));
        ImGui.setNextItemWidth(170f);
        ImGui.inputText("##v", s);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            String t = s.get();
            apply(() -> doc.setParam(nodeId, field, raw(t)));
        }
        ImGui.sameLine();
        if (ImGui.smallButton("x")) {
            apply(() -> doc.setParam(nodeId, field, null));
        }
        ImGui.sameLine();
        ImGui.text(field);
        ImGui.popID();
    }

    private ImString input(String key, String value) {
        return inputs.computeIfAbsent(key, k -> {
            ImString s = new ImString(1024);
            s.set(value == null ? "" : value);
            return s;
        });
    }

    private void apply(Runnable edit) {
        try {
            edit.run();
            error = null;
        } catch (IllegalArgumentException e) {
            error = e.getMessage();
        }
    }

    /** The last refused value's reason, or null. */
    String error() {
        return error;
    }

    private static String fmt(Float f) {
        return f == null ? "" : RoomSetDocument.format(f);
    }
}
