package dev.ember2d.kit.ai.schedule;

import dev.ember2d.core.PublicApi;

/** A scheduled character walked out of the loaded map towards {@code toMap} (F-038); its entity is being removed. */
@PublicApi
public record ResidentLeft(int agent, String character, String toMap) {
}
