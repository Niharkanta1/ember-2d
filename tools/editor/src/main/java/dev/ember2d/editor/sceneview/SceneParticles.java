package dev.ember2d.editor.sceneview;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.ParticleEffect;
import dev.ember2d.assets.FolderAssets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The Scene View's particles (F-061, decision 3A): one looping effect per {@code ParticleSource} entity, loaded through
 * the game's own asset loader ({@code particle} assets, images beside the {@code .p} file) and scaled by
 * {@code 1 / pixelsPerUnit} as the runtime's {@code Particles} scales its prototypes, at the entity's position plus
 * the source's offset. Effects are drawn above the scene: the particle layer is a constructor argument in game code,
 * not scene data.
 */
final class SceneParticles {

    /** One {@code ParticleSource}: the effect's asset ID and where it plays (world units). */
    record Item(String entityId, String effectId, float x, float y) {
    }

    /** At most this many effects play (the runtime's pool size per effect). */
    static final int MAX_EFFECTS = 64;

    private record Running(String effectId, ParticleEffect effect) {
    }

    private final Map<String, Running> running = new LinkedHashMap<>();
    private Object builtKey;
    private List<String> problems = List.of();

    /**
     * Matches the running effects to the scene: effects start for new sources and stop for removed ones; moved
     * sources move. {@code assetsVersion} changes when the assets were loaded again (their textures are new).
     */
    void sync(List<Item> items, FolderAssets assets, float pixelsPerUnit, int assetsVersion) {
        List<String> ids = new ArrayList<>();
        for (Item item : items) {
            ids.add(item.entityId() + "=" + item.effectId());
        }
        Object key = List.of(ids, assets == null ? "" : assets, pixelsPerUnit, assetsVersion);
        if (!key.equals(builtKey)) {
            rebuild(items, assets, pixelsPerUnit);
            builtKey = key;
        }
        for (Item item : items) {
            Running r = running.get(item.entityId());
            if (r != null) {
                r.effect().setPosition(item.x(), item.y());
            }
        }
    }

    private void rebuild(List<Item> items, FolderAssets assets, float pixelsPerUnit) {
        running.clear();   // the copies share the assets' textures: nothing to dispose
        List<String> found = new ArrayList<>();
        if (assets == null) {
            problems = List.of();
            return;
        }
        int skipped = 0;
        for (Item item : items) {
            if (item.effectId().isBlank()) {
                continue;
            }
            if (!"particle".equals(assets.typeOf(item.effectId()))) {
                found.add("Scene View: particle effect '" + item.effectId() + "' is not in the manifest");
                continue;
            }
            if (running.size() >= MAX_EFFECTS) {
                skipped++;
                continue;
            }
            try {
                if (!assets.isLoaded(item.effectId())) {
                    assets.loadGroup(assets.groupsOf(item.effectId()).get(0)).finish();
                }
                ParticleEffect copy = new ParticleEffect(assets.get(item.effectId(), ParticleEffect.class));
                copy.scaleEffect(1f / pixelsPerUnit);   // pixels to world units, as Particles does
                copy.setPosition(item.x(), item.y());
                copy.start();
                running.put(item.entityId(), new Running(item.effectId(), copy));
            } catch (RuntimeException e) {
                found.add("Scene View: particle effect '" + item.effectId() + "' (" + assets.path(item.effectId())
                        + ") did not load: " + e.getMessage());
            }
        }
        if (skipped > 0) {
            found.add("Scene View: " + skipped + " particle effect(s) not shown (at most " + MAX_EFFECTS + ")");
        }
        problems = List.copyOf(found);
    }

    private float warmUp;

    /** Advances the effects by {@code seconds} at once, in 1/60 s steps, once they run (the screenshot run). */
    void warmUp(float seconds) {
        warmUp = Math.max(0f, seconds);
    }

    /** Advances every effect; a finished effect starts again (the Scene View loops them). */
    void update(float delta) {
        if (warmUp > 0f && !running.isEmpty()) {
            float seconds = warmUp;
            warmUp = 0f;
            for (float t = 0f; t < seconds; t += 1f / 60f) {
                update(1f / 60f);
            }
        }
        float dt = Math.min(0.1f, Math.max(0f, delta));
        for (Running r : running.values()) {
            r.effect().update(dt);
            if (r.effect().isComplete()) {
                r.effect().reset(false);
                r.effect().start();
            }
        }
    }

    void draw(Batch batch) {
        for (Running r : running.values()) {
            r.effect().draw(batch);
        }
    }

    boolean isEmpty() {
        return running.isEmpty();
    }

    int size() {
        return running.size();
    }

    List<String> problems() {
        return problems;
    }

    /** Stops everything (assets disposed or the scene closed). */
    void clear() {
        running.clear();
        builtKey = null;
        problems = List.of();
    }

    /** The effect playing for an entity, or null (tests). */
    ParticleEffect effect(String entityId) {
        Running r = running.get(Objects.requireNonNull(entityId, "entityId"));
        return r == null ? null : r.effect();
    }
}
