/**
 * The map editor (F-056): {@link dev.ember2d.editor.map.MapDocument} holds a TMX or TMJ map and its tilesets for
 * lossless editing, with the round-trip gate; painting, layer and map edits, tileset flags, undo/redo, the draw
 * order and the New Map / New Tileset writers. {@link dev.ember2d.editor.map.MapEditorSession} is one open map
 * without UI; {@link dev.ember2d.editor.map.MapEditorPanel} (the Map tab) and the New Map / New Tileset dialogs
 * draw it. The terrain brush and Re-autotile (F-057) paint with the runtime's {@code TerrainPainter}. Uses
 * {@code io}, {@code sceneview} (view camera, preview renderer, parallax match), {@code project} and {@code autotile}.
 */
package dev.ember2d.editor.map;
