package dev.ember2d.editor.audio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Audio headers read without decoding (F-064, decision 2A). */
class AudioHeadersTest {

    static final Path DEMOS = Path.of("../../demos").toAbsolutePath().normalize();

    @TempDir
    Path temp;

    @Test
    void everyDemoWavReadsItsFormatAndLengthFromTheDataChunk() throws IOException {
        List<Path> wavs;
        try (Stream<Path> s = Files.walk(DEMOS)) {
            wavs = s.filter(p -> p.toString().endsWith(".wav") && p.toString().contains("core" + java.io.File.separator
                    + "assets")).toList();
        }
        assertThat(wavs).hasSizeGreaterThan(50);
        for (Path w : wavs) {
            AudioInfo info = AudioHeaders.read(w);
            assertThat(info.format()).as(w.toString()).isEqualTo("WAV PCM");
            assertThat(info.playableWav()).isTrue();
            assertThat(info.seconds()).isCloseTo((Files.size(w) - 44) / (float) (info.sampleRate() * info.channels()
                    * info.bits() / 8), within(0.01f));
        }
        AudioInfo level = AudioHeaders.read(DEMOS.resolve("demo-platformer/core/assets/music/level.wav"));
        assertThat(level.describe()).isEqualTo("WAV PCM 16-bit, mono, 22050 Hz, 16.00 s");
    }

    @Test
    void wavFormatsLibgdxCannotPlayAreRecognised() throws IOException {
        assertThat(AudioHeaders.read(AudioFiles.wav(temp.resolve("f.wav"), 3, 2, 44100, 32, 8 * 44100))).satisfies(
                i -> {
                    assertThat(i.format()).isEqualTo("WAV float");
                    assertThat(i.playableWav()).isFalse();
                    assertThat(i.seconds()).isCloseTo(1f, within(0.001f));
                });
        AudioInfo deep = AudioHeaders.read(AudioFiles.wav(temp.resolve("d.wav"), 1, 1, 48000, 24, 3 * 48000));
        assertThat(deep.playableWav()).isFalse();
        AudioInfo adpcm = AudioHeaders.read(AudioFiles.wav(temp.resolve("a.wav"), 0x11, 1, 22050, 4, 100));
        assertThat(adpcm.format()).isEqualTo("WAV (format 0x0011)");
        AudioInfo stereo = AudioHeaders.read(AudioFiles.wav(temp.resolve("s.wav"), 2, 44100, 30f));
        assertThat(stereo.decodedBytes()).isEqualTo(30L * 44100 * 2 * 2);
    }

    @Test
    void oggReadsRateAndChannelsFromTheFirstPageAndLengthFromTheLastGranule() throws IOException {
        AudioInfo info = AudioHeaders.read(AudioFiles.ogg(temp.resolve("m.ogg"), 2, 44100, 44100L * 90, 200_000));
        assertThat(info.format()).isEqualTo("OGG Vorbis");
        assertThat(info.channels()).isEqualTo(2);
        assertThat(info.sampleRate()).isEqualTo(44100);
        assertThat(info.seconds()).isCloseTo(90f, within(0.001f));
        assertThat(info.describe()).isEqualTo("OGG Vorbis, stereo, 44100 Hz, 90.00 s");
    }

    @Test
    void mp3IsNamedOnlyAndOtherFilesFail() throws IOException {
        Path mp3 = Files.write(temp.resolve("x.mp3"), new byte[] {(byte) 0xFF, (byte) 0xFB, 0, 0});
        assertThat(AudioHeaders.read(mp3).seconds()).isNull();
        assertThat(AudioHeaders.read(mp3).describe()).isEqualTo("MP3, -");
        Path notWav = Files.writeString(temp.resolve("bad.wav"), "hello there");
        assertThatThrownBy(() -> AudioHeaders.read(notWav)).hasMessageContaining("RIFF");
        Path flac = Files.writeString(temp.resolve("x.flac"), "fLaC");
        assertThatThrownBy(() -> AudioHeaders.read(flac)).hasMessageContaining("not a WAV, OGG or MP3");
    }
}
