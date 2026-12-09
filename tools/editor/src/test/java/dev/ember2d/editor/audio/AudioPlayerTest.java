package dev.ember2d.editor.audio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember2d.audio.AudioCategory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The editor's audio player over a fake backend (F-064): volumes, fades, the sound limit and disposal. */
class AudioPlayerTest {

    static final class Fake implements AudioBackend {
        boolean device = true;
        final List<FakeTrack> tracks = new ArrayList<>();
        final List<FakeClip> clips = new ArrayList<>();

        @Override
        public boolean available() {
            return device;
        }

        @Override
        public Track music(Path file) {
            if (file.toString().contains("broken")) {
                throw new IllegalStateException("cannot decode");
            }
            FakeTrack t = new FakeTrack();
            tracks.add(t);
            return t;
        }

        @Override
        public Clip sound(Path file) {
            FakeClip c = new FakeClip();
            clips.add(c);
            return c;
        }

        int live() {
            return (int) (tracks.stream().filter(t -> !t.disposed).count() + clips.stream().filter(c -> !c.disposed)
                    .count());
        }
    }

    static final class FakeTrack implements AudioBackend.Track {
        float volume = -1f;
        boolean playing;
        boolean loop;
        boolean disposed;

        @Override
        public void play() {
            playing = true;
        }

        @Override
        public void stop() {
            playing = false;
        }

        @Override
        public void setVolume(float v) {
            volume = v;
        }

        @Override
        public void setLooping(boolean l) {
            loop = l;
        }

        @Override
        public boolean playing() {
            return playing;
        }

        @Override
        public float position() {
            return 1.5f;
        }

        @Override
        public void dispose() {
            playing = false;
            disposed = true;
        }
    }

    static final class FakeClip implements AudioBackend.Clip {
        final List<Float> plays = new ArrayList<>();
        final List<Long> stopped = new ArrayList<>();
        boolean disposed;

        @Override
        public long play(float volume) {
            plays.add(volume);
            return plays.size();
        }

        @Override
        public void stop(long instance) {
            stopped.add(instance);
        }

        @Override
        public void stop() {
        }

        @Override
        public void dispose() {
            disposed = true;
        }
    }

    final Fake fake = new Fake();
    final AudioPlayer player = new AudioPlayer(fake);
    static final Path FILE = Path.of("a.wav");

    @Test
    void musicFadesInAtMasterTimesMusicAndLoops() {
        player.setVolume(AudioCategory.MASTER, 0.5f);
        player.setVolume(AudioCategory.MUSIC, 0.8f);
        player.playMusic("music.calm", FILE, 2f, true);
        FakeTrack t = fake.tracks.get(0);
        assertThat(t.playing).isTrue();
        assertThat(t.loop).isTrue();
        assertThat(t.volume).isZero();
        player.update(1f);
        assertThat(t.volume).isCloseTo(0.4f * 0.5f, within(1e-6f));
        player.update(5f);
        assertThat(t.volume).isCloseTo(0.4f, within(1e-6f));
        assertThat(player.musicPosition()).isEqualTo(1.5f);
    }

    @Test
    void aCrossfadeFallsAndRisesTogetherThenDisposesTheOldTrack() {
        player.playMusic("music.calm", FILE, 0f, true);
        player.crossfade("music.storm", FILE, 2f, true);
        FakeTrack calm = fake.tracks.get(0);
        FakeTrack storm = fake.tracks.get(1);
        player.update(0.5f);
        assertThat(player.levels()).containsExactly(0.25f, 0.75f);
        assertThat(player.currentMusic()).isEqualTo("music.storm");
        assertThat(player.outgoingMusic()).isEqualTo("music.calm");
        assertThat(calm.volume).isCloseTo(0.75f, within(1e-6f));
        player.update(2f);
        assertThat(calm.disposed).isTrue();
        assertThat(player.outgoingMusic()).isNull();
        assertThat(storm.volume).isEqualTo(1f);
        player.crossfade("music.calm", FILE, 0f, true);
        assertThat(storm.disposed).as("0 s switches at once").isTrue();
    }

    @Test
    void soundsOverlapUpToEightAtSfxVolume() {
        player.setVolume(AudioCategory.SFX, 0.5f);
        for (int i = 0; i < 10; i++) {
            player.playSound("sfx.blip", FILE);
        }
        FakeClip clip = fake.clips.get(0);
        assertThat(fake.clips).hasSize(1);
        assertThat(clip.plays).hasSize(10).allMatch(v -> v == 0.5f);
        assertThat(clip.stopped).containsExactly(1L, 2L);
    }

    @Test
    void nothingLeaksAfterTwentySelectionsAndDispose() {
        for (int i = 0; i < 20; i++) {
            player.select("sfx." + i);
            player.playSound("sfx." + i, FILE);
            if (i % 3 == 0) {
                player.crossfade("music." + i, FILE, 1f, true);
                player.update(0.4f);
            }
        }
        assertThat(player.held()).isLessThanOrEqualTo(3);
        assertThat(fake.live()).isEqualTo(player.held());
        player.dispose();
        assertThat(fake.live()).isZero();
    }

    @Test
    void withoutADeviceNothingPlaysAndAFailureIsReported() {
        player.playMusic("music.broken", Path.of("broken.ogg"), 0f, true);
        assertThat(player.error()).isEqualTo("Could not play music.broken: cannot decode");
        assertThat(player.currentMusic()).isNull();
        fake.device = false;
        assertThat(player.available()).isFalse();
        player.playSound("sfx.blip", FILE);
        player.playMusic("music.calm", FILE, 1f, true);
        assertThat(fake.clips).isEmpty();
        assertThat(fake.tracks).isEmpty();
    }
}
