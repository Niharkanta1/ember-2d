/**
 * Level files and level state (F-073, ADR-030): {@link dev.ember2d.kit.procgen.state.LevelExport} writes a generated
 * level as a Tiled map that refers to the project's tilesets; {@link dev.ember2d.kit.procgen.state.LevelState} keeps
 * what a save needs to bring a generated level back (recipe, fingerprint, changes made in play, an optional
 * snapshot), and {@code LevelGenerator.restore} rebuilds it.
 */
package dev.ember2d.kit.procgen.state;
