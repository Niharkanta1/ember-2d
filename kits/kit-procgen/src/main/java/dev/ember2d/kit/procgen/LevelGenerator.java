package dev.ember2d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import java.util.List;
import java.util.Objects;

/**
 * Generates levels from pipelines (F-040): JSON assets read once and kept (parsed again after a hot reload), run with
 * a seed. The same pipeline, seed and parameters give the same level on every platform.
 */
@PublicApi
public final class LevelGenerator {

    private static final Log LOG = Log.get("procgen");

    private final Assets assets;
    private final StepRegistry steps;
    private final ObjectMap<String, Pipeline> pipelines = new ObjectMap<>();
    private int generation;

    public LevelGenerator(Assets assets, StepRegistry steps) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.steps = Objects.requireNonNull(steps, "steps");
        generation = assets.generation();
    }

    public Assets assets() {
        return assets;
    }

    public StepRegistry steps() {
        return steps;
    }

    /**
     * A pipeline by asset ID.
     *
     * @throws ProcgenDataException for an unknown ID or invalid data
     */
    public Pipeline pipeline(String id) {
        checkReload();
        Pipeline p = pipelines.get(id);
        if (p == null) {
            if (!assets.contains(id)) {
                throw new ProcgenDataException(assets.path(id), List.of("the manifest has no JSON asset \"" + id
                        + "\""));
            }
            p = Pipeline.parse(assets.get(id, JsonValue.class), id, assets.path(id), steps);
            pipelines.put(id, p);
        }
        return p;
    }

    private void checkReload() {
        if (assets.generation() == generation) {
            return;
        }
        generation = assets.generation();
        for (ObjectMap.Entry<String, Pipeline> e : new ObjectMap<>(pipelines).entries()) {
            try {
                pipelines.put(e.key, Pipeline.parse(assets.get(e.key, JsonValue.class), e.key, assets.path(e.key),
                        steps));
            } catch (ProcgenDataException ex) {
                LOG.error(ex.getMessage() + "\n  (keeping the previous pipeline)");
            }
        }
    }

    /**
     * Generates a level now (blocking).
     *
     * @throws LevelGenerationException if every attempt failed its checks
     */
    public GeneratedLevel generate(String pipelineId, long seed, GenParams params) {
        GenerationJob job = generateAsync(pipelineId, seed, params);
        job.finishNow();
        return job.result();
    }

    /** Starts a generation that runs a little at a time ({@link GenerationJob#work}), for loading screens. */
    public GenerationJob generateAsync(String pipelineId, long seed, GenParams params) {
        return new GenerationJob(this, pipeline(pipelineId), seed, params);
    }
}
