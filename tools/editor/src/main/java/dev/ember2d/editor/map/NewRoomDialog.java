package dev.ember2d.editor.map;

import dev.ember2d.editor.ui.Theme;
import imgui.ImGui;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** File › New Room… (F-074): a name, a size in tiles, a template and the game's tileset; writes {@code rooms/}. */
public final class NewRoomDialog {

    private static final String TITLE = "New Room";
    private static final String[] TEMPLATES = {"Closed box: walls all round, no openings",
        "Four doors: an opening in the middle of each side", "Corridor: open to the left and right"};

    private final ImString name = new ImString("room", 64);
    private final ImInt width = new ImInt(12);
    private final ImInt height = new ImInt(8);
    private final ImInt door = new ImInt(2);
    private final ImInt template = new ImInt(1);
    private Path assetsDir;
    private List<Path> tilesets = List.of();
    private Path tileset;
    private boolean openRequested;
    private String problem;

    /** Opens the dialog for a game; the tileset starts as the one used by the game's other rooms, if any. */
    public void open(Path gameAssetsDir) {
        assetsDir = gameAssetsDir;
        tilesets = new ArrayList<>();
        for (Path p : MapFiles.tilesets(gameAssetsDir)) {
            if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".tsx")) {
                tilesets.add(p);
            }
        }
        tileset = tilesets.isEmpty() ? null : tilesets.get(0);
        problem = null;
        openRequested = true;
    }

    /** @param created called with the new room's file (the editor updates the manifest and opens it) */
    public void draw(java.util.function.Consumer<Path> created) {
        if (openRequested) {
            ImGui.openPopup(TITLE);
            openRequested = false;
        }
        if (!ImGui.beginPopupModal(TITLE)) {
            return;
        }
        ImGui.pushItemWidth(220f);
        ImGui.inputText("Name", name);
        ImGui.setItemTooltip("Lower case; the room becomes rooms/<name>.tmx and map.<name>");
        ImGui.inputInt("Width (tiles)", width);
        ImGui.inputInt("Height (tiles)", height);
        ImGui.combo("Template", template, TEMPLATES);
        ImGui.inputInt("Door width (tiles)", door);
        String preview = tileset == null ? "(none)" : MapFiles.relative(assetsDir, tileset);
        if (ImGui.beginCombo("Tileset", preview)) {
            for (Path p : tilesets) {
                if (ImGui.selectable(MapFiles.relative(assetsDir, p), p.equals(tileset))) {
                    tileset = p;
                }
            }
            if (tilesets.isEmpty()) {
                ImGui.textDisabled("The game has no TSX tilesets yet.");
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("Use the level's tile source tileset for every room (rooms copy their tile ids)");
        ImGui.popItemWidth();
        NewRoom.NewRoomSpec spec = spec();
        List<String> problems = new ArrayList<>(NewRoom.problems(spec));
        if (problems.isEmpty() && java.nio.file.Files.exists(NewRoom.fileFor(assetsDir, spec.name()))) {
            problems.add("rooms/" + spec.name() + ".tmx already exists");
        }
        if (tileset != null && NewRoom.wallTile(tileset) == 0) {
            Theme.warning("The tileset has no tile with solid = true or kind = wall; the first tile is used");
        }
        for (String p : problems) {
            Theme.warning(p);
        }
        if (problem != null) {
            Theme.error(problem);
        }
        ImGui.textDisabled("Writes assets/rooms/" + spec.name() + ".tmx and runs the assetManifest task.");
        ImGui.beginDisabled(!problems.isEmpty());
        if (ImGui.button("Create")) {
            try {
                Path file = NewRoom.create(assetsDir, spec);
                ImGui.closeCurrentPopup();
                created.accept(file);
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

    private NewRoom.NewRoomSpec spec() {
        NewRoom.Template t = NewRoom.Template.values()[Math.max(0, Math.min(2, template.get()))];
        return new NewRoom.NewRoomSpec(name.get().trim(), width.get(), height.get(), tileset, t, door.get());
    }
}
