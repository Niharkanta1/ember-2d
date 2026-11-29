package dev.ember2d.box2d;

import dev.ember2d.core.PublicApi;

/**
 * A body that breaks when hit hard (F-033): a contact impulse above {@link #threshold} destroys the entity after the
 * step, spawns {@link #shards} of {@link #shardPrefab} (if {@link Box2dSystem#setPrefabs} was given a library) moving
 * with the body, and publishes {@link BodyBroken}.
 */
@PublicApi
public final class Breakable {

    /** The contact impulse (newton-seconds) that breaks it. */
    public float threshold = 8f;
    /** A prefab with a {@code RigidBody}; null = no shards. */
    public String shardPrefab;
    public int shards = 4;
}
