package dev.ember2d.editor.map;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Base64;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Tiled tile layer data (F-056): global tile ids, flip bits included, decoded from and encoded to the layer's own
 * encoding — CSV, or base64 raw, zlib or gzip. zstd is not in the JDK, so such layers are read-only.
 */
final class TileData {

    private TileData() {
    }

    /** Whether the editor can write this encoding and compression (null = none). */
    static boolean writable(String encoding, String compression) {
        if ("csv".equals(encoding)) {
            return compression == null || compression.isEmpty();
        }
        if ("base64".equals(encoding)) {
            return compression == null || compression.isEmpty() || compression.equals("zlib")
                    || compression.equals("gzip");
        }
        return false;
    }

    /** Decodes CSV text into exactly {@code count} gids. */
    static int[] decodeCsv(String text, int count) throws IOException {
        int[] gids = new int[count];
        int n = 0;
        for (String part : text.split(",")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            if (n >= count) {
                throw new IOException("more tiles than the layer size " + count);
            }
            try {
                gids[n++] = (int) Long.parseLong(t);
            } catch (NumberFormatException e) {
                throw new IOException("bad tile id \"" + t + "\"");
            }
        }
        if (n != count) {
            throw new IOException(n + " tiles for a layer of " + count);
        }
        return gids;
    }

    /** Tiled's CSV: one row per line, rows ending in a comma except the last. No surrounding newlines. */
    static String encodeCsv(int[] gids, int width) {
        StringBuilder sb = new StringBuilder(gids.length * 3);
        for (int i = 0; i < gids.length; i++) {
            sb.append(Integer.toUnsignedString(gids[i]));
            if (i < gids.length - 1) {
                sb.append(',');
                if ((i + 1) % width == 0) {
                    sb.append('\n');
                }
            }
        }
        return sb.toString();
    }

    static int[] decodeBase64(String text, String compression, int count) throws IOException {
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(text.trim());
        } catch (IllegalArgumentException e) {
            throw new IOException("bad base64 data: " + e.getMessage());
        }
        if (compression != null && !compression.isEmpty()) {
            try (InputStream in = switch (compression) {
                case "zlib" -> new InflaterInputStream(new ByteArrayInputStream(raw));
                case "gzip" -> new GZIPInputStream(new ByteArrayInputStream(raw));
                default -> throw new IOException("compression \"" + compression + "\" is not supported");
            }) {
                raw = in.readAllBytes();
            }
        }
        if (raw.length != count * 4) {
            throw new IOException((raw.length / 4) + " tiles for a layer of " + count);
        }
        int[] gids = new int[count];
        for (int i = 0; i < count; i++) {
            int b = i * 4;
            gids[i] = (raw[b] & 0xff) | (raw[b + 1] & 0xff) << 8 | (raw[b + 2] & 0xff) << 16 | (raw[b + 3] & 0xff) << 24;
        }
        return gids;
    }

    static String encodeBase64(int[] gids, String compression) {
        byte[] raw = new byte[gids.length * 4];
        for (int i = 0; i < gids.length; i++) {
            int g = gids[i];
            raw[i * 4] = (byte) g;
            raw[i * 4 + 1] = (byte) (g >>> 8);
            raw[i * 4 + 2] = (byte) (g >>> 16);
            raw[i * 4 + 3] = (byte) (g >>> 24);
        }
        if (compression != null && !compression.isEmpty()) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (OutputStream out = compression.equals("gzip") ? new GZIPOutputStream(bytes)
                    : new DeflaterOutputStream(bytes)) {
                out.write(raw);
            } catch (IOException e) {
                throw new IllegalStateException(e);   // in-memory streams do not fail
            }
            raw = bytes.toByteArray();
        }
        return Base64.getEncoder().encodeToString(raw);
    }

    /** Keeps the whitespace around the original text: {@code original}'s leading and trailing blanks around {@code core}. */
    static String keepPadding(String original, String core) {
        int start = 0;
        while (start < original.length() && Character.isWhitespace(original.charAt(start))) {
            start++;
        }
        int end = original.length();
        while (end > start && Character.isWhitespace(original.charAt(end - 1))) {
            end--;
        }
        return original.substring(0, start) + core + original.substring(end);
    }
}
