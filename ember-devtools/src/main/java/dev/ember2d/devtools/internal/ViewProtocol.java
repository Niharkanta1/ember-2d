package dev.ember2d.devtools.internal;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The game view channel's binary messages (F-071), big-endian, the same in the editor
 * ({@code dev.ember2d.editor.play.ViewProtocol}).
 *
 * <p>The game connects to the editor's loopback port from {@code EMBER_EDITOR_VIEW} ({@code <port>:<token>[:docked|
 * :window]}) and sends a hello: {@code int MAGIC, int VERSION, int tokenLength, token bytes (UTF-8)}. Then:
 * <ul>
 *   <li>game to editor: {@code 'F' int width, int height, long sequence, width*height*4 bytes} - one frame, RGBA,
 *       rows bottom-up as {@code glReadPixels} gives them;</li>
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
    /** Largest frame side; larger sizes are refused. */
    static final int MAX_SIDE = 8192;

    static final byte FRAME = 'F';
    static final byte SIZE = 'S';
    static final byte DOCK = 'D';
    static final byte KEY = 'K';
    static final byte CHAR = 'C';
    static final byte CURSOR = 'M';
    static final byte BUTTON = 'B';
    static final byte SCROLL = 'W';

    /** One editor message: {@code type} and its ints and floats (unused ones are 0). */
    record Message(byte type, int a, int b, int c, int d, float x, float y) {
    }

    private ViewProtocol() {
    }

    static void writeHello(DataOutputStream out, String token) throws IOException {
        byte[] t = token.getBytes(StandardCharsets.UTF_8);
        out.writeInt(MAGIC);
        out.writeInt(VERSION);
        out.writeInt(t.length);
        out.write(t);
        out.flush();
    }

    static void writeFrameHeader(DataOutputStream out, int width, int height, long sequence) throws IOException {
        out.writeByte(FRAME);
        out.writeInt(width);
        out.writeInt(height);
        out.writeLong(sequence);
    }

    /** Reads one editor message; throws on an unknown type or a bad size, so the caller closes the connection. */
    static Message read(DataInputStream in) throws IOException {
        int type = in.read();
        if (type < 0) {
            throw new EOFException();
        }
        return switch ((byte) type) {
            case SIZE -> {
                int w = in.readInt();
                int h = in.readInt();
                if (w < 1 || h < 1 || w > MAX_SIDE || h > MAX_SIDE) {
                    throw new IOException("bad size " + w + "x" + h);
                }
                yield new Message(SIZE, w, h, 0, 0, 0f, 0f);
            }
            case DOCK -> new Message(DOCK, in.readByte() != 0 ? 1 : 0, 0, 0, 0, 0f, 0f);
            case KEY -> new Message(KEY, in.readInt(), in.readInt(), in.readInt(), in.readInt(), 0f, 0f);
            case CHAR -> new Message(CHAR, in.readInt(), 0, 0, 0, 0f, 0f);
            case CURSOR -> new Message(CURSOR, 0, 0, 0, 0, in.readFloat(), in.readFloat());
            case BUTTON -> new Message(BUTTON, in.readInt(), in.readInt(), in.readInt(), 0, 0f, 0f);
            case SCROLL -> new Message(SCROLL, 0, 0, 0, 0, in.readFloat(), in.readFloat());
            default -> throw new IOException("unknown message type " + type);
        };
    }
}
