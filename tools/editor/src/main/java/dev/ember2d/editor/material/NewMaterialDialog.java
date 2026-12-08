package dev.ember2d.editor.material;

import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code File › New Material…} and Copy as New Material (F-059): a template, a folder and a name; writes
 * {@code <folder>/<name>.material.json} and {@code <folder>/<name>.frag} under the game's assets.
 */
public final class NewMaterialDialog {

    /** What the dialog asks of the editor. */
    public interface Host {
        /** The files were written; the editor updates the manifest and opens the material. */
        void created(MaterialTemplates.Created created);
    }

    private static final String TITLE = "New Material";

    private final ImString name = new ImString("glow", 64);
    private final ImString folder = new ImString("materials", 128);
    private Path assetsDir;
    private MaterialTemplates.Template template = MaterialTemplates.BLANK;
    private boolean openRequested;
    private String problem;

    /** Opens the dialog for a game's assets, with a template chosen (null: Blank sprite shader). */
    public void open(Path gameAssetsDir, MaterialTemplates.Template preset) {
        assetsDir = gameAssetsDir;
        template = preset == null ? MaterialTemplates.BLANK : preset;
        if (preset != null && preset.key().matches("dissolve|scroll|water")) {
            name.set("my_" + preset.key());
        }
        problem = null;
        openRequested = true;
    }

    public boolean isOpen() {
        return assetsDir != null;
    }

    /** Why the inputs cannot be used yet; empty when Create can run. */
    static List<String> problems(Path assetsDir, String folder, String name) {
        List<String> out = new ArrayList<>();
        if (!MaterialTemplates.validName(name)) {
            out.add("Use letters, digits, '_' and '-' for the name");
            return out;
        }
        if (folder.contains("..")) {
            out.add("The folder must be inside the assets folder");
            return out;
        }
        String prefix = folder.isBlank() ? "" : folder.replace('\\', '/').replaceAll("^/+|/+$", "") + "/";
        for (String file : List.of(prefix + name + ".material.json", prefix + name + ".frag")) {
            if (Files.exists(assetsDir.resolve(file))) {
                out.add(file + " already exists");
            }
        }
        return out;
    }

    public void draw(Host host) {
        if (assetsDir == null) {
            return;
        }
        if (openRequested) {
            ImGui.openPopup(TITLE);
            openRequested = false;
        }
        if (!ImGui.beginPopupModal(TITLE)) {
            return;
        }
        ImGui.pushItemWidth(260f);
        if (ImGui.beginCombo("Template", template.label())) {
            for (MaterialTemplates.Template t : MaterialTemplates.all()) {
                if (ImGui.selectable(t.label(), t == template)) {
                    template = t;
                }
            }
            ImGui.endCombo();
        }
        ImGui.inputText("Folder", folder);
        ImGui.setItemTooltip("Under the game's assets folder");
        ImGui.inputText("Name", name);
        ImGui.setItemTooltip("The material's ID becomes material.<name>");
        ImGui.popItemWidth();
        List<String> problems = problems(assetsDir, folder.get().trim(), name.get().trim());
        for (String p : problems) {
            Theme.warning(p);
        }
        if (problem != null) {
            Theme.error(problem);
        }
        if (problems.isEmpty()) {
            String prefix = folder.get().trim().isEmpty() ? "" : folder.get().trim() + "/";
            ImGui.textDisabled("Writes " + prefix + name.get().trim() + ".material.json and " + prefix
                    + name.get().trim() + ".frag, then runs the assetManifest task.");
        }
        ImGui.beginDisabled(!problems.isEmpty());
        if (ImGui.button("Create")) {
            try {
                MaterialTemplates.Created created = MaterialTemplates.create(assetsDir, template, folder.get().trim(),
                        name.get().trim());
                ImGui.closeCurrentPopup();
                assetsDir = null;
                host.created(created);
            } catch (IOException | RuntimeException e) {
                problem = e.getMessage();
            }
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
            assetsDir = null;
        }
        ImGui.endPopup();
    }
}
