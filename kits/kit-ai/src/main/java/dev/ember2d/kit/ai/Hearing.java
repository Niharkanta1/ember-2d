package dev.ember2d.kit.ai;

import dev.ember2d.core.PublicApi;

/** What an agent can hear (F-038, component), read by {@link HearingSense}: noises within range x loudness. */
@PublicApi
public final class Hearing {

    /** World units for a noise of loudness 1. */
    public float range = 12f;
}
