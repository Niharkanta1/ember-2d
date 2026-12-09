package dev.ember2d.kit.procgen.state;

/** 16 hex digits for longs in saves and map properties ({@code Long.parseUnsignedLong} is missing on Android 6). */
final class Hex {

    private Hex() {
    }

    static String of(long value) {
        String s = Long.toHexString(value);
        return "0000000000000000".substring(s.length()) + s;
    }

    /** @throws IllegalArgumentException for anything but 1 to 16 hex digits */
    static long parse(String text, String key) {
        if (text == null || text.isEmpty() || text.length() > 16) {
            throw new IllegalArgumentException(key + ": 16 hex digits expected (was " + text + ")");
        }
        try {
            if (text.length() <= 8) {
                return Long.parseLong(text, 16);
            }
            int split = text.length() - 8;
            return (Long.parseLong(text.substring(0, split), 16) << 32) | Long.parseLong(text.substring(split), 16);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + ": 16 hex digits expected (was " + text + ")");
        }
    }
}
