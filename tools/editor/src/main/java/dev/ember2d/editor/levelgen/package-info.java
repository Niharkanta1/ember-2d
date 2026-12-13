/**
 * Level generation authoring (F-074, ADR-030): the Room Set tab ({@link dev.ember2d.editor.levelgen.RoomSetPanel})
 * for {@code rooms/<set>.rooms.json} files, their lossless document with undo
 * ({@link dev.ember2d.editor.levelgen.RoomSetDocument}) and the stitched preview by kit-procgen's own steps
 * ({@link dev.ember2d.editor.levelgen.RoomSetPreview}); the Level Graph tab (F-075,
 * {@link dev.ember2d.editor.levelgen.LevelGraphPanel}) for {@code *.graph.json}: its lossless document with undo
 * ({@link dev.ember2d.editor.levelgen.GraphDocument}), the node canvas drawn by the editor, node forms from
 * kit-procgen's {@code StepInfo}, templates and Open Pipeline as Graph, and its live preview
 * ({@link dev.ember2d.editor.levelgen.GraphPreview}) with the game's own steps
 * ({@link dev.ember2d.editor.levelgen.GameSteps}) and Play this seed ({@link dev.ember2d.editor.levelgen.PlaySeed});
 * Bake to Map and Bake to Room ({@link dev.ember2d.editor.levelgen.Bake}, F-076) and pinned levels
 * ({@link dev.ember2d.editor.levelgen.PinnedLevelSession}: a {@code *.level.json} edited in a Map tab on a working
 * map, saved as the difference from the generated level).
 * Uses {@code io}, {@code map} (atomic file writes, the round-trip gate), {@code project} and {@code ui}.
 */
package dev.ember2d.editor.levelgen;
