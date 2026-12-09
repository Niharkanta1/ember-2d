package dev.ember2d.editor.audio;

import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.audio.AudioCategory;
import dev.ember2d.core.Log;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Plays a game's sounds and music in the editor (F-064). One music track at a time, two during a fade, faded with the
 * runtime's linear fade ({@link MusicFadeMath}); sounds overlap, at most {@link #MAX_SOUNDS} at once (the oldest
 * stops). Volumes are master × category, as the game applies them. It owns every libGDX object it makes: sounds other
 * than the selected one are disposed on {@link #select}, a faded-out track when its fade ends, and everything on
 * {@link #dispose}. Without an audio device nothing plays and {@link #available()} is false.
 */
public final class AudioPlayer implements Disposable {

    static final int MAX_SOUNDS = 8;
    private static final Log LOG = Log.get("editor.audio");

    private static final class Playing {
        final String id;
        final AudioBackend.Track track;
        float time;
        float seconds;
        float start;   // the level a fade-out starts from
        boolean in;

        Playing(String id, AudioBackend.Track track) {
            this.id = id;
            this.track = track;
        }

        float level() {
            return in ? MusicFadeMath.fadeIn(time, seconds) : MusicFadeMath.fadeOut(start, time, seconds);
        }
    }

    private record Instance(AudioBackend.Clip clip, long id) {
    }

    private final AudioBackend backend;
    private final Map<AudioCategory, Float> volumes = new EnumMap<>(AudioCategory.class);
    private final Map<String, AudioBackend.Clip> clips = new LinkedHashMap<>();
    private final Deque<Instance> instances = new ArrayDeque<>();
    private Playing current;
    private Playing outgoing;
    private String error;

    public AudioPlayer() {
        this(new AudioBackend.Libgdx());
    }

    AudioPlayer(AudioBackend backend) {
        this.backend = backend;
        for (AudioCategory c : AudioCategory.values()) {
            volumes.put(c, 1f);
        }
    }

    public boolean available() {
        return backend.available();
    }

    /** The last playback failure ("Could not play ..."), or null. */
    public String error() {
        return error;
    }

    public float volume(AudioCategory category) {
        return volumes.get(category);
    }

    public void setVolume(AudioCategory category, float volume) {
        volumes.put(category, Math.max(0f, Math.min(1f, volume)));
        apply();
    }

    private float base(AudioCategory category) {
        return volumes.get(AudioCategory.MASTER) * volumes.get(category);
    }

    /** Plays a sound effect at master × sfx. */
    public void playSound(String id, Path file) {
        if (!available()) {
            return;
        }
        try {
            AudioBackend.Clip clip = clips.get(id);
            if (clip == null) {
                clip = backend.sound(file);
                clips.put(id, clip);
            }
            while (instances.size() >= MAX_SOUNDS) {
                Instance oldest = instances.removeFirst();
                oldest.clip().stop(oldest.id());
            }
            instances.addLast(new Instance(clip, clip.play(base(AudioCategory.SFX))));
            error = null;
        } catch (RuntimeException e) {
            fail(id, e);
        }
    }

    /** Plays music, replacing what plays now at once, fading in over {@code fadeSeconds} (0: full at once). */
    public void playMusic(String id, Path file, float fadeSeconds, boolean loop) {
        stopMusic();
        current = start(id, file, fadeSeconds, loop);
        apply();
    }

    /** Fades from the music playing now to another, as the game's {@code playMusic(id, seconds)} does. */
    public void crossfade(String id, Path file, float seconds, boolean loop) {
        if (current == null) {
            playMusic(id, file, seconds, loop);
            return;
        }
        if (outgoing != null) {
            dispose(outgoing);
        }
        Playing next = start(id, file, seconds, loop);
        if (next == null) {
            return;
        }
        if (seconds <= 0f) {
            dispose(current);
            outgoing = null;
        } else {
            current.start = current.level();
            current.in = false;
            current.time = 0f;
            current.seconds = seconds;
            outgoing = current;
        }
        current = next;
        apply();
    }

    private Playing start(String id, Path file, float seconds, boolean loop) {
        if (!available()) {
            return null;
        }
        try {
            Playing p = new Playing(id, backend.music(file));
            p.in = true;
            p.seconds = seconds;
            p.track.setLooping(loop);
            p.track.setVolume(base(AudioCategory.MUSIC) * p.level());
            p.track.play();
            error = null;
            return p;
        } catch (RuntimeException e) {
            fail(id, e);
            return null;
        }
    }

    /** Advances the fades; a track faded to 0 stops and is disposed. */
    public void update(float delta) {
        if (current != null) {
            current.time += delta;
        }
        if (outgoing != null) {
            outgoing.time += delta;
            if (outgoing.level() <= 0f) {
                dispose(outgoing);
                outgoing = null;
            }
        }
        apply();
    }

    private void apply() {
        float base = base(AudioCategory.MUSIC);
        if (current != null) {
            current.track.setVolume(base * current.level());
        }
        if (outgoing != null) {
            outgoing.track.setVolume(base * outgoing.level());
        }
    }

    /** The music playing or fading in, or null. */
    public String currentMusic() {
        return current == null ? null : current.id;
    }

    /** The music fading out, or null. */
    public String outgoingMusic() {
        return outgoing == null ? null : outgoing.id;
    }

    /** The fade levels of the current and the outgoing track (0 when none). */
    public float[] levels() {
        return new float[] {current == null ? 0f : current.level(), outgoing == null ? 0f : outgoing.level()};
    }

    /** The current track's position in seconds, or 0. */
    public float musicPosition() {
        return current == null ? 0f : current.track.position();
    }

    /** Stops the music at once (no fade) and disposes it. */
    public void stopMusic() {
        if (outgoing != null) {
            dispose(outgoing);
            outgoing = null;
        }
        if (current != null) {
            dispose(current);
            current = null;
        }
    }

    /** Stops every sound and the music. */
    public void stop() {
        for (AudioBackend.Clip c : clips.values()) {
            c.stop();
        }
        instances.clear();
        stopMusic();
    }

    /** A new selection: sounds other than {@code keepId} are disposed (music keeps playing). */
    public void select(String keepId) {
        Iterator<Map.Entry<String, AudioBackend.Clip>> it = clips.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, AudioBackend.Clip> e = it.next();
            if (!e.getKey().equals(keepId)) {
                AudioBackend.Clip clip = e.getValue();
                instances.removeIf(i -> i.clip() == clip);
                clip.dispose();
                it.remove();
            }
        }
    }

    /** Objects held now (tests). */
    int held() {
        return clips.size() + (current == null ? 0 : 1) + (outgoing == null ? 0 : 1);
    }

    private void dispose(Playing p) {
        try {
            p.track.dispose();
        } catch (RuntimeException e) {
            LOG.warn("Could not stop " + p.id + ": " + e.getMessage());
        }
    }

    private void fail(String id, RuntimeException e) {
        error = "Could not play " + id + ": " + e.getMessage();
        LOG.warn(error);
    }

    @Override
    public void dispose() {
        stop();
        for (AudioBackend.Clip c : clips.values()) {
            c.dispose();
        }
        clips.clear();
    }
}
