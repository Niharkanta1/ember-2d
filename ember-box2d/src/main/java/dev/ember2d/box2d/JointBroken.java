package dev.ember2d.box2d;

import dev.ember2d.core.PublicApi;

/** A joint with a {@code breakForce} broke (F-033): {@code joint} is the component on {@code entity}. */
@PublicApi
public record JointBroken(int entity, JointComponent joint) {
}
