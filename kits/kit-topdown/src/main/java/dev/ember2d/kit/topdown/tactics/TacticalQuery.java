package dev.ember2d.kit.topdown.tactics;

import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;

/**
 * What a cover search looks for (F-038): reuse one query object and set it with the builder methods.
 *
 * <pre>{@code
 * query.from(x, y).threat(tx, ty).maxDistance(8).hidden(true).notTakenBy(agent).flank(0.5f);
 * int point = cover.nearest(query, out);
 * }</pre>
 */
@PublicApi
public final class TacticalQuery {

    float fromX;
    float fromY;
    boolean hasThreat;
    float threatX;
    float threatY;
    float maxDistance = 8f;
    float minThreatDistance;
    boolean hiddenFromThreat = true;
    float flank;
    int agent = World.NONE;

    public TacticalQuery from(float x, float y) {
        fromX = x;
        fromY = y;
        return this;
    }

    public TacticalQuery threat(float x, float y) {
        hasThreat = true;
        threatX = x;
        threatY = y;
        return this;
    }

    public TacticalQuery noThreat() {
        hasThreat = false;
        return this;
    }

    public TacticalQuery maxDistance(float distance) {
        maxDistance = distance;
        return this;
    }

    public TacticalQuery minThreatDistance(float distance) {
        minThreatDistance = distance;
        return this;
    }

    /** Only points the threat cannot see, with the wall between (default true). */
    public TacticalQuery hidden(boolean hidden) {
        hiddenFromThreat = hidden;
        return this;
    }

    /** Points held by others are skipped; the agent's own point counts as free. */
    public TacticalQuery notTakenBy(int agent) {
        this.agent = agent;
        return this;
    }

    /** 0 to 1: how much points to the threat's side are preferred over near ones. */
    public TacticalQuery flank(float weight) {
        flank = weight;
        return this;
    }
}
