package dev.ember2d.editor.audio;

import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import java.nio.file.Path;

/** What {@link AudioPlayer} plays through: libGDX's audio in the editor, a fake in tests (F-064). */
interface AudioBackend {

    /** Whether there is an audio device. */
    boolean available();

    Track music(Path file);

    Clip sound(Path file);

    /** A streamed music track. */
    interface Track {
        void play();

        void stop();

        void setVolume(float volume);

        void setLooping(boolean loop);

        boolean playing();

        float position();

        void dispose();
    }

    /** A sound loaded into memory; plays overlapping instances. */
    interface Clip {
        long play(float volume);

        void stop(long instance);

        void stop();

        void dispose();
    }

    /** libGDX's {@code Gdx.audio}; unavailable when the editor started without an audio device. */
    final class Libgdx implements AudioBackend {

        @Override
        public boolean available() {
            return com.badlogic.gdx.Gdx.audio != null && com.badlogic.gdx.Gdx.files != null;
        }

        @Override
        public Track music(Path file) {
            Music m = com.badlogic.gdx.Gdx.audio.newMusic(com.badlogic.gdx.Gdx.files.absolute(file.toString()));
            return new Track() {
                @Override
                public void play() {
                    m.play();
                }

                @Override
                public void stop() {
                    m.stop();
                }

                @Override
                public void setVolume(float volume) {
                    m.setVolume(volume);
                }

                @Override
                public void setLooping(boolean loop) {
                    m.setLooping(loop);
                }

                @Override
                public boolean playing() {
                    return m.isPlaying();
                }

                @Override
                public float position() {
                    return m.getPosition();
                }

                @Override
                public void dispose() {
                    m.stop();
                    m.dispose();
                }
            };
        }

        @Override
        public Clip sound(Path file) {
            Sound s = com.badlogic.gdx.Gdx.audio.newSound(com.badlogic.gdx.Gdx.files.absolute(file.toString()));
            return new Clip() {
                @Override
                public long play(float volume) {
                    return s.play(volume);
                }

                @Override
                public void stop(long instance) {
                    s.stop(instance);
                }

                @Override
                public void stop() {
                    s.stop();
                }

                @Override
                public void dispose() {
                    s.stop();
                    s.dispose();
                }
            };
        }
    }
}
