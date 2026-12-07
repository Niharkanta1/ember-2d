package dev.ember2d.editor.map;

import imgui.ImGui;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code File › New Map…} (F-056): name, size in tiles, tile size, a starting tileset of the game (or New Tileset
 * from Image…) and a layer preset. Writes an orthogonal, finite CSV TMX under {@code assets/maps/}.
 */
public final class NewMapDialog {

    /** What the dialog asks of the editor. */
    public interface Host {
        /** The map was written; the editor updates the manifest and opens it. */
        void created(Path mapFile);

        /** "New Tileset from Image…" was chosen. */
        void newTileset();
    }

    private static final String TITLE = "New Map";
    private static final String[] PRESETS = {"Empty: one tile layer 'ground'",
        "Side view: sky, far (parallax), ground, front, collision", "Top down: floor, walls, above, collision"};

    private final ImString name = new ImString("level", 64);
    private final ImInt width = new ImInt(60);
    private final ImInt height = new ImInt(20);
    private final ImInt tileWidth = new ImInt(16);
    private final ImInt tileHeight = new ImInt(16);
    private final ImInt preset = new ImInt(1);
    private Path assetsDir;
    private List<Path> tilesets = List.of();
    private Path tileset;
    private boolean openRequested;
    private String problem;

    /** Opens the dialog for a game; {@code preselect} is a tileset to start with (null for the first). */
    public void open(Path gameAssetsDir, Path preselect) {
        assetsDir = gameAssetsDir;
        tilesets = new ArrayList<>();
        for (Path p : MapFiles.tilesets(gameAssetsDir)) {
            if (p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".tsx")) {
                tilesets.add(p);
            }
        }
        tileset = preselect != null ? preselect.toAbsolutePath().normalize()
                : tilesets.isEmpty() ? null : tilesets.get(0);
        useTileSize();
        problem = null;
        openRequested = true;
    }

    private void useTileSize() {
        int[] size = tileset == null ? null : MapFiles.tileSize(tileset);
        if (size != null) {
            tileWidth.set(size[0]);
            tileHeight.set(size[1]);
        }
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
        ImGui.inputText("Name", name);
        ImGui.setItemTooltip("Lower case; the map becomes maps/<name>.tmx and map.<name>");
        ImGui.inputInt("Width (tiles)", width);
        ImGui.inputInt("Height (tiles)", height);
        ImGui.inputInt("Tile width (px)", tileWidth);
        ImGui.inputInt("Tile height (px)", tileHeight);
        String preview = tileset == null ? "(none)" : MapFiles.relative(assetsDir, tileset);
        if (ImGui.beginCombo("Tileset", preview)) {
            for (Path p : tilesets) {
                if (ImGui.selectable(MapFiles.relative(assetsDir, p), p.equals(tileset))) {
                    tileset = p;
                    useTileSize();
                }
            }
            if (tilesets.isEmpty()) {
                ImGui.textDisabled("The game has no TSX tilesets yet.");
            }
            ImGui.endCombo();
        }
        ImGui.sameLine();
        if (ImGui.smallButton("New Tileset from Image...")) {
            ImGui.closeCurrentPopup();
            host.newTileset();
        }
        ImGui.combo("Layers", preset, PRESETS);
        ImGui.popItemWidth();
        NewMap.NewMapSpec spec = spec();
        List<String> problems = new ArrayList<>(NewMap.problems(spec));
        if (problems.isEmpty() && java.nio.file.Files.exists(NewMap.fileFor(assetsDir, spec.name()))) {
            problems.add("maps/" + spec.name() + ".tmx already exists");
        }
        int[] size = tileset == null ? null : MapFiles.tileSize(tileset);
        if (size != null && (size[0] != spec.tileWidth() || size[1] != spec.tileHeight())) {
            ImGui.textColored(0.95f, 0.76f, 0.31f, 1f, "The tileset's tiles are " + size[0] + " x " + size[1]
                    + " px");
        }
        for (String p : problems) {
            ImGui.textColored(0.95f, 0.76f, 0.31f, 1f, p);
        }
        if (problem != null) {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, problem);
        }
        ImGui.textDisabled("Writes assets/maps/" + spec.name() + ".tmx; saving runs the assetManifest task.");
        ImGui.beginDisabled(!problems.isEmpty());
        if (ImGui.button("Create")) {
            try {
                Path file = NewMap.create(assetsDir, spec);
                ImGui.closeCurrentPopup();
                host.created(file);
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

    private NewMap.NewMapSpec spec() {
        NewMap.LayerPreset p = NewMap.LayerPreset.values()[Math.max(0, Math.min(2, preset.get()))];
        return new NewMap.NewMapSpec(name.get().trim(), width.get(), height.get(), tileWidth.get(), tileHeight.get(),
                tileset, p);
    }
}
