package dev.ember2d.editor.audio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Small audio files built byte by byte for the tests (F-064); the repo has no OGG. */
final class AudioFiles {

    private AudioFiles() {
    }

    /** A WAV with silent data: format tag, channels, rate, bits, and the data size in bytes. */
    static Path wav(Path file, int tag, int channels, int rate, int bits, int dataBytes) throws IOException {
        int block = channels * bits / 8;
        ByteBuffer b = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + dataBytes)
                .put("WAVE".getBytes(StandardCharsets.US_ASCII))
                .put("fmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) tag)
                .putShort((short) channels).putInt(rate).putInt(rate * block).putShort((short) block)
                .putShort((short) bits)
                .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(dataBytes);
        Files.createDirectories(file.getParent());
        Files.write(file, b.array());
        return file;
    }

    /** A 16-bit PCM WAV of {@code seconds}. */
    static Path wav(Path file, int channels, int rate, float seconds) throws IOException {
        return wav(file, 1, channels, rate, 16, Math.round(seconds * rate) * channels * 2);
    }

    /** An Ogg Vorbis file: the identification page, filler, and a last page whose granule is the sample count. */
    static Path ogg(Path file, int channels, int rate, long samples, int filler) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(28 + 30 + filler + 28).order(ByteOrder.LITTLE_ENDIAN);
        page(b, 0L, 30);
        b.put((byte) 1).put("vorbis".getBytes(StandardCharsets.US_ASCII)).putInt(0).put((byte) channels)
                .putInt(rate).putInt(0).putInt(128000).putInt(0).put((byte) 0xB8).put((byte) 1);
        b.put(new byte[filler]);
        page(b, samples, 0);
        Files.createDirectories(file.getParent());
        Files.write(file, b.array());
        return file;
    }

    private static void page(ByteBuffer b, long granule, int packet) {
        b.put("OggS".getBytes(StandardCharsets.US_ASCII)).put((byte) 0).put((byte) (granule == 0 ? 2 : 4))
                .putLong(granule).putInt(1).putInt(0).putInt(0).put((byte) 1).put((byte) packet);
    }
}
