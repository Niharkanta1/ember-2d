package dev.ember2d.editor.play;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.BufferUtils;
import dev.ember2d.editor.ui.Icons;
import dev.ember2d.editor.ui.Theme;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiButtonFlags;
import imgui.flag.ImGuiFocusedFlags;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The Game panel (F-071, decisions 1A and 2A): the docked game's newest frame, letterboxed, and its input. While the
 * panel has focus the editor's keyboard events go to the game ({@link #onKey}, {@link #onChar}, called from the
 * editor's GLFW callbacks); the mouse and wheel go to the game while over the picture. The panel's size becomes the
 * game's back-buffer size. Pop out shows the game's own window; Dock brings it back without a restart.
 */
public final class GameViewPanel {

    /** What the panel needs from the editor. */
    public interface Host {
        /** The running game's view channel, or null when no game runs. */
        GameViewChannel channel();

        /** Whether the game is docked (not popped out). */
        boolean docked();

        void setDocked(boolean docked);

        /** When the game was started ({@link System#nanoTime}), for the "no picture yet" message. */
        long startedNanos();
    }

    /** No frame this long after the start: the panel says so and offers Pop out. */
    static final long NO_FRAME_NANOS = 10_000_000_000L;
    private static final long SIZE_SETTLE_NANOS = 100_000_000L;
    private static final int GLFW_PRESS = 1;
    private static final int GLFW_RELEASE = 0;

    private Texture texture;
    private ByteBuffer upload;
    private int frameWidth;
    private int frameHeight;
    private boolean fit = true;
    private boolean focused;
    private final Set<Integer> heldKeys = new HashSet<>();
    private final boolean[] heldButtons = new boolean[3];
    private float lastX = Float.NaN;
    private float lastY = Float.NaN;
    private int wantWidth;
    private int wantHeight;
    private long wantSince;
    private long fpsWindowStart;
    private int fpsCount;
    private int fps;
    private GameViewChannel forChannel;

    /** Whether keyboard events go to the game: the panel has focus and a docked game is connected. */
    public boolean wantsKeyboard() {
        return focused && forChannel != null && forChannel.connected();
    }

    /** A GLFW key event from the editor's window while {@link #wantsKeyboard}. */
    public void onKey(int key, int scancode, int action, int mods) {
        if (!wantsKeyboard()) {
            return;
        }
        if (action == GLFW_PRESS) {
            heldKeys.add(key);
        } else if (action == GLFW_RELEASE) {
            heldKeys.remove(key);
        }
        forChannel.sendKey(key, scancode, action, mods);
    }

    public void onChar(int codepoint) {
        if (wantsKeyboard()) {
            forChannel.sendChar(codepoint);
        }
    }

    /** Draws the panel's contents (the caller begins and ends the window). */
    public void draw(Host host) {
        GameViewChannel channel = host.channel();
        if (channel != forChannel) {
            releaseInput();
            forChannel = channel;
            frameWidth = 0;
            frameHeight = 0;
            fps = 0;
        }
        boolean nowFocused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        if (focused && !nowFocused) {
            releaseInput();
        }
        focused = nowFocused;
        if (channel == null) {
            ImGui.textDisabled("Press Play (F5) to run the game here. The Play button's Docked / Window choice "
                    + "decides where it shows.");
            return;
        }
        uploadNewest(channel);
        drawToolbar(host, channel);
        if (!host.docked()) {
            ImGui.textDisabled("The game is in its own window. Dock brings it back here.");
            return;
        }
        if (frameWidth == 0) {
            if (channel.state() == GameViewChannel.State.LOST || channel.state() == GameViewChannel.State.CLOSED) {
                ImGui.textDisabled("The game has stopped.");
            } else if (System.nanoTime() - host.startedNanos() > NO_FRAME_NANOS) {
                Theme.warning("No picture from the game after 10 s. It may still be building, or its dev tools are "
                        + "off (they need the LWJGL3 desktop launcher). Pop out shows its own window.");
            } else {
                ImGui.textDisabled(Icons.SPINNER + " Waiting for the game's first frame...");
            }
        }
        drawCanvas(channel);
    }

    private void drawToolbar(Host host, GameViewChannel channel) {
        boolean docked = host.docked();
        if (ImGui.button(docked ? "Pop out" : "Dock")) {
            releaseInput();
            host.setDocked(!docked);
            channel.setDocked(!docked);
        }
        ImGui.setItemTooltip(docked ? "Show the game in its own window" : "Show the game in this panel again");
        if (!docked) {
            return;
        }
        ImGui.sameLine();
        if (ImGui.radioButton("Fit", fit)) {
            fit = true;
        }
        ImGui.sameLine();
        if (ImGui.radioButton("1:1", !fit)) {
            fit = false;
        }
        ImGui.sameLine();
        ImGui.textDisabled(frameWidth == 0 ? "-" : String.format(Locale.ROOT, "%dx%d  %d fps", frameWidth,
                frameHeight, fps));
        if (channel.state() == GameViewChannel.State.LOST) {
            ImGui.sameLine();
            Theme.warning("Disconnected");
        }
        if (wantsKeyboard()) {
            ImGui.sameLine();
            ImGui.textDisabled("Keys go to the game; Shift+F5 stops it");
        }
    }

    private void uploadNewest(GameViewChannel channel) {
        long now = System.nanoTime();
        if (now - fpsWindowStart >= 1_000_000_000L) {
            fps = fpsCount;
            fpsCount = 0;
            fpsWindowStart = now;
        }
        GameViewChannel.Frame f = channel.takeFrame();
        if (f == null) {
            return;
        }
        try {
            fpsCount++;
            if (texture == null || texture.getWidth() != f.width() || texture.getHeight() != f.height()) {
                if (texture != null) {
                    texture.dispose();
                }
                texture = new Texture(f.width(), f.height(), Pixmap.Format.RGBA8888);
                texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            }
            int bytes = f.rgba().length;
            if (upload == null || upload.capacity() < bytes) {
                upload = BufferUtils.newByteBuffer(bytes);
            }
            upload.clear();
            upload.put(f.rgba(), 0, bytes).flip();
            texture.bind();
            Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 1);
            Gdx.gl.glTexSubImage2D(GL20.GL_TEXTURE_2D, 0, 0, 0, f.width(), f.height(), GL20.GL_RGBA,
                    GL20.GL_UNSIGNED_BYTE, upload);
            frameWidth = f.width();
            frameHeight = f.height();
        } finally {
            channel.release(f);
        }
    }

    private void drawCanvas(GameViewChannel channel) {
        ImGuiIO io = ImGui.getIO();
        float availW = Math.max(1f, ImGui.getContentRegionAvailX());
        float availH = Math.max(1f, ImGui.getContentRegionAvailY());
        float density = Math.max(0.5f, io.getDisplayFramebufferScaleX());
        requestSize(channel, Math.round(availW * density), Math.round(availH * density));
        float x0 = ImGui.getCursorScreenPosX();
        float y0 = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##gameViewCanvas", availW, availH, ImGuiButtonFlags.MouseButtonLeft
                | ImGuiButtonFlags.MouseButtonRight | ImGuiButtonFlags.MouseButtonMiddle);
        boolean hovered = ImGui.isItemHovered();
        if (texture == null || frameWidth == 0) {
            return;
        }
        float[] r = imageRect(availW, availH, frameWidth / density, frameHeight / density, fit);
        float ix = x0 + r[0];
        float iy = y0 + r[1];
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.pushClipRect(x0, y0, x0 + availW, y0 + availH, true);
        boolean live = channel.connected();
        int tint = live ? 0xFFFFFFFF : 0xFF808080;
        draw.addImage(texture.getTextureObjectHandle(), ix, iy, ix + r[2], iy + r[3], 0f, 1f, 1f, 0f, tint);
        draw.popClipRect();
        if (!live) {
            return;
        }
        handleMouse(io, channel, hovered, ix, iy, r[2], r[3]);
    }

    /** Where the frame goes in the canvas: {x, y, width, height}; letterboxed when fitting, centred at 1:1. */
    static float[] imageRect(float canvasW, float canvasH, float frameW, float frameH, boolean fit) {
        float scale = fit ? Math.min(canvasW / frameW, canvasH / frameH) : 1f;
        float w = frameW * scale;
        float h = frameH * scale;
        return new float[] {(canvasW - w) / 2f, (canvasH - h) / 2f, w, h};
    }

    /** Game back-buffer pixels for a mouse position over the drawn frame. */
    static float[] toGame(float mouseX, float mouseY, float imageX, float imageY, float imageW, float imageH,
            int frameW, int frameH) {
        return new float[] {(mouseX - imageX) / imageW * frameW, (mouseY - imageY) / imageH * frameH};
    }

    private void handleMouse(ImGuiIO io, GameViewChannel channel, boolean hovered, float ix, float iy, float iw,
            float ih) {
        boolean anyHeld = heldButtons[0] || heldButtons[1] || heldButtons[2];
        if (!hovered && !anyHeld) {
            return;
        }
        float[] g = toGame(io.getMousePosX(), io.getMousePosY(), ix, iy, iw, ih, frameWidth, frameHeight);
        if (g[0] != lastX || g[1] != lastY) {
            channel.sendCursor(g[0], g[1]);
            lastX = g[0];
            lastY = g[1];
        }
        int mods = mods(io);
        for (int b = 0; b < 3; b++) {
            boolean down = io.getMouseDown(b);
            if (!heldButtons[b] && down && hovered && ImGui.isMouseClicked(b)) {
                heldButtons[b] = true;
                channel.sendButton(b, GLFW_PRESS, mods);
            } else if (heldButtons[b] && !down) {
                heldButtons[b] = false;
                channel.sendButton(b, GLFW_RELEASE, mods);
            }
        }
        if (hovered && (io.getMouseWheel() != 0f || io.getMouseWheelH() != 0f)) {
            channel.sendScroll(io.getMouseWheelH(), io.getMouseWheel());
        }
    }

    /** GLFW modifier bits: shift 1, control 2, alt 4, super 8. */
    static int mods(ImGuiIO io) {
        return (io.getKeyShift() ? 1 : 0) | (io.getKeyCtrl() ? 2 : 0) | (io.getKeyAlt() ? 4 : 0)
                | (io.getKeySuper() ? 8 : 0);
    }

    /** Sends the canvas size once it has been the same for a moment (dragging a dock splitter sends one size). */
    private void requestSize(GameViewChannel channel, int w, int h) {
        long now = System.nanoTime();
        if (w != wantWidth || h != wantHeight) {
            wantWidth = w;
            wantHeight = h;
            wantSince = now;
            return;
        }
        if (now - wantSince >= SIZE_SETTLE_NANOS) {
            channel.sendSize(w, h);   // sent only when it changed
        }
    }

    /** Releases keys and buttons the game still thinks are held (focus lost, pop out, a new game). */
    private void releaseInput() {
        GameViewChannel c = forChannel;
        if (c != null && c.connected()) {
            for (int key : heldKeys) {
                c.sendKey(key, 0, GLFW_RELEASE, 0);
            }
            for (int b = 0; b < 3; b++) {
                if (heldButtons[b]) {
                    c.sendButton(b, GLFW_RELEASE, 0);
                }
            }
        }
        heldKeys.clear();
        java.util.Arrays.fill(heldButtons, false);
        lastX = Float.NaN;
        lastY = Float.NaN;
    }

    /** Frees the texture (Stop, editor exit). */
    public void dispose() {
        if (texture != null) {
            texture.dispose();
            texture = null;
        }
        frameWidth = 0;
        frameHeight = 0;
        forChannel = null;
    }
}
