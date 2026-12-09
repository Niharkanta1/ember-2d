package dev.ember2d.editor.audio;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Reads audio headers cheaply (F-064, decision 2A): WAV {@code fmt }/{@code data} chunks; OGG Vorbis's
 * identification header (rate, channels) and the last page's granule position (sample count); MP3 by name only.
 * Reads at most {@link #WINDOW} bytes at each end of a file; never decodes audio.
 */
public final class AudioHeaders {

    static final int WINDOW = 64 * 1024;

    private AudioHeaders() {
    }

    public static AudioInfo read(Path file) throws IOException {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
            long length = in.length();
            byte[] head = new byte[(int) Math.min(WINDOW, length)];
            in.readFully(head);
            return switch (ext) {
                case "wav" -> wav(head);
                case "ogg" -> {
                    long tailStart = Math.max(0, length - WINDOW);
                    byte[] tail = new byte[(int) (length - tailStart)];
                    in.seek(tailStart);
                    in.readFully(tail);
                    yield ogg(head, tail);
                }
                case "mp3" -> new AudioInfo("MP3", 0, 0, 0, null);
                default -> throw new IOException("not a WAV, OGG or MP3 file");
            };
        }
    }

    static AudioInfo wav(byte[] b) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        if (b.length < 12 || !ascii(b, 0, "RIFF") || !ascii(b, 8, "WAVE")) {
            throw new IOException("not a RIFF/WAVE file");
        }
        int pos = 12;
        int tag = -1;
        int channels = 0;
        int rate = 0;
        int byteRate = 0;
        int bits = 0;
        while (pos + 8 <= b.length) {
            String id = new String(b, pos, 4, StandardCharsets.US_ASCII);
            long size = buf.getInt(pos + 4) & 0xFFFFFFFFL;
            if (id.equals("fmt ") && pos + 24 <= b.length) {
                tag = buf.getShort(pos + 8) & 0xFFFF;
                channels = buf.getShort(pos + 10) & 0xFFFF;
                rate = buf.getInt(pos + 12);
                byteRate = buf.getInt(pos + 16);
                bits = buf.getShort(pos + 22) & 0xFFFF;
                if (tag == 0xFFFE && size >= 40 && pos + 34 <= b.length) {
                    tag = buf.getShort(pos + 32) & 0xFFFF;   // WAVE_FORMAT_EXTENSIBLE: the sub-format
                }
            } else if (id.equals("data")) {
                if (tag < 0) {
                    throw new IOException("the data chunk comes before the fmt chunk");
                }
                Float seconds = byteRate > 0 ? (float) (size / (double) byteRate) : null;
                return new AudioInfo(wavFormat(tag), rate, channels, bits, seconds);
            }
            pos += 8 + (int) Math.min(size + (size & 1), Integer.MAX_VALUE - pos - 8);
        }
        throw new IOException(tag < 0 ? "no fmt chunk" : "no data chunk in the first " + WINDOW / 1024 + " KB");
    }

    private static String wavFormat(int tag) {
        return switch (tag) {
            case 1 -> "WAV PCM";
            case 3 -> "WAV float";
            default -> String.format(Locale.ROOT, "WAV (format 0x%04X)", tag);
        };
    }

    static AudioInfo ogg(byte[] head, byte[] tail) throws IOException {
        if (head.length < 28 || !ascii(head, 0, "OggS")) {
            throw new IOException("not an Ogg file");
        }
        int segments = head[26] & 0xFF;
        int packet = 27 + segments;
        if (packet + 16 > head.length || head[packet] != 1 || !ascii(head, packet + 1, "vorbis")) {
            throw new IOException("not an Ogg Vorbis file");
        }
        ByteBuffer buf = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
        int channels = head[packet + 11] & 0xFF;
        int rate = buf.getInt(packet + 12);
        Float seconds = null;
        for (int i = tail.length - 14; i >= 0; i--) {
            if (ascii(tail, i, "OggS")) {
                long granule = ByteBuffer.wrap(tail, i + 6, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
                if (granule >= 0 && rate > 0) {
                    seconds = (float) (granule / (double) rate);
                }
                break;
            }
        }
        return new AudioInfo("OGG Vorbis", rate, channels, 0, seconds);
    }

    private static boolean ascii(byte[] b, int at, String s) {
        if (at < 0 || at + s.length() > b.length) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (b[at + i] != s.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
