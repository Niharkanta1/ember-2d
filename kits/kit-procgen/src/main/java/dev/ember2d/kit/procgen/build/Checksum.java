package dev.ember2d.kit.procgen.build;

import dev.ember2d.core.PublicApi;

/** FNV-1a 64-bit over ints and strings, for level checksums (F-040): the same level gives the same number everywhere. */
@PublicApi
public final class Checksum {

    public static final long START = 0xCBF29CE484222325L;
    private static final long PRIME = 0x100000001B3L;

    private Checksum() {
    }

    public static long add(long h, int value) {
        for (int i = 0; i < 4; i++) {
            h ^= (value >>> (i * 8)) & 0xFF;
            h *= PRIME;
        }
        return h;
    }

    public static long add(long h, String text) {
        if (text == null) {
            return add(h, -1);
        }
        for (int i = 0; i < text.length(); i++) {
            h = add(h, text.charAt(i));
        }
        return add(h, text.length());
    }

    /** As 16 hex digits. */
    public static String hex(long h) {
        String s = Long.toHexString(h);
        return "0000000000000000".substring(s.length()) + s;
    }
}
