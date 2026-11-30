package dev.ember2d.kit.procgen;

import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;

/** What a game passes to a generation besides the seed (F-040): depth and difficulty for scaling rules, free values. */
@PublicApi
public final class GenParams {

    /** How deep in a run (levels so far); placement rules can scale with it. */
    public int depth;
    /** 0 (easy) up; placement rules can scale with it. */
    public float difficulty;
    /** Anything else a game's steps read. */
    public final ObjectMap<String, String> values = new ObjectMap<>();
}
