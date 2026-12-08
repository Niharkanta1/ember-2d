package dev.ember2d.editor.particles;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.ParticleEffect;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter;
import com.badlogic.gdx.graphics.g2d.Sprite;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.Log;
import imgui.ImDrawList;
import imgui.ImGui;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Particle tab's live preview (F-061, decision 2A): the effect drawn in world units, scaled by
 * {@code 1 / pixelsPerUnit} as the runtime's {@code Particles} scales it, with a one-unit grid and the game's view
 * outline. The emitter can be dragged or swept in a circle (Moving); Restart, Pause and speed act on the preview only.
 * Images load from the {@code .p} file's folder, as the runtime loads them; a missing image draws a magenta square.
 */
public final class ParticlePreview implements Disposable {

    private static final Log LOG = Log.get("editor.particles");
    /** Count max above this is capped in the preview only (spec: Performance considerations). */
    static final int PREVIEW_MAX = 2000;
    private static final float MOVING_RADIUS = 2f;
    private static final float MOVING_SECONDS = 3f;

    private final Map<String, Texture> textures = new HashMap<>();
    private Texture placeholder;
    private ParticleEffect effect;
    private String shownText;
    private Set<Integer> shownHidden = Set.of();
    private Path folder;
    private float pixelsPerUnit = 16f;
    private float viewWidth = 20f;
    private float viewHeight = 11.25f;
    private boolean capped;

    private SpriteBatch batch;
    private FrameBuffer buffer;
    private final OrthographicCamera camera = new OrthographicCamera();
    final float[] background = {0.08f, 0.08f, 0.1f};
    boolean paused;
    boolean moving;
    boolean grid = true;
    float speed = 1f;
    private float x;
    private float y;
    private float movingTime;
    private float restartWait;
    private float warmUp;
    private float zoom;   // screen pixels per world unit; 0 = fit the game's view

    /** The game's scale and view size (world units). */
    public void setGame(float pixelsPerUnit, float viewWidth, float viewHeight) {
        if (pixelsPerUnit > 0f && (pixelsPerUnit != this.pixelsPerUnit || viewWidth != this.viewWidth
                || viewHeight != this.viewHeight)) {
            this.pixelsPerUnit = pixelsPerUnit;
            this.viewWidth = viewWidth;
            this.viewHeight = viewHeight;
            shownText = null;   // rebuild at the new scale
        }
    }

    /**
     * Shows {@code text} (a {@code .p} file's text). A different text rebuilds the effect and starts it again; the
     * emitter position is kept. Emitters whose index is in {@code hidden} are left out (preview only).
     */
    public void show(String text, Path folder, Set<Integer> hidden) {
        if (text.equals(shownText) && hidden.equals(shownHidden) && java.util.Objects.equals(folder, this.folder)) {
            return;
        }
        this.folder = folder;
        ParticleEffect next = new ParticleEffect();
        capped = false;
        try {
            List<ParticleEmitter> emitters = ParticleDocument.parse(text, "preview").emitters();
            for (int i = 0; i < emitters.size(); i++) {
                if (hidden.contains(i)) {
                    continue;
                }
                ParticleEmitter e = emitters.get(i);
                if (e.getMaxParticleCount() > PREVIEW_MAX) {
                    e.setMaxParticleCount(PREVIEW_MAX);
                    capped = true;
                }
                Array<Sprite> sprites = new Array<>();
                for (String path : e.getImagePaths()) {
                    sprites.add(new Sprite(texture(ParticleDocument.imageName(path))));
                }
                if (sprites.isEmpty()) {
                    sprites.add(new Sprite(placeholder()));
                }
                e.setSprites(sprites);
                next.getEmitters().add(e);
            }
        } catch (IOException | RuntimeException e) {
            LOG.debug("Particle preview not rebuilt: " + e.getMessage());
            shownText = text;
            shownHidden = Set.copyOf(hidden);
            return;   // keep showing the last good effect
        }
        next.scaleEffect(1f / pixelsPerUnit);   // pixels to world units, as Particles does
        next.setPosition(x, y);
        next.start();
        effect = next;   // textures belong to this preview, not to the effect: no dispose of the old one
        shownText = text;
        shownHidden = Set.copyOf(hidden);
        restartWait = 0f;
    }

    /** Images changed on disk: loads them again on the next {@link #show}. */
    public void reloadImages() {
        for (Texture t : textures.values()) {
            if (t != placeholder) {
                t.dispose();
            }
        }
        textures.clear();
        shownText = null;
    }

    public void restart() {
        if (effect != null) {
            effect.reset(false);
            effect.setPosition(x, y);
            effect.start();
        }
        restartWait = 0f;
    }

    /** Whether the preview capped an emitter's Count max. */
    public boolean capped() {
        return capped;
    }

    /** Live particles per shown emitter (name, active, max). */
    public List<int[]> counts() {
        List<int[]> out = new java.util.ArrayList<>();
        if (effect != null) {
            for (ParticleEmitter e : effect.getEmitters()) {
                out.add(new int[] {e.getActiveCount(), e.getMaxParticleCount()});
            }
        }
        return out;
    }

    public List<String> shownNames() {
        List<String> out = new java.util.ArrayList<>();
        if (effect != null) {
            for (ParticleEmitter e : effect.getEmitters()) {
                out.add(e.getName());
            }
        }
        return out;
    }

    /** Advances the effect shown next by {@code seconds} at once, in 1/60 s steps (the screenshot run). */
    public void warmUp(float seconds) {
        warmUp = Math.max(0f, seconds);
    }

    /** Advances the effect; a finished effect starts again after a short pause. */
    void update(float delta) {
        if (effect == null || paused) {
            return;
        }
        if (warmUp > 0f) {
            float seconds = warmUp;
            warmUp = 0f;
            for (float t = 0f; t < seconds; t += 1f / 60f) {
                update(1f / 60f);
            }
        }
        float dt = Math.min(0.1f, delta) * speed;
        if (moving) {
            movingTime += dt;
            float a = (float) (movingTime / MOVING_SECONDS * Math.PI * 2.0);
            x = MOVING_RADIUS * (float) Math.cos(a);
            y = MOVING_RADIUS * (float) Math.sin(a);
            effect.setPosition(x, y);
        }
        effect.update(dt);
        if (effect.isComplete()) {
            restartWait += dt;
            if (restartWait > 0.5f) {
                restart();
            }
        }
    }

    /** Draws the preview in the remaining space, and handles dragging the emitter and the mouse wheel. */
    public void draw(float width, float height, float delta) {
        int w = Math.max(1, (int) width);
        int h = Math.max(1, (int) height);
        update(delta);
        float fit = Math.min(w / viewWidth, h / viewHeight) * 0.9f;
        float scale = zoom > 0f ? zoom : fit;   // screen pixels per world unit
        if (batch == null) {
            batch = new SpriteBatch();
        }
        if (buffer == null || buffer.getWidth() != w || buffer.getHeight() != h) {
            if (buffer != null) {
                buffer.dispose();
            }
            buffer = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
        }
        camera.setToOrtho(false, w / scale, h / scale);
        camera.position.set(0f, 0f, 0f);
        camera.update();
        buffer.begin();
        Gdx.gl.glClearColor(background[0], background[1], background[2], 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        batch.setProjectionMatrix(camera.combined);
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        batch.setColor(Color.WHITE);
        batch.begin();
        if (effect != null) {
            effect.draw(batch);
        }
        batch.end();
        buffer.end();
        float left = ImGui.getCursorScreenPosX();
        float top = ImGui.getCursorScreenPosY();
        ImGui.image(buffer.getColorBufferTexture().getTextureObjectHandle(), w, h, 0f, 1f, 1f, 0f);
        boolean hovered = ImGui.isItemHovered();
        float cx = left + w / 2f;
        float cy = top + h / 2f;
        overlay(ImGui.getWindowDrawList(), left, top, w, h, cx, cy, scale);
        if (hovered && ImGui.isMouseDown(0) && !moving) {
            x = (ImGui.getMousePosX() - cx) / scale;
            y = (cy - ImGui.getMousePosY()) / scale;
            if (effect != null) {
                effect.setPosition(x, y);
            }
        }
        if (hovered && ImGui.getIO().getMouseWheel() != 0f) {
            float next = scale * (ImGui.getIO().getMouseWheel() > 0f ? 1.25f : 0.8f);
            zoom = Math.max(2f, Math.min(400f, next));
        }
        if (hovered && ImGui.isMouseDoubleClicked(1)) {
            zoom = 0f;   // back to fit
        }
    }

    private void overlay(ImDrawList draw, float left, float top, int w, int h, float cx, float cy, float scale) {
        draw.pushClipRect(left, top, left + w, top + h, true);
        if (grid && scale >= 4f) {
            int gridColor = ImGui.colorConvertFloat4ToU32(1f, 1f, 1f, 0.07f);
            int halfX = (int) Math.ceil(w / 2f / scale);
            int halfY = (int) Math.ceil(h / 2f / scale);
            for (int i = -halfX; i <= halfX; i++) {
                draw.addLine(cx + i * scale, top, cx + i * scale, top + h, gridColor);
            }
            for (int j = -halfY; j <= halfY; j++) {
                draw.addLine(left, cy + j * scale, left + w, cy + j * scale, gridColor);
            }
        }
        int viewColor = ImGui.colorConvertFloat4ToU32(0.94f, 0.48f, 0.23f, 0.6f);
        draw.addRect(cx - viewWidth / 2f * scale, cy - viewHeight / 2f * scale, cx + viewWidth / 2f * scale,
                cy + viewHeight / 2f * scale, viewColor, 0f, 0, 1f);
        int marker = ImGui.colorConvertFloat4ToU32(1f, 1f, 1f, 0.7f);
        float mx = cx + x * scale;
        float my = cy - y * scale;
        draw.addLine(mx - 6f, my, mx + 6f, my, marker);
        draw.addLine(mx, my - 6f, mx, my + 6f, marker);
        draw.popClipRect();
    }

    /** Zoom in screen pixels per world unit (0 = fit the game's view). */
    public float zoom() {
        return zoom;
    }

    /** The emitter's position in world units. */
    public float[] position() {
        return new float[] {x, y};
    }

    private Texture texture(String imageName) {
        Texture t = textures.get(imageName);
        if (t != null) {
            return t;
        }
        Path file = folder == null ? null : folder.resolve(imageName);
        if (file != null && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            try {
                t = new Texture(Gdx.files.absolute(file.toString()), false);
            } catch (RuntimeException e) {
                LOG.warn("Particle image " + file + " could not be read: " + e.getMessage());
                t = placeholder();
            }
        } else {
            t = placeholder();
        }
        textures.put(imageName, t);
        return t;
    }

    private Texture placeholder() {
        if (placeholder == null) {
            Pixmap p = new Pixmap(4, 4, Pixmap.Format.RGBA8888);
            p.setColor(1f, 0f, 1f, 1f);
            p.fill();
            placeholder = new Texture(p);
            p.dispose();
        }
        return placeholder;
    }

    @Override
    public void dispose() {
        reloadImages();
        if (placeholder != null) {
            placeholder.dispose();
            placeholder = null;
        }
        effect = null;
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
