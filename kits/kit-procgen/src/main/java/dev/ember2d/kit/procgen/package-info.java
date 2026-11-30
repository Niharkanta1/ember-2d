/**
 * Procedural levels (F-040, ADR-026): {@link dev.ember2d.kit.procgen.LevelGenerator} runs JSON pipelines of
 * {@link dev.ember2d.kit.procgen.Step}s with a seed, deterministically ({@link dev.ember2d.kit.procgen.RandomXS}),
 * retrying failed checks, into a {@link dev.ember2d.kit.procgen.GeneratedLevel} that becomes an ordinary tile map.
 */
package dev.ember2d.kit.procgen;
