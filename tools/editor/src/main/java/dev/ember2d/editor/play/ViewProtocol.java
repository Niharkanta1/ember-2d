package dev.ember2d.editor.play;

import java.io.DataOutputStream;
import java.io.IOException;

/**
 * The game view channel's binary messages (F-071), big-endian; the same as the dev tools'
 * {@code dev.ember2d.devtools.internal.ViewProtocol} (the editor does not depend on that module).
 *
 * <p>The game connects to the editor's loopback port from {@code EMBER_EDITOR_VIEW} ({@code <port>:<token>[:docked|
 * :window]}) and sends a hello: {@code int MAGIC, int VERSION, int tokenLength, token bytes (UTF-8)}. Then:
 * <ul>
 *   <li>game to editor: {@code 'F' int width, int height, long sequence, width*height*4 bytes} - one frame, RGBA,
 *       rows bottom-up;</li>
 *   <li>editor to game: {@code 'S' int w, int h} back-buffer size; {@code 'D' byte docked}; {@code 'K' int key, int
 *       scancode, int action, int mods} (GLFW codes); {@code 'C' int codepoint}; {@code 'M' float x, float y} cursor in
 *       back-buffer pixels from the top left; {@code 'B' int button, int action, int mods}; {@code 'W' float dx,
 *       float dy} scroll.</li>
 * </ul>
 */
final class ViewProtocol {

    static final String ENVIRONMENT = "EMBER_EDITOR_VIEW";
    static final int MAGIC = 0x454D4256;   // "EMBV"
    static final int VERSION = 1;
    static final int MAX_TOKEN = 256;
    static final int MAX_SIDE = 8192;

    static final byte FRAME = 'F';
    static final byte SIZE = 'S';
    static final byte DOCK = 'D';
    static final byte KEY = 'K';
    static final byte CHAR = 'C';
    static final byte CURSOR = 'M';
    static final byte BUTTON = 'B';
    static final byte SCROLL = 'W';

    private ViewProtocol() {
    }

    static void ints(DataOutputStream out, byte type, int... values) throws IOException {
        out.writeByte(type);
        for (int v : values) {
            out.writeInt(v);
        }
    }

    static void floats(DataOutputStream out, byte type, float a, float b) throws IOException {
        out.writeByte(type);
        out.writeFloat(a);
        out.writeFloat(b);
    }
}
