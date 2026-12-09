package dev.ember2d.devtools.internal;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * A game window without GL for the game view tests (F-071). Its "back buffer" reports what it received: the first
 * ints of every frame (big-endian) are {@link #state()}, so a test on the editor's side can check that forwarded input
 * arrived.
 */
final class FakeGameWindow implements EditorView.Window {

    int width = 64;
    int height = 48;
    boolean visible = true;
    final List<String> events = new ArrayList<>();
    int keys;
    int lastKey;
    int chars;
    int lastChar;
    float cursorX;
    float cursorY;
    int buttons;
    float scrollY;

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public void resize(int w, int h) {
        width = w;
        height = h;
        events.add("resize " + w + "x" + h);
    }

    @Override
    public void setVisible(boolean v) {
        visible = v;
        events.add(v ? "show" : "hide");
    }

    @Override
    public void key(int key, int scancode, int action, int mods) {
        keys++;
        lastKey = key;
        events.add("key " + key + " " + action + " " + mods);
    }

    @Override
    public void character(int codepoint) {
        chars++;
        lastChar = codepoint;
        events.add("char " + codepoint);
    }

    @Override
    public void cursor(float x, float y) {
        cursorX = x;
        cursorY = y;
        events.add("cursor " + x + "," + y);
    }

    @Override
    public void button(int button, int action, int mods) {
        buttons++;
        events.add("button " + button + " " + action);
    }

    @Override
    public void scroll(float dx, float dy) {
        scrollY += dy;
        events.add("scroll " + dx + "," + dy);
    }

    /** keys, lastKey, chars, lastChar, cursorX*100, cursorY*100, buttons, scrollY*100, visible. */
    int[] state() {
        return new int[] {keys, lastKey, chars, lastChar, Math.round(cursorX * 100), Math.round(cursorY * 100),
                buttons, Math.round(scrollY * 100), visible ? 1 : 0};
    }

    @Override
    public void read(ByteBuffer rgba, int w, int h) {
        int start = rgba.position();
        for (int i = 0; i < w * h * 4; i++) {
            rgba.put(start + i, (byte) (i / 4 % 251));
        }
        int[] s = state();
        // big-endian whatever the buffer's order
        for (int i = 0; i < s.length && (i + 1) * 4 <= w * h * 4; i++) {
            rgba.put(start + i * 4, (byte) (s[i] >>> 24)).put(start + i * 4 + 1, (byte) (s[i] >>> 16))
                    .put(start + i * 4 + 2, (byte) (s[i] >>> 8)).put(start + i * 4 + 3, (byte) s[i]);
        }
    }
}
