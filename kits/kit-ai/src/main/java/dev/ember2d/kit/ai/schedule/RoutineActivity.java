package dev.ember2d.kit.ai.schedule;

import dev.ember2d.core.PublicApi;

/** A scheduled character reached its place and starts the activity (F-038): play {@code anim}, open the shop. */
@PublicApi
public record RoutineActivity(int agent, String character, String activity, String place, String anim) {
}
