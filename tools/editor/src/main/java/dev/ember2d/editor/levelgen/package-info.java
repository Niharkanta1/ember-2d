/**
 * Level generation authoring (F-074, ADR-030): the Room Set tab ({@link dev.ember2d.editor.levelgen.RoomSetPanel})
 * for {@code rooms/<set>.rooms.json} files, their lossless document with undo
 * ({@link dev.ember2d.editor.levelgen.RoomSetDocument}) and the stitched preview by kit-procgen's own steps
 * ({@link dev.ember2d.editor.levelgen.RoomSetPreview}). Uses {@code io}, {@code map} (atomic file writes) and
 * {@code project}.
 */
package dev.ember2d.editor.levelgen;
