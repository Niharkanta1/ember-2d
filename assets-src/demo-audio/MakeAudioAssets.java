import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/**
 * Generates the audio demo's sounds and music (F-064, I-1373): original synthesized tones, CC0. Run from the
 * repository root: {@code java assets-src/demo-audio/MakeAudioAssets.java}
 *
 * <ul>
 *   <li>music/calm.wav: an 8 s loop, a slow C major arpeggio over a soft bass.</li>
 *   <li>music/storm.wav: an 8 s loop, a faster A minor arpeggio with low rumbling noise.</li>
 *   <li>sfx/blip.wav, chime.wav, thud.wav: a short square blip, a bell-like chime and a low thud.</li>
 * </ul>
 * All mono 16-bit PCM WAV at 22050 Hz, as the other demos. Each loop is a whole number of notes and fades in and
 * out over 20 ms at its ends, so it loops without a click.
 */
public final class MakeAudioAssets {

    static final Path OUT = Path.of("demos/demo-audio/core/assets");
    static final int RATE = 22050;

    public static void main(String[] args) throws IOException {
        Files.createDirectories(OUT.resolve("music"));
        Files.createDirectories(OUT.resolve("sfx"));
        write("music/calm.wav", arpeggio(new double[] {261.63, 329.63, 392.00, 523.25, 392.00, 329.63, 261.63, 196.00},
                0.5, 130.81, 0.0, 8.0));
        write("music/storm.wav", arpeggio(new double[] {220.00, 261.63, 329.63, 440.00, 329.63, 261.63, 246.94, 207.65},
                0.25, 110.00, 0.18, 8.0));
        write("sfx/blip.wav", blip());
        write("sfx/chime.wav", chime());
        write("sfx/thud.wav", thud());
    }

    /** Notes of {@code noteSeconds}, repeated over {@code seconds}, a sine bass, and optional noise. */
    static float[] arpeggio(double[] notes, double noteSeconds, double bass, double noise, double seconds) {
        int n = (int) Math.round(seconds * RATE);
        float[] out = new float[n];
        int perNote = (int) Math.round(noteSeconds * RATE);
        Random random = new Random(64);
        double rumble = 0;
        for (int i = 0; i < n; i++) {
            int note = (i / perNote) % notes.length;
            int inNote = i % perNote;
            double t = inNote / (double) RATE;
            double env = Math.min(1.0, inNote / (0.01 * RATE)) * Math.exp(-3.0 * t / noteSeconds);
            double f = notes[note];
            double lead = Math.sin(2 * Math.PI * f * t) * 0.6 + Math.sin(2 * Math.PI * 2 * f * t) * 0.15;
            double b = Math.sin(2 * Math.PI * bass * i / RATE) * 0.25;
            rumble = rumble * 0.995 + (random.nextDouble() * 2 - 1) * 0.005;
            out[i] = (float) (lead * env * 0.5 + b * 0.5 + rumble * noise * 20);
        }
        // fade the bass over the last and first 20 ms so the loop point has no step
        int edge = (int) (0.02 * RATE);
        for (int i = 0; i < edge; i++) {
            float k = i / (float) edge;
            out[i] *= k;
            out[n - 1 - i] *= k;
        }
        return out;
    }

    static float[] blip() {
        int n = (int) (0.12 * RATE);
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double f = 880 + 440 * t / 0.12;
            double sq = Math.sin(2 * Math.PI * f * t) >= 0 ? 1 : -1;
            out[i] = (float) (sq * 0.25 * (1 - t / 0.12));
        }
        return out;
    }

    static float[] chime() {
        int n = (int) (0.8 * RATE);
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double env = Math.min(1.0, t / 0.005) * Math.exp(-5 * t);
            out[i] = (float) ((Math.sin(2 * Math.PI * 1046.5 * t) * 0.5 + Math.sin(2 * Math.PI * 2637.0 * t) * 0.2
                    + Math.sin(2 * Math.PI * 1568.0 * t) * 0.2) * env * 0.6);
        }
        return out;
    }

    static float[] thud() {
        int n = (int) (0.3 * RATE);
        float[] out = new float[n];
        Random random = new Random(7);
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE;
            double f = 120 - 70 * t / 0.3;
            double env = Math.exp(-12 * t);
            out[i] = (float) ((Math.sin(2 * Math.PI * f * t) * 0.8 + (random.nextDouble() * 2 - 1) * 0.15
                    * Math.exp(-40 * t)) * env * 0.8);
        }
        return out;
    }

    static void write(String path, float[] samples) throws IOException {
        int data = samples.length * 2;
        ByteBuffer b = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + data).put("WAVE".getBytes())
                .put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1).putInt(RATE)
                .putInt(RATE * 2).putShort((short) 2).putShort((short) 16)
                .put("data".getBytes()).putInt(data);
        for (float s : samples) {
            b.putShort((short) Math.round(Math.max(-1f, Math.min(1f, s)) * 32767));
        }
        Files.write(OUT.resolve(path), b.array());
        System.out.println("wrote " + path + " (" + samples.length / (float) RATE + " s)");
    }
}
