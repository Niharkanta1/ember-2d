package dev.ember2d.demo.levelsaves;

import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;

/**
 * Writes a generated level as a Tiled map next to the demo's maps (Export TMX). Only desktop dev runs have one (the
 * dev launcher sets it); the game's shared code touches no files.
 */
public interface LevelFiles {

    /** Writes the level; returns the path written, for the status line. */
    String export(GeneratedLevel level, GenParams params) throws Exception;
}
