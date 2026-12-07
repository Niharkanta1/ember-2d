package dev.ember2d.editor.map;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.Disposable;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * {@code File › New Tileset from Image…} (F-056): pick a PNG in the game's assets (or copy one in), set the tile
 * size, margin and spacing; the grid is drawn over the image with the tile count, and an uneven size is a warning.
 * Writes an external TSX beside the image. Owns the preview texture.
 */
public final class NewTilesetDialog implements Disposable {

    /** What the dialog asks of the editor. */
    public interface Host {
        /** The tileset was written (the editor reopens New Map with it). */
        void created(Path tilesetFile);
    }

    private static final String TITLE = "New Tileset from Image";
    private static final int COLOR_GRID = MapEditorPanel.color(0.94f, 0.48f, 0.23f, 0.8f);

    private final ImString name = new ImString(64);
    private final ImInt tileWidth = new ImInt(16);
    private final ImInt tileHeight = new ImInt(16);
    private final ImInt margin = new ImInt(0);
    private final ImInt spacing = new ImInt(0);
    private final ImString copyFrom = new ImString(1024);
    private Path assetsDir;
    private List<Path> images = List.of();
    private Path image;
    private int[] imageSize;
    private Texture texture;
    private Path textureFor;
    private boolean openRequested;
    private String problem;

    public void open(Path gameAssetsDir) {
        assetsDir = gameAssetsDir;
        images = MapFiles.images(gameAssetsDir);
        problem = null;
        select(null);
        openRequested = true;
    }

    private void select(Path png) {
        image = png;
        imageSize = null;
        if (png != null) {
            try {
                imageSize = MapFiles.pngSize(png);
                String base = png.getFileName().toString();
                name.set(base.substring(0, base.length() - 4).toLowerCase(Locale.ROOT));
            } catch (IOException e) {
                problem = e.getMessage();
            }
        }
    }

    public void draw(Host host) {
        if (openRequested) {
            ImGui.openPopup(TITLE);
            openRequested = false;
        }
        if (!ImGui.beginPopupModal(TITLE)) {
            disposeTexture();
            return;
        }
        ImGui.pushItemWidth(220f);
        if (ImGui.beginCombo("Image", image == null ? "(pick a PNG)" : MapFiles.relative(assetsDir, image))) {
            for (Path p : images) {
                if (ImGui.selectable(MapFiles.relative(assetsDir, p), p.equals(image))) {
                    select(p);
                }
            }
            if (images.isEmpty()) {
                ImGui.textDisabled("No PNG images in the game's assets.");
            }
            ImGui.endCombo();
        }
        ImGui.inputTextWithHint("##copyFrom", "or copy a PNG in: full path", copyFrom);
        ImGui.sameLine();
        if (ImGui.smallButton("Copy in")) {
            try {
                Path copied = NewTileset.copyIn(Path.of(copyFrom.get().trim().replace("\"", "")), assetsDir);
                images = MapFiles.images(assetsDir);
                select(copied.toAbsolutePath().normalize());
                copyFrom.set("");
                problem = null;
            } catch (IOException | RuntimeException e) {
                problem = e.getMessage();
            }
        }
        ImGui.inputText("Name", name);
        ImGui.inputInt("Tile width", tileWidth);
        ImGui.inputInt("Tile height", tileHeight);
        ImGui.inputInt("Margin", margin);
        ImGui.inputInt("Spacing", spacing);
        ImGui.popItemWidth();
        NewTileset.NewTilesetSpec spec = image == null || imageSize == null ? null
                : new NewTileset.NewTilesetSpec(name.get().trim(), image, imageSize[0], imageSize[1], tileWidth.get(),
                        tileHeight.get(), margin.get(), spacing.get());
        List<String> problems = spec == null ? List.of("Pick an image") : NewTileset.problems(spec);
        if (spec != null && NewTileset.onlyWarnings(problems)) {
            ImGui.text(NewTileset.columns(spec) + " x " + NewTileset.rows(spec) + " = " + NewTileset.tileCount(spec)
                    + " tiles");
            drawPreview(spec);
        }
        for (String p : problems) {
            ImGui.textColored(0.95f, 0.76f, 0.31f, 1f, p);
        }
        if (problem != null) {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, problem);
        }
        if (spec != null) {
            ImGui.textDisabled("Writes " + MapFiles.relative(assetsDir, NewTileset.fileFor(spec))
                    + "; set collision flags and animations in the Map tab palette.");
        }
        ImGui.beginDisabled(spec == null || !NewTileset.onlyWarnings(problems));
        if (ImGui.button("Create")) {
            try {
                Path file = NewTileset.create(spec);
                ImGui.closeCurrentPopup();
                disposeTexture();
                host.created(file);
            } catch (IOException | RuntimeException e) {
                problem = e.getMessage();
            }
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
            disposeTexture();
        }
        ImGui.endPopup();
    }

    /** The image with the tile grid over it, scaled to fit 384 px. */
    private void drawPreview(NewTileset.NewTilesetSpec spec) {
        if (texture == null || !image.equals(textureFor)) {
            disposeTexture();
            try {
                texture = new Texture(com.badlogic.gdx.Gdx.files.absolute(image.toString()));
                textureFor = image;
            } catch (RuntimeException e) {
                problem = "Cannot show the image: " + e.getMessage();
                return;
            }
        }
        float scale = Math.min(4f, 384f / Math.max(spec.imageWidth(), spec.imageHeight()));
        float w = spec.imageWidth() * scale;
        float h = spec.imageHeight() * scale;
        float ox = ImGui.getCursorScreenPosX();
        float oy = ImGui.getCursorScreenPosY();
        ImGui.dummy(w, h);
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.addImage(texture.getTextureObjectHandle(), ox, oy, ox + w, oy + h);
        int columns = NewTileset.columns(spec);
        int rows = NewTileset.rows(spec);
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                float x = ox + (spec.margin() + c * (spec.tileWidth() + spec.spacing())) * scale;
                float y = oy + (spec.margin() + r * (spec.tileHeight() + spec.spacing())) * scale;
                draw.addRect(x, y, x + spec.tileWidth() * scale, y + spec.tileHeight() * scale, COLOR_GRID);
            }
        }
    }

    private void disposeTexture() {
        if (texture != null) {
            texture.dispose();
            texture = null;
            textureFor = null;
        }
    }

    @Override
    public void dispose() {
        disposeTexture();
    }
}
