package dev.ember2d.devtools.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import java.nio.ByteBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWCharCallback;
import org.lwjgl.glfw.GLFWCursorPosCallback;
import org.lwjgl.glfw.GLFWKeyCallback;
import org.lwjgl.glfw.GLFWMouseButtonCallback;
import org.lwjgl.glfw.GLFWScrollCallback;

/**
 * The game's LWJGL3 window for the docked game view (F-071). Forwarded input is delivered by calling the window's
 * installed GLFW callbacks: ImGui's (F1 tools), which pass every event on to libGDX's, so the game's input processors
 * see it as if it were typed into its own window. Create it after the dev tools attached to the window. Render thread.
 */
final class GlfwGameWindow implements EditorView.Window {

    private final long handle;
    private final GLFWKeyCallback key;
    private final GLFWCharCallback character;
    private final GLFWCursorPosCallback cursor;
    private final GLFWMouseButtonCallback button;
    private final GLFWScrollCallback scroll;

    GlfwGameWindow(long handle) {
        this.handle = handle;
        // GLFW returns the installed callback when another is set: read each one and put it back
        key = GLFW.glfwSetKeyCallback(handle, null);
        GLFW.glfwSetKeyCallback(handle, key);
        character = GLFW.glfwSetCharCallback(handle, null);
        GLFW.glfwSetCharCallback(handle, character);
        cursor = GLFW.glfwSetCursorPosCallback(handle, null);
        GLFW.glfwSetCursorPosCallback(handle, cursor);
        button = GLFW.glfwSetMouseButtonCallback(handle, null);
        GLFW.glfwSetMouseButtonCallback(handle, button);
        scroll = GLFW.glfwSetScrollCallback(handle, null);
        GLFW.glfwSetScrollCallback(handle, scroll);
    }

    @Override
    public int width() {
        return Gdx.graphics.getBackBufferWidth();
    }

    @Override
    public int height() {
        return Gdx.graphics.getBackBufferHeight();
    }

    /** Logical window units per back-buffer pixel (1 except on HiDPI screens). */
    private float scale() {
        int back = Gdx.graphics.getBackBufferWidth();
        return back <= 0 ? 1f : (float) Gdx.graphics.getWidth() / back;
    }

    @Override
    public void resize(int width, int height) {
        float s = scale();
        GLFW.glfwSetWindowSize(handle, Math.max(1, Math.round(width * s)), Math.max(1, Math.round(height * s)));
    }

    @Override
    public void setVisible(boolean visible) {
        if (visible) {
            GLFW.glfwShowWindow(handle);
        } else {
            GLFW.glfwHideWindow(handle);
        }
    }

    @Override
    public void key(int code, int scancode, int action, int mods) {
        if (key != null) {
            key.invoke(handle, code, scancode, action, mods);
        }
    }

    @Override
    public void character(int codepoint) {
        if (character != null) {
            character.invoke(handle, codepoint);
        }
    }

    @Override
    public void cursor(float x, float y) {
        if (cursor != null) {
            float s = scale();
            cursor.invoke(handle, x * s, y * s);
        }
    }

    @Override
    public void button(int code, int action, int mods) {
        if (button != null) {
            button.invoke(handle, code, action, mods);
        }
    }

    @Override
    public void scroll(float dx, float dy) {
        if (scroll != null) {
            scroll.invoke(handle, dx, dy);
        }
    }

    @Override
    public void read(ByteBuffer rgba, int width, int height) {
        Gdx.gl.glPixelStorei(GL20.GL_PACK_ALIGNMENT, 1);
        Gdx.gl.glReadPixels(0, 0, width, height, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE, rgba);
    }
}
