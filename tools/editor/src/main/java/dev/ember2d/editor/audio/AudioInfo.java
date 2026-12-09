package dev.ember2d.editor.audio;

import java.util.Locale;

/**
 * What an audio file's header says (F-064).
 *
 * @param format "WAV PCM", "WAV float", "WAV (format 0x0055)", "OGG Vorbis" or "MP3"
 * @param sampleRate samples per second, 0 when unknown
 * @param channels 1 or 2, 0 when unknown
 * @param bits bits per sample of a WAV, 0 otherwise
 * @param seconds the length, or null when the header does not tell it cheaply
 */
public record AudioInfo(String format, int sampleRate, int channels, int bits, Float seconds) {

    /** Whether this is a WAV libGDX can read: PCM, 8 or 16 bits. Other formats answer true. */
    public boolean playableWav() {
        return !format.startsWith("WAV") || format.equals("WAV PCM") && (bits == 8 || bits == 16);
    }

    /** The size once decoded to 16-bit samples (what Android's SoundPool holds), or null when unknown. */
    public Long decodedBytes() {
        if (seconds == null || sampleRate <= 0 || channels <= 0) {
            return null;
        }
        return (long) Math.ceil(seconds * sampleRate * channels * 2.0);
    }

    /** "WAV PCM 16-bit, mono, 22050 Hz, 2.75 s". */
    public String describe() {
        StringBuilder sb = new StringBuilder(format);
        if (bits > 0) {
            sb.append(' ').append(bits).append("-bit");
        }
        if (channels > 0) {
            sb.append(", ").append(channels == 1 ? "mono" : channels == 2 ? "stereo" : channels + " channels");
        }
        if (sampleRate > 0) {
            sb.append(", ").append(sampleRate).append(" Hz");
        }
        sb.append(", ").append(seconds(seconds));
        return sb.toString();
    }

    /** "2.75 s", or "-" when unknown. */
    public static String seconds(Float seconds) {
        return seconds == null ? "-" : String.format(Locale.ROOT, "%.2f s", seconds);
    }
}
