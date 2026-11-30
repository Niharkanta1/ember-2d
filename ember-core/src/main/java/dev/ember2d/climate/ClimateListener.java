package dev.ember2d.climate;

import dev.ember2d.core.PublicApi;

/**
 * Told after the climate updated each frame (F-039), with the clock and sky already moved on. The bridges
 * ({@code SkyLighting}, {@link SkyGrade}) use it to apply the sky; games may too.
 */
@PublicApi
public interface ClimateListener {

    void climateUpdated(Climate climate);
}
