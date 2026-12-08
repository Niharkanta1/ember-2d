package dev.ember2d.editor.autotile;

import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * {@code File › New Autotile Table…} (F-057): id, layout, terrain name and the tileset the ids refer to. Writes an
 * empty F-040 table to {@code assets/tiles/<id>.autotile.json}.
 */
public final class NewAutotileTableDialog {

    /** What the dialog asks of the editor. */
    public interface Host {
        /** The table was written; the editor remembers its tileset, updates the manifest and opens it. */
        void created(Path table, Path tileset);
    }

    private static final String TITLE = "New Autotile Table";
    private static final String[] LAYOUTS = {Masks.WANG16, Masks.BLOB47};

    private final ImString id = new ImString("terrain", 64);
    private final ImInt layout = new ImInt(0);
    private final ImString terrain = new ImString("rock", 64);
    private Path assetsDir;
    private List<Path> tilesets = List.of();
    private Path tileset;
    private boolean openRequested;
    private String problem;

    /** Opens the dialog for a game. */
    public void open(Path gameAssetsDir) {
        assetsDir = gameAssetsDir;
        tilesets = AutotileFiles.tilesets(gameAssetsDir);
        tileset = tilesets.isEmpty() ? null : tilesets.get(0);
        problem = null;
        openRequested = true;
    }

    public void draw(Host host) {
        if (openRequested) {
            ImGui.openPopup(TITLE);
            openRequested = false;
        }
        if (!ImGui.beginPopupModal(TITLE)) {
            return;
        }
        ImGui.pushItemWidth(220f);
        ImGui.inputText("Id", id);
        ImGui.setItemTooltip("Lower case; the table becomes tiles/<id>.autotile.json");
        ImGui.combo("Layout", layout, LAYOUTS);
        ImGui.setItemTooltip("wang16: 4 edges, 16 masks. blob47: edges and corners, 47 masks.");
        ImGui.inputText("Terrain", terrain);
        ImGui.setItemTooltip("The terrain the table paints (the procgen recipe and tile properties use this name)");
        String preview = tileset == null ? "(none)" : AutotileFiles.relative(assetsDir, tileset);
        if (ImGui.beginCombo("Tileset", preview)) {
            for (Path p : tilesets) {
                if (ImGui.selectable(AutotileFiles.relative(assetsDir, p), p.equals(tileset))) {
                    tileset = p;
                }
            }
            if (tilesets.isEmpty()) {
                ImGui.textDisabled("The game has no TSX tilesets yet.");
            }
            ImGui.endCombo();
        }
        ImGui.popItemWidth();
        String layoutName = LAYOUTS[Math.max(0, Math.min(1, layout.get()))];
        List<String> problems = AutotileFiles.problems(assetsDir, id.get().trim(), layoutName, terrain.get());
        for (String p : problems) {
            Theme.warning(p);
        }
        if (tileset == null) {
            Theme.warning("Without a tileset the tiles cannot be shown (pick it later)");
        }
        if (problem != null) {
            Theme.error(problem);
        }
        ImGui.textDisabled("Writes assets/tiles/" + id.get().trim() + AutotileFiles.SUFFIX
                + " and runs the assetManifest task.");
        ImGui.beginDisabled(!problems.isEmpty());
        if (ImGui.button("Create")) {
            try {
                Path file = AutotileFiles.create(assetsDir, id.get().trim(), layoutName, terrain.get());
                ImGui.closeCurrentPopup();
                host.created(file, tileset);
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
