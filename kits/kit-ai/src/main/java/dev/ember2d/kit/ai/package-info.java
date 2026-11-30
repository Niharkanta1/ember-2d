/**
 * AI behaviours (F-038, ADR-025), core: per-agent {@link dev.ember2d.kit.ai.Blackboard}s laid out by data, a
 * {@link dev.ember2d.kit.ai.Brain} with a think rate, {@link dev.ember2d.kit.ai.Sense}s that fill the blackboard (sight,
 * hearing, damage, self) and the {@link dev.ember2d.kit.ai.ThinkSystem} that runs them staggered within a budget.
 * Deciding (utility AI, schedules) and acting (behaviour trees) plug in through {@link dev.ember2d.kit.ai.Thinker}.
 */
package dev.ember2d.kit.ai;
