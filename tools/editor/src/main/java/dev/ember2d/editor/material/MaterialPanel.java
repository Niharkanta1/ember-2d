package dev.ember2d.editor.material;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.Log;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.editor.ui.Fonts;
import dev.ember2d.editor.ui.Icons;
import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.flag.ImGuiColorEditFlags;
import imgui.flag.ImGuiFocusedFlags;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A Material tab (F-059): one {@code *.material.json}, or a built-in material. Shader and texture pickers, a typed
 * widget per uniform, the shader's uniforms that the file does not set, a live preview through the runtime's material
 * library, the shader source with its compile errors, and undo, redo and save as the other tabs. The material and
 * shader files are polled every half second; a change recompiles the preview.
 */
public final class MaterialPanel implements Disposable {

    /** What the tab needs from the editor. */
    public interface Host {
        /** The game's assets folder, or null when no game is open (built-in materials only). */
        Path assetsDir();

        /** The material's manifest ID ({@code material.<name>}). */
        String materialIdFor(Path file);

        /** The file of an asset ID, or null when the manifest does not list it. */
        Path fileFor(String assetId);

        /** The game's asset IDs of a manifest type ({@code shader}, {@code texture}, {@code map}), sorted. */
        List<String> idsOfType(String type);

        /** The configured external editor command, or null for the system default. */
        String externalShaderEditor();

        /** The file was saved (the Scene View and references read it again). */
        void saved(Path file);

        /** Starts File › New › Material with the built-in's copy as the template. */
        void copyAsNew(String builtInId);

        /** The game's pixels per world unit (the preview's world units match the game's). */
        default float pixelsPerUnit() {
            return 16f;
        }
    }

    private static final Log LOG = Log.get("editor.material");
    static final float POLL_SECONDS = 0.5f;
    public static final String ANDROID_NOTE = "Compiled with the desktop GL driver; Android GLES can be stricter "
            + "(use precision mediump float; under #ifdef GL_ES).";

    private final Path file;          // null for a built-in
    private final String builtInId;   // null for a game material
    private final String demoReason;
    private final MaterialPreview preview;
    private MaterialHistory history;
    private String loadError;
    private String materialId;
    private String status;
    private boolean focused;

    private PreviewSubject subject = new PreviewSubject.TestCard();
    private final ImString regionInput = new ImString(256);
    private final ImString layerInput = new ImString(128);
    private String subjectMap;
    private final Map<String, Boolean> asColor = new HashMap<>();
    private boolean showVertex;

    private float pollTimer;
    private final Map<Path, Long> stamps = new HashMap<>();
    private String fragmentSource;
    private String vertexSource;
    private Map<String, String> declared = Map.of();

    private MaterialPanel(Path file, String builtInId, String demoReason, Path assetsDir) {
        this.file = file;
        this.builtInId = builtInId;
        this.demoReason = demoReason;
        this.preview = new MaterialPreview(assetsDir);
    }

    /**
     * Opens a game material. {@code demoReason} (a built-in demo) lets values move but never saves; a file that does
     * not read opens read-only with the reason.
     */
    public static MaterialPanel open(Path file, String demoReason, Path assetsDir) {
        MaterialPanel panel = new MaterialPanel(file.toAbsolutePath().normalize(), null, demoReason, assetsDir);
        panel.load();
        return panel;
    }

    /** Opens a built-in material: its values can be moved to see them, never saved. */
    public static MaterialPanel builtIn(String id, Path assetsDir) {
        if (!MaterialTemplates.isBuiltIn(id)) {
            throw new IllegalArgumentException("Not a built-in material: " + id);
        }
        MaterialPanel panel = new MaterialPanel(null, id, null, assetsDir);
        MaterialDocument doc = MaterialDocument.create(id);
        for (Map.Entry<String, Uniform> e : MaterialTemplates.builtInUniforms(id).entrySet()) {
            doc = doc.withUniform(e.getKey(), e.getValue());
        }
        panel.history = new MaterialHistory(doc);
        panel.materialId = id;
        MaterialTemplates.Template t = MaterialTemplates.forBuiltIn(id);
        panel.fragmentSource = t == null ? null : t.source();
        panel.declared = ShaderUniforms.parse(panel.fragmentSource);
        panel.preview.setFiles(null, t == null ? id : t.resource());
        return panel;
    }

    private void load() {
        try {
            MaterialDocument doc = MaterialDocument.load(file);
            if (history == null) {
                history = new MaterialHistory(doc);
            } else {
                history.reset(doc);
            }
            loadError = null;
        } catch (IOException | RuntimeException e) {
            loadError = e.getMessage();
            history = null;
        }
    }

    // ---- state ----

    /** The file, or null for a built-in material. */
    public Path file() {
        return file;
    }

    /** The built-in material's ID, or null. */
    public String builtInId() {
        return builtInId;
    }

    /** The tab's key: the file, or the built-in ID. */
    public String key() {
        return file == null ? builtInId : file.toString();
    }

    public String title() {
        return file == null ? builtInId : file.getFileName().toString();
    }

    /** Whether there are edits that can be saved (never for a built-in or a built-in demo). */
    public boolean dirty() {
        return file != null && demoReason == null && edited();
    }

    /** Whether the values differ from the file, saved or not. */
    public boolean edited() {
        return history != null && history.dirty();
    }

    public String saveBlockedReason() {
        return builtInId != null ? "Built-in material: values can be moved to see them but are never saved."
                : demoReason;
    }

    public boolean readOnly() {
        return loadError != null;
    }

    public boolean focused() {
        return focused;
    }

    /** The document being edited, or null when the file cannot be read. */
    public MaterialDocument document() {
        return history == null ? null : history.current();
    }

    public MaterialPreview preview() {
        return preview;
    }

    public boolean canUndo() {
        return history != null && history.canUndo();
    }

    public boolean canRedo() {
        return history != null && history.canRedo();
    }

    public String undoLabel() {
        return history == null ? null : history.undoLabel();
    }

    public String redoLabel() {
        return history == null ? null : history.redoLabel();
    }

    public void undo() {
        if (history != null) {
            history.undo();
        }
    }

    public void redo() {
        if (history != null) {
            history.redo();
        }
    }

    /** Records an edit (tests and the editor's actions). */
    void record(MaterialDocument after, String label) {
        if (history != null) {
            history.record(after, label);
        }
    }

    /** Problems for the Problems panel while the tab is open. */
    public List<String> problems() {
        String name = title();
        List<String> out = new ArrayList<>();
        if (loadError != null) {
            out.add("Material " + name + ": " + loadError);
            return out;
        }
        if (builtInId == null && document().fragment() == null) {
            out.add("Material " + name + ": no \"fragment\" shader; the game refuses it");
        }
        for (ShaderError e : preview.errors()) {
            out.add("Material " + name + ": " + e);
        }
        return out;
    }

    /** Saves the file; returns null on success, otherwise the problem. */
    public String save(Host host) {
        if (readOnly() || file == null) {
            return "The material is read-only";
        }
        if (demoReason != null) {
            return demoReason;
        }
        try {
            history.current().save(file);
            history.markSaved();
            stamps.put(file, modified(file));
            status = "Saved " + file.getFileName();
            LOG.info("Saved material " + file);
            preview.reload();
            if (host != null) {
                host.saved(file);
            }
            return null;
        } catch (IOException | RuntimeException e) {
            status = "Not saved: " + e.getMessage();
            LOG.warn("Material " + file + ": " + status, e);
            return status;
        }
    }

    /** Ctrl+S and the Save button. */
    public void requestSave(Host host) {
        if (dirty()) {
            save(host);
        }
    }

    // ---- file watching ----

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException | RuntimeException e) {
            return -1L;
        }
    }

    /** Checks the material and shader files; returns true when one changed. */
    boolean poll(Host host, float delta) {
        pollTimer += delta;
        if (pollTimer < POLL_SECONDS && !stamps.isEmpty()) {
            return false;
        }
        pollTimer = 0f;
        if (file == null || host == null) {
            return false;
        }
        boolean changed = false;
        long m = modified(file);
        Long before = stamps.put(file, m);
        if (before != null && before != m) {
            changed = true;
            if (!dirty()) {
                load();   // changed outside with no unsaved edits: read it again
            }
        }
        MaterialDocument doc = document();
        Path fragmentFile = doc == null || doc.fragment() == null ? null : host.fileFor(doc.fragment());
        Path vertexFile = doc == null || doc.vertex() == null ? null : host.fileFor(doc.vertex());
        changed |= readSource(fragmentFile, true);
        changed |= readSource(vertexFile, false);
        if (changed) {
            preview.setFiles(vertexFile == null ? null : vertexFile.getFileName().toString(),
                    fragmentFile == null ? (doc == null ? null : doc.fragment())
                            : fragmentFile.getFileName().toString());
            preview.reload();
        }
        return changed;
    }

    private boolean readSource(Path p, boolean fragment) {
        String text = null;
        if (p == null) {
            if ((fragment ? fragmentSource : vertexSource) == null) {
                return false;
            }
        } else {
            long m = modified(p);
            Long before = stamps.put(p, m);
            if (before != null && before == m) {
                return false;
            }
            try {
                text = Files.readString(p, StandardCharsets.UTF_8);
            } catch (IOException | RuntimeException e) {
                text = null;
            }
        }
        if (fragment) {
            fragmentSource = text;
        } else {
            vertexSource = text;
        }
        Map<String, String> all = new LinkedHashMap<>(ShaderUniforms.parse(fragmentSource));
        all.putAll(ShaderUniforms.parse(vertexSource));
        declared = all;
        return true;
    }

    // ---- drawing ----

    /** Draws the tab into the current window. */
    public void draw(Host host) {
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        float delta = ImGui.getIO().getDeltaTime();
        if (file != null && materialId == null && host != null) {
            materialId = host.materialIdFor(file);
        }
        poll(host, delta);
        if (loadError != null) {
            Theme.errorWrapped("This material cannot be read, so it is shown read-only: " + loadError);
            return;
        }
        drawHeader(host);
        float half = Math.max(260f, ImGui.getContentRegionAvailX() * 0.45f);
        if (ImGui.beginChild("##materialLeft", half, 0f, true)) {
            drawShaders(host);
            drawUniforms();
            drawDeclared(host);
            drawTextures(host);
            drawErrors(host);
        }
        ImGui.endChild();
        ImGui.sameLine();
        if (ImGui.beginChild("##materialRight", 0f, 0f, false)) {
            drawPreview(host, delta);
            drawSource();
        }
        ImGui.endChild();
    }

    private void drawHeader(Host host) {
        ImGui.beginDisabled(!dirty());
        if (ImGui.button(Icons.label(Icons.SAVE, "Save"))) {
            save(host);
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(!canUndo());
        if (ImGui.button(Icons.label(Icons.UNDO, "Undo"))) {
            undo();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(!canRedo());
        if (ImGui.button(Icons.label(Icons.REDO, "Redo"))) {
            redo();
        }
        ImGui.endDisabled();
        if (builtInId != null) {
            ImGui.sameLine();
            boolean copyable = MaterialTemplates.forBuiltIn(builtInId) != null && host != null
                    && host.assetsDir() != null;
            ImGui.beginDisabled(!copyable);
            if (ImGui.button(Icons.label(Icons.ADD, "Copy as New Material..."))) {
                host.copyAsNew(builtInId);
            }
            ImGui.endDisabled();
        }
        Path fragmentFile = fragmentFile(host);
        if (fragmentFile != null) {
            ImGui.sameLine();
            if (ImGui.button(Icons.label(Icons.FILE_TEXT, "Open in External Editor"))) {
                status = ExternalEditor.open(host.externalShaderEditor(), fragmentFile, 1);
            }
        }
        String blocked = saveBlockedReason();
        if (blocked != null) {
            Theme.warningWrapped(blocked);
        }
        if (materialId != null) {
            ImGui.textDisabled(materialId);
        }
        if (status != null) {
            ImGui.sameLine();
            ImGui.textDisabled(status);
        }
    }

    private Path fragmentFile(Host host) {
        MaterialDocument doc = document();
        return host == null || doc == null || doc.fragment() == null || builtInId != null ? null
                : host.fileFor(doc.fragment());
    }

    private void drawShaders(Host host) {
        if (builtInId != null) {
            ImGui.text("Built-in material " + builtInId);
            if (MaterialTemplates.forBuiltIn(builtInId) == null) {
                ImGui.textWrapped("material.wind sways sprites on the CPU and has no shader; the preview shows the "
                        + "subject unchanged.");
            }
            ImGui.separator();
            return;
        }
        MaterialDocument doc = document();
        List<String> shaders = host == null ? List.of() : host.idsOfType("shader");
        String fragment = picker("Fragment", doc.fragment(), shaders, null);
        if (fragment != null && !fragment.equals(doc.fragment())) {
            history.record(doc.withFragment(fragment), "Fragment shader");
        }
        if (doc.fragment() == null) {
            Theme.error("Choose a fragment shader: the game refuses a material without one.");
        } else if (host != null && !shaders.contains(doc.fragment())) {
            Theme.error(doc.fragment() + " is not a shader asset of the game.");
        }
        String vertex = picker("Vertex", doc.vertex() == null ? MaterialPreview.BUILT_IN_VERTEX : doc.vertex(),
                shaders, MaterialPreview.BUILT_IN_VERTEX);
        if (vertex != null) {
            String id = vertex.equals(MaterialPreview.BUILT_IN_VERTEX) ? null : vertex;
            if (!Objects.equals(id, doc.vertex())) {
                history.record(doc.withVertex(id), "Vertex shader");
            }
        }
        if (!sameFiles(history.current(), history.saved())) {
            ImGui.textDisabled("Shader and texture changes show in the preview after saving.");
        }
        ImGui.separator();
    }

    private static boolean sameFiles(MaterialDocument a, MaterialDocument b) {
        return Objects.equals(a.fragment(), b.fragment()) && Objects.equals(a.vertex(), b.vertex())
                && a.textures().equals(b.textures());
    }

    /** A combo; returns the chosen value, or null when nothing was chosen this frame. */
    private static String picker(String label, String current, List<String> options, String first) {
        String chosen = null;
        float labelWidth = label.startsWith("##") ? 0f : ImGui.calcTextSize(label).x + 12f;
        ImGui.setNextItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - labelWidth));
        if (ImGui.beginCombo(label, current == null ? "(none)" : current)) {
            if (first != null && ImGui.selectable(first, first.equals(current))) {
                chosen = first;
            }
            for (String option : options) {
                if (ImGui.selectable(option, option.equals(current))) {
                    chosen = option;
                }
            }
            ImGui.endCombo();
        }
        return chosen;
    }

    private void drawUniforms() {
        MaterialDocument doc = document();
        ImGui.text("Uniforms");
        if (doc.uniforms().isEmpty()) {
            ImGui.textDisabled("None set in the file.");
        }
        float labelWidth = 0f;
        for (String name : doc.uniforms().keySet()) {
            labelWidth = Math.max(labelWidth, ImGui.calcTextSize(name).x);
        }
        String remove = null;
        for (Map.Entry<String, Uniform> e : doc.uniforms().entrySet()) {
            String name = e.getKey();
            Uniform u = e.getValue();
            ImGui.pushID(name);
            ImGui.alignTextToFramePadding();
            ImGui.text(name);
            ImGui.sameLine(labelWidth + 16f);
            ImGui.setNextItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - ImGui.getFrameHeight() * 1.5f));
            boolean color = showsAsColor(name, u);
            float[] v = u.values();
            boolean changed;
            if (color && v.length == 4) {
                changed = ImGui.colorEdit4("##v", v, ImGuiColorEditFlags.AlphaBar);
            } else if (color && v.length == 3) {
                changed = ImGui.colorEdit3("##v", v);
            } else {
                changed = switch (v.length) {
                    case 1 -> ImGui.dragFloat("##v", v, 0.01f);
                    case 2 -> ImGui.dragFloat2("##v", v, 0.01f);
                    case 3 -> ImGui.dragFloat3("##v", v, 0.01f);
                    default -> ImGui.dragFloat4("##v", v, 0.01f);
                };
            }
            if (changed) {
                history.change(history.current().withUniform(name, u.with(v)));
            }
            if (ImGui.isItemDeactivatedAfterEdit()) {
                history.commit(name);
            }
            ImGui.sameLine();
            if (ImGui.button("...")) {
                ImGui.openPopup("##row");
            }
            if (ImGui.beginPopup("##row")) {
                if (ImGui.menuItem(color ? "Show as numbers" : "Show as colour", "", false, v.length >= 3)) {
                    asColor.put(name, !color);
                }
                if (ImGui.menuItem("Remove", "", false, builtInId == null)) {
                    remove = name;
                }
                ImGui.endPopup();
            }
            ImGui.popID();
        }
        if (remove != null) {
            history.record(history.current().withoutUniform(remove), "Remove " + remove);
        }
    }

    /** The widget choice: the row's toggle, else the value and the declaration (decision 3A). */
    boolean showsAsColor(String name, Uniform u) {
        Boolean chosen = asColor.get(name);
        if (chosen != null) {
            return chosen && u.values().length >= 3;
        }
        return UniformKind.showsAsColor(name, u, declared.get(name));
    }

    /** Switches a row between the colour picker and numbers (only the widget; the file is unchanged). */
    void setShowAsColor(String name, boolean color) {
        asColor.put(name, color);
    }

    /** The shader's uniforms and samplers that the file does not set. */
    List<String> declaredNotInFile() {
        MaterialDocument doc = document();
        List<String> out = new ArrayList<>();
        if (doc == null) {
            return out;
        }
        for (Map.Entry<String, String> e : declared.entrySet()) {
            String name = e.getKey();
            boolean missing = e.getValue().startsWith("sampler") ? !doc.textures().containsKey(name)
                    : !doc.uniforms().containsKey(name) && UniformKind.forGlsl(e.getValue()) != null;
            if (missing) {
                out.add(name);
            }
        }
        return out;
    }

    private void drawDeclared(Host host) {
        List<String> missing = builtInId == null ? declaredNotInFile() : List.of();
        if (missing.isEmpty()) {
            return;
        }
        ImGui.spacing();
        ImGui.textDisabled("In the shader but not in the file");
        List<String> textures = host == null ? List.of() : host.idsOfType("texture");
        for (String name : missing) {
            String type = declared.get(name);
            ImGui.pushID(name);
            ImGui.bulletText(name + " (" + type + ")");
            ImGui.sameLine();
            boolean sampler = type.startsWith("sampler");
            ImGui.beginDisabled(sampler && textures.isEmpty());
            if (ImGui.smallButton("Add")) {
                MaterialDocument doc = history.current();
                if (sampler) {
                    history.record(doc.withTexture(name, textures.get(0)), "Add " + name);
                } else {
                    history.record(doc.withUniform(name, newValue(name, type)), "Add " + name);
                }
            }
            ImGui.endDisabled();
            ImGui.popID();
        }
    }

    /** The value a new uniform gets: white for a colour-named vec4, else zeros. */
    static Uniform newValue(String name, String glslType) {
        UniformKind kind = UniformKind.forGlsl(glslType);
        if (UniformKind.showsAsColor(name, Uniform.of(1f, 1f, 1f, 1f), glslType)) {
            return Uniform.of(1f, 1f, 1f, 1f);
        }
        return Uniform.of(new float[kind.size()]);
    }

    private void drawTextures(Host host) {
        MaterialDocument doc = document();
        if (builtInId != null || doc.textures().isEmpty()) {
            return;
        }
        ImGui.spacing();
        ImGui.text("Textures");
        List<String> textures = host == null ? List.of() : host.idsOfType("texture");
        String remove = null;
        for (Map.Entry<String, String> e : doc.textures().entrySet()) {
            ImGui.pushID(e.getKey());
            ImGui.alignTextToFramePadding();
            ImGui.text(e.getKey());
            ImGui.sameLine();
            ImGui.setNextItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - 80f));
            String chosen = picker("##tex", e.getValue(), textures, null);
            if (chosen != null && !chosen.equals(e.getValue())) {
                history.record(history.current().withTexture(e.getKey(), chosen), e.getKey());
            }
            ImGui.sameLine();
            if (ImGui.smallButton("Remove")) {
                remove = e.getKey();
            }
            if (host != null && !textures.contains(e.getValue())) {
                Theme.error(e.getValue() + " is not a texture of the game; the game draws a placeholder.");
            }
            ImGui.popID();
        }
        if (remove != null) {
            history.record(history.current().withTexture(remove, null), "Remove " + remove);
        }
    }

    private void drawErrors(Host host) {
        List<ShaderError> errors = preview.errors();
        if (errors.isEmpty()) {
            return;
        }
        ImGui.spacing();
        Theme.error(Icons.label(Icons.ERROR, "The shader does not compile"));
        for (int i = 0; i < errors.size(); i++) {
            ShaderError e = errors.get(i);
            ImGui.pushID(i);
            Theme.errorWrapped(e.toString());
            Path target = sourceFile(host, e.file());
            if (target != null && ImGui.smallButton("Open at line " + Math.max(1, e.line()))) {
                status = ExternalEditor.open(host.externalShaderEditor(), target, e.line());
            }
            ImGui.popID();
        }
        ImGui.textDisabled(ANDROID_NOTE);
    }

    private Path sourceFile(Host host, String fileName) {
        MaterialDocument doc = document();
        if (host == null || doc == null || builtInId != null) {
            return null;
        }
        for (String id : new String[] {doc.fragment(), doc.vertex()}) {
            Path p = id == null ? null : host.fileFor(id);
            if (p != null && p.getFileName().toString().equals(fileName)) {
                return p;
            }
        }
        return null;
    }

    private void drawPreview(Host host, float delta) {
        drawSubject(host);
        if (ImGui.button(preview.playing() ? Icons.label(Icons.PAUSE, "Pause") : Icons.label(Icons.PLAY, "Play"))) {
            preview.setPlaying(!preview.playing());
        }
        ImGui.sameLine();
        float[] t = {preview.time()};
        ImGui.setNextItemWidth(160f);
        if (ImGui.sliderFloat("u_time", t, 0f, Math.max(10f, preview.time()), "%.2f s")) {
            preview.setTime(t[0]);
            preview.setPlaying(false);
        }
        ImGui.sameLine();
        float[] zoom = {preview.zoom()};
        ImGui.setNextItemWidth(100f);
        if (ImGui.sliderFloat("Zoom", zoom, 0.25f, 8f, "%.2fx")) {
            preview.setZoom(zoom[0]);
        }
        ImGui.sameLine();
        Color bg = preview.background();
        float[] rgb = {bg.r, bg.g, bg.b};
        if (ImGui.colorEdit3("Background", rgb, ImGuiColorEditFlags.NoInputs)) {
            bg.set(rgb[0], rgb[1], rgb[2], 1f);
        }
        if (preview.usingLastGood()) {
            Theme.warning("Using the last good shader");
        }
        if (preview.problem() != null) {
            Theme.warningWrapped(preview.problem());
        }
        MaterialDocument doc = document();
        if (host != null) {
            preview.setPixelsPerUnit(host.pixelsPerUnit());
        }
        preview.show(materialId, doc == null ? null : doc.toParams(), subject);
        if (MaterialLibrary.WATER.equals(materialId)) {
            ImGui.textDisabled("No reflection in the preview: u_reflectivity needs a WaterReflection in the game.");
        }
        float w = Math.max(64f, ImGui.getContentRegionAvailX());
        float h = Math.max(160f, Math.min(w * 0.75f, ImGui.getContentRegionAvailY() * 0.6f));
        if (Gdx.gl == null) {
            ImGui.textDisabled("(No GL context: the preview is off.)");
            return;
        }
        Texture texture = preview.draw((int) w, (int) h, delta);
        ImGui.image(texture.getTextureObjectHandle(), w, h, 0f, 1f, 1f, 0f);
    }

    private void drawSubject(Host host) {
        String[] kinds = {"Test card", "Sprite or region", "Tile layer"};
        int kind = subject instanceof PreviewSubject.Region ? 1 : subject instanceof PreviewSubject.TileLayer ? 2 : 0;
        ImGui.setNextItemWidth(150f);
        if (ImGui.beginCombo("Subject", kinds[kind])) {
            for (int i = 0; i < kinds.length; i++) {
                if (ImGui.selectable(kinds[i], i == kind) && i != kind) {
                    subject = i == 0 ? new PreviewSubject.TestCard()
                            : i == 1 ? new PreviewSubject.Region(regionInput.get())
                            : new PreviewSubject.TileLayer(subjectMap == null ? "" : subjectMap, layerInput.get());
                }
            }
            ImGui.endCombo();
        }
        if (subject instanceof PreviewSubject.Region) {
            List<String> textures = host == null ? List.of() : host.idsOfType("texture");
            String chosen = picker("Texture", regionInput.get().isEmpty() ? null : regionInput.get(), textures, null);
            if (chosen != null) {
                regionInput.set(chosen);
                subject = new PreviewSubject.Region(chosen);
            }
            ImGui.setNextItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - 80f));
            if (ImGui.inputText("Region", regionInput)) {
                subject = new PreviewSubject.Region(regionInput.get());
            }
            ImGui.setItemTooltip("A texture ID, or atlas ID/region name");
        } else if (subject instanceof PreviewSubject.TileLayer) {
            List<String> maps = host == null ? List.of() : host.idsOfType("map");
            String chosen = picker("Map", subjectMap, maps, null);
            if (chosen != null) {
                subjectMap = chosen;
                subject = new PreviewSubject.TileLayer(chosen, layerInput.get());
            }
            ImGui.setNextItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - 80f));
            if (ImGui.inputText("Layer", layerInput)) {
                subject = new PreviewSubject.TileLayer(subjectMap == null ? "" : subjectMap, layerInput.get());
            }
        }
    }

    /** Sets the preview's subject (tests and the screenshot run). */
    void setSubject(PreviewSubject on) {
        subject = Objects.requireNonNull(on, "subject");
    }

    private void drawSource() {
        ImGui.spacing();
        if (vertexSource != null) {
            if (ImGui.radioButton("Fragment", !showVertex)) {
                showVertex = false;
            }
            ImGui.sameLine();
            if (ImGui.radioButton("Vertex", showVertex)) {
                showVertex = true;
            }
        } else {
            ImGui.text("Fragment shader source");
            showVertex = false;
        }
        String source = showVertex ? vertexSource : fragmentSource;
        if (ImGui.beginChild("##source", 0f, 0f, true)) {
            if (source == null) {
                ImGui.textDisabled(builtInId != null ? "No shader." : "The fragment shader file cannot be read.");
            } else {
                Set<Integer> bad = new HashSet<>();
                for (ShaderError e : preview.errors()) {
                    bad.add(e.line());
                }
                String[] lines = source.split("\\R", -1);
                Fonts.mono(() -> {
                    for (int i = 0; i < lines.length; i++) {
                        String text = String.format("%4d  %s", i + 1, lines[i]);
                        if (bad.contains(i + 1)) {
                            Theme.error(text);
                        } else {
                            ImGui.textUnformatted(text);
                        }
                    }
                });
            }
        }
        ImGui.endChild();
    }

    /** The shader source shown (tests). */
    String fragmentSource() {
        return fragmentSource;
    }

    @Override
    public void dispose() {
        preview.dispose();
    }

    @Override
    public String toString() {
        return "MaterialPanel[" + key() + "]";
    }
}
