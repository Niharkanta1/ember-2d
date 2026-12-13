package dev.ember2d.editor.assets;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.ParticleEffect;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.BufferUtils;
import dev.ember2d.editor.io.JsonTree;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiInputTextFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * Picks and opens the preview for a file (F-054), by its extension: textures, atlases, bitmap and FreeType fonts,
 * sound and music, particle effects and text. Maps, animations, autotile tables and prefabs open in their own tabs
 * instead ({@link Kind#opensElsewhere}). Opening never throws: a file that cannot be decoded gives an error preview.
 */
final class AssetPreviews {

    /** Text files larger than this are not shown. */
    static final long TEXT_LIMIT = 1024 * 1024;

    /** How a file is previewed. */
    enum Kind {
        TEXTURE, ATLAS, BITMAP_FONT, FREETYPE, SOUND, MUSIC, PARTICLE, TEXT,
        MAP, ANIMATION, AUTOTILE, PREFAB, MATERIAL, UI_LAYOUT, SCENE, INPUT, LEVEL_GRAPH, ROOM_SET, PINNED_LEVEL, WORLD, NONE;

        /** Whether the file opens in its own tab or panel rather than in the Asset Preview. */
        boolean opensElsewhere() {
            return this == MAP || this == ANIMATION || this == AUTOTILE || this == PREFAB || this == MATERIAL
                    || this == UI_LAYOUT || this == SCENE || this == INPUT || this == LEVEL_GRAPH || this == ROOM_SET
                    || this == PINNED_LEVEL || this == WORLD;
        }
    }

    private static final Set<String> TEXT = Set.of("json", "frag", "vert", "glsl", "tsx", "tsj", "tx", "tj", "txt",
            "md", "csv", "xml", "tiled-project", "ink");

    private AssetPreviews() {
    }

    /** The preview kind of a file, by its path (and manifest type for audio). */
    static Kind kindOf(AssetItem item) {
        String lower = item.path().toLowerCase(Locale.ROOT);
        String ext = lower.contains(".") ? lower.substring(lower.lastIndexOf('.') + 1) : "";
        if (ext.equals("tmx") || ext.equals("tmj")) {
            return Kind.MAP;
        }
        if (lower.endsWith(".clips.json") || lower.endsWith(".asm.json")) {
            return Kind.ANIMATION;
        }
        if (lower.endsWith(".autotile.json")) {
            return Kind.AUTOTILE;
        }
        if (lower.endsWith(".material.json")) {
            return Kind.MATERIAL;
        }
        if (lower.endsWith(".graph.json")) {
            return Kind.LEVEL_GRAPH;   // F-075
        }
        if (lower.endsWith(".level.json")) {
            return Kind.PINNED_LEVEL;   // F-076
        }
        if (lower.endsWith(".rooms.json")) {
            return Kind.ROOM_SET;   // F-074
        }
        if (ext.equals("world")) {
            return Kind.WORLD;   // F-082
        }
        if (lower.equals("input.json")) {
            return Kind.INPUT;   // F-063: the game's input bindings
        }
        if (lower.endsWith(".scene.json") || "scene".equals(item.type())) {
            return Kind.SCENE;   // F-070: opens in the World panel
        }
        if (lower.endsWith(".ui.json") || "ui".equals(item.type())) {
            return Kind.UI_LAYOUT;   // F-062
        }
        if ("prefab".equals(item.type()) || (lower.startsWith("prefabs/") && ext.equals("json"))) {
            return Kind.PREFAB;
        }
        return switch (ext) {
            case "png", "jpg", "jpeg" -> Kind.TEXTURE;
            case "atlas" -> Kind.ATLAS;
            case "fnt" -> Kind.BITMAP_FONT;
            case "ttf", "otf" -> Kind.FREETYPE;
            case "wav", "ogg", "mp3" -> "music".equals(item.type()) || lower.startsWith("music/")
                    || lower.contains("/music/") ? Kind.MUSIC : Kind.SOUND;
            case "p" -> Kind.PARTICLE;
            default -> TEXT.contains(ext) ? Kind.TEXT : Kind.NONE;
        };
    }

    /**
     * Why a file is too large to preview, or null. {@code width}/{@code height} are a texture's pixel size (0 when
     * unknown); {@code maxTexture} is the GL limit.
     */
    static String tooLarge(Kind kind, long bytes, int width, int height, int maxTexture) {
        if (kind == Kind.TEXT && bytes > TEXT_LIMIT) {
            return "Too large to preview (" + bytes / 1024 + " KB; text up to " + TEXT_LIMIT / 1024 + " KB is shown)";
        }
        if (kind == Kind.TEXTURE && maxTexture > 0 && (width > maxTexture || height > maxTexture)) {
            return "Too large to preview: " + width + " x " + height + " (this GPU allows " + maxTexture + ")";
        }
        return null;
    }

    /** An image's pixel size from its header, without decoding it; {0, 0} when unknown. */
    static int[] imageSize(Path file) {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            if (in == null) {
                return new int[2];
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return new int[2];
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                return new int[] {reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            return new int[2];
        }
    }

    /** The GPU's largest texture side. Call on the render thread. */
    static int maxTextureSize() {
        IntBuffer buffer = BufferUtils.newIntBuffer(16);
        Gdx.gl.glGetIntegerv(GL20.GL_MAX_TEXTURE_SIZE, buffer);
        return buffer.get(0);
    }

    /** Opens the preview of a file. Never throws. Call on the render thread. */
    static AssetPreview open(AssetItem item, Path assetsDir) {
        Path file = assetsDir.resolve(item.path());
        Kind kind = kindOf(item);
        try {
            int[] size = kind == Kind.TEXTURE ? imageSize(file) : new int[2];
            String large = tooLarge(kind, item.bytes(), size[0], size[1], kind == Kind.TEXTURE ? maxTextureSize() : 0);
            if (large != null) {
                return new MessagePreview(large);
            }
            FileHandle handle = Gdx.files.absolute(file.toString());
            return switch (kind) {
                case TEXTURE -> new TexturePreview(handle);
                case ATLAS -> new AtlasPreview(handle);
                case BITMAP_FONT -> new FontPreview(handle, false, 0);
                case FREETYPE -> new FontPreview(handle, true, item.fontSize() > 0 ? item.fontSize() : 16);
                case SOUND -> new SoundPreview(handle);
                case MUSIC -> new MusicPreview(handle);
                case PARTICLE -> new ParticlePreview(handle);
                case TEXT -> new TextPreview(file);
                default -> new MessagePreview("No preview for this file type.");
            };
        } catch (IOException | RuntimeException e) {
            return new MessagePreview("Could not preview " + item.path() + ": " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : ": " + e.getMessage()));
        }
    }

    // ---- previews ----

    /** A message instead of a preview (no preview, too large, or why decoding failed). */
    static final class MessagePreview implements AssetPreview {
        final String message;

        MessagePreview(String message) {
            this.message = message;
        }

        @Override
        public void draw(float width, float height) {
            ImGui.textWrapped(message);
        }

        @Override
        public void dispose() {
        }
    }

    /** A texture with fit, wheel zoom and a pixel grid from 8x; an overlay can draw on it. */
    static final class ZoomView {
        private float zoom = 1f;
        private boolean fit = true;

        /** Draws the texture; {@code overlay} gets the draw list, the image origin and the zoom. */
        void draw(Texture texture, float width, float height, Overlay overlay) {
            int tw = texture.getWidth();
            int th = texture.getHeight();
            if (ImGui.smallButton("Fit")) {
                fit = true;
            }
            ImGui.sameLine();
            if (ImGui.smallButton("1:1")) {
                zoom = 1f;
                fit = false;
            }
            ImGui.sameLine();
            ImGui.textDisabled(tw + " x " + th + "   zoom " + String.format(Locale.ROOT, "%.2f", zoom) + "x");
            float availW = Math.max(1f, ImGui.getContentRegionAvailX());
            float availH = Math.max(1f, ImGui.getContentRegionAvailY());
            if (fit) {
                zoom = Math.max(0.01f, Math.min((availW - 4f) / tw, (availH - 4f) / th));
                fit = false;
            }
            if (ImGui.beginChild("##zoomView", availW, availH, false, ImGuiWindowFlags.HorizontalScrollbar)) {
                float x = ImGui.getCursorScreenPosX();
                float y = ImGui.getCursorScreenPosY();
                ImGui.image(texture.getTextureObjectHandle(), tw * zoom, th * zoom);
                if (ImGui.isWindowHovered() && ImGui.getIO().getMouseWheel() != 0f) {
                    zoom = Math.max(0.05f, Math.min(64f, zoom * (float) Math.pow(1.25, ImGui.getIO().getMouseWheel())));
                }
                ImDrawList draw = ImGui.getWindowDrawList();
                if (zoom >= 8f) {
                    int color = ImGui.colorConvertFloat4ToU32(1f, 1f, 1f, 0.18f);
                    for (int i = 0; i <= tw; i++) {
                        draw.addLine(x + i * zoom, y, x + i * zoom, y + th * zoom, color);
                    }
                    for (int j = 0; j <= th; j++) {
                        draw.addLine(x, y + j * zoom, x + tw * zoom, y + j * zoom, color);
                    }
                }
                if (overlay != null) {
                    overlay.draw(draw, x, y, zoom);
                }
            }
            ImGui.endChild();
        }

        @FunctionalInterface
        interface Overlay {
            void draw(ImDrawList draw, float x, float y, float zoom);
        }
    }

    static final class TexturePreview implements AssetPreview {
        private final Texture texture;
        private final ZoomView view = new ZoomView();

        TexturePreview(FileHandle file) {
            texture = new Texture(file);
            texture.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        }

        @Override
        public void draw(float width, float height) {
            view.draw(texture, width, height, null);
        }

        @Override
        public void dispose() {
            texture.dispose();
        }
    }

    static final class AtlasPreview implements AssetPreview {
        private final TextureAtlas atlas;
        private final List<Texture> pages = new ArrayList<>();
        private final ZoomView view = new ZoomView();
        private int page;
        private TextureAtlas.AtlasRegion selected;

        AtlasPreview(FileHandle file) {
            atlas = new TextureAtlas(file);
            for (TextureAtlas.AtlasRegion r : atlas.getRegions()) {
                if (!pages.contains(r.getTexture())) {
                    pages.add(r.getTexture());
                }
            }
            for (Texture t : pages) {
                t.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
            }
        }

        @Override
        public void draw(float width, float height) {
            if (pages.isEmpty()) {
                ImGui.textDisabled("The atlas has no regions.");
                return;
            }
            float listWidth = Math.min(260f, width * 0.35f);
            if (ImGui.beginChild("##atlasRegions", listWidth, 0f, true)) {
                ImGui.textDisabled(atlas.getRegions().size + " regions, " + pages.size() + " page(s)");
                for (TextureAtlas.AtlasRegion r : atlas.getRegions()) {
                    String label = r.name + (r.index >= 0 ? "_" + r.index : "") + "   " + r.getRegionWidth() + "x"
                            + r.getRegionHeight();
                    if (ImGui.selectable(label + "##" + System.identityHashCode(r), r == selected)) {
                        selected = r;
                        page = pages.indexOf(r.getTexture());
                    }
                }
            }
            ImGui.endChild();
            ImGui.sameLine();
            ImGui.beginGroup();
            if (pages.size() > 1) {
                for (int i = 0; i < pages.size(); i++) {
                    if (i > 0) {
                        ImGui.sameLine();
                    }
                    if (ImGui.radioButton("Page " + (i + 1), page == i)) {
                        page = i;
                    }
                }
            }
            Texture texture = pages.get(page);
            view.draw(texture, width - listWidth, height, (draw, x, y, zoom) -> {
                if (selected != null && selected.getTexture() == texture) {
                    draw.addRect(x + selected.getRegionX() * zoom, y + selected.getRegionY() * zoom,
                            x + (selected.getRegionX() + selected.getRegionWidth()) * zoom,
                            y + (selected.getRegionY() + selected.getRegionHeight()) * zoom,
                            ImGui.colorConvertFloat4ToU32(0.94f, 0.48f, 0.23f, 1f), 0f, 0, 2f);
                }
            });
            ImGui.endGroup();
        }

        @Override
        public void dispose() {
            atlas.dispose();
        }
    }

    /** Renders with a SpriteBatch into a framebuffer the size of the preview, then shows it as an image. */
    static final class Canvas {
        private SpriteBatch batch;
        private FrameBuffer buffer;
        private final OrthographicCamera camera = new OrthographicCamera();

        void draw(float width, float height, Color background, Consumer<SpriteBatch> painter) {
            int w = Math.max(1, (int) width);
            int h = Math.max(1, (int) height);
            if (batch == null) {
                batch = new SpriteBatch();
            }
            if (buffer == null || buffer.getWidth() != w || buffer.getHeight() != h) {
                if (buffer != null) {
                    buffer.dispose();
                }
                buffer = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
            }
            camera.setToOrtho(false, w, h);
            buffer.begin();
            Gdx.gl.glClearColor(background.r, background.g, background.b, 1f);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            batch.setProjectionMatrix(camera.combined);
            batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
            batch.begin();
            painter.accept(batch);
            batch.end();
            buffer.end();
            ImGui.image(buffer.getColorBufferTexture().getTextureObjectHandle(), w, h, 0f, 1f, 1f, 0f);
        }

        void dispose() {
            if (buffer != null) {
                buffer.dispose();
                buffer = null;
            }
            if (batch != null) {
                batch.dispose();
                batch = null;
            }
        }
    }

    static final class FontPreview implements AssetPreview {
        private static final Color BACKGROUND = new Color(0.12f, 0.12f, 0.14f, 1f);
        private final FreeTypeFontGenerator generator;
        private final ImString sample = new ImString("The quick brown fox jumps over the lazy dog 0123456789", 512);
        private final ImInt size;
        private final Canvas canvas = new Canvas();
        private BitmapFont font;
        private int fontSize;

        FontPreview(FileHandle file, boolean freeType, int size) {
            this.size = new ImInt(size);
            if (freeType) {
                generator = new FreeTypeFontGenerator(file);
                regenerate();
            } else {
                generator = null;
                font = new BitmapFont(file);
            }
        }

        private void regenerate() {
            FreeTypeFontGenerator.FreeTypeFontParameter p = new FreeTypeFontGenerator.FreeTypeFontParameter();
            p.size = Math.max(4, Math.min(200, size.get()));
            BitmapFont made = generator.generateFont(p);
            if (font != null) {
                font.dispose();
            }
            font = made;
            fontSize = p.size;
        }

        @Override
        public void draw(float width, float height) {
            ImGui.setNextItemWidth(-1f);
            ImGui.inputText("##sample", sample);
            if (generator != null) {
                ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
                ImGui.inputInt("Size (px)", size);
                if (ImGui.isItemDeactivatedAfterEdit() || (!ImGui.isItemActive() && size.get() != fontSize)) {
                    regenerate();
                    size.set(fontSize);
                }
            } else {
                ImGui.textDisabled("Line height " + (int) font.getLineHeight() + " px");
            }
            float h = Math.max(1f, ImGui.getContentRegionAvailY());
            float w = Math.max(1f, ImGui.getContentRegionAvailX());
            canvas.draw(w, h, BACKGROUND, batch -> font.draw(batch, sample.get(), 8f, h - 8f, w - 16f, Align.left, true));
        }

        @Override
        public void dispose() {
            canvas.dispose();
            if (font != null) {
                font.dispose();
            }
            if (generator != null) {
                generator.dispose();
            }
        }
    }

    static final class SoundPreview implements AssetPreview {
        private final Sound sound;

        SoundPreview(FileHandle file) {
            if (Gdx.audio == null) {
                throw new IllegalStateException("audio unavailable");
            }
            sound = Gdx.audio.newSound(file);
        }

        @Override
        public void draw(float width, float height) {
            if (ImGui.button("Play")) {
                sound.stop();
                sound.play();
            }
            ImGui.sameLine();
            if (ImGui.button("Stop")) {
                sound.stop();
            }
        }

        @Override
        public void dispose() {
            sound.stop();
            sound.dispose();
        }
    }

    static final class MusicPreview implements AssetPreview {
        private final Music music;

        MusicPreview(FileHandle file) {
            if (Gdx.audio == null) {
                throw new IllegalStateException("audio unavailable");
            }
            music = Gdx.audio.newMusic(file);
        }

        @Override
        public void draw(float width, float height) {
            if (ImGui.button(music.isPlaying() ? "Pause" : "Play")) {
                if (music.isPlaying()) {
                    music.pause();
                } else {
                    music.play();
                }
            }
            ImGui.sameLine();
            if (ImGui.button("Stop")) {
                music.stop();
            }
            ImGui.sameLine();
            ImGui.textDisabled(String.format(Locale.ROOT, "%.1f s", music.getPosition()));
        }

        @Override
        public void dispose() {
            music.stop();
            music.dispose();
        }
    }

    static final class ParticlePreview implements AssetPreview {
        private final ParticleEffect effect = new ParticleEffect();
        private final Canvas canvas = new Canvas();
        private final float[] background = {0.08f, 0.08f, 0.1f};
        private final Color color = new Color();

        ParticlePreview(FileHandle file) {
            try {
                effect.load(file, file.parent());
            } catch (RuntimeException e) {
                effect.dispose();
                throw e;
            }
            effect.start();
        }

        @Override
        public void draw(float width, float height) {
            if (ImGui.button("Restart")) {
                effect.reset();
            }
            ImGui.sameLine();
            ImGui.setNextItemWidth(ImGui.getFontSize() * 12f);
            ImGui.colorEdit3("Background", background);
            float w = Math.max(1f, ImGui.getContentRegionAvailX());
            float h = Math.max(1f, ImGui.getContentRegionAvailY());
            effect.setPosition(w / 2f, h / 2f);
            effect.update(Math.min(0.1f, Gdx.graphics.getDeltaTime()));
            if (effect.isComplete()) {
                effect.reset();   // loops
            }
            color.set(background[0], background[1], background[2], 1f);
            canvas.draw(w, h, color, effect::draw);
        }

        @Override
        public void dispose() {
            canvas.dispose();
            effect.dispose();
        }
    }

    static final class TextPreview implements AssetPreview {
        private final ImString text;
        private final String note;
        private final long textLines;

        TextPreview(Path file) throws IOException {
            String content = Files.readString(file, StandardCharsets.UTF_8);
            String shown = content;
            String problem = null;
            if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")) {
                try {
                    shown = JsonTree.write(JsonTree.parse(content, file.getFileName().toString()));
                } catch (IOException e) {
                    problem = "Not valid JSON, shown as it is: " + e.getMessage();
                }
            }
            note = problem;
            long lines = shown.lines().count();
            text = new ImString(shown, shown.length() + 16);
            textLines = lines;
        }

        @Override
        public void draw(float width, float height) {
            ImGui.textDisabled(textLines + " lines" + (note == null ? "" : "   " + note));
            ImGui.inputTextMultiline("##assetText", text, -1f, Math.max(1f, ImGui.getContentRegionAvailY()),
                    ImGuiInputTextFlags.ReadOnly);
        }

        @Override
        public void dispose() {
        }
    }
}
