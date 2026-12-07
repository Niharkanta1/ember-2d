/**
 * Autotile rule tables (F-057): {@link dev.ember2d.editor.autotile.AutotileTableDocument} holds an F-040 bitmask
 * table ({@code tiles/<id>.autotile.json}) losslessly and checks it with the runtime's {@code TerrainPainter};
 * {@link dev.ember2d.editor.autotile.Masks} is the editor's copy of the mask rules; the Autotile tab
 * ({@link dev.ember2d.editor.autotile.AutotilePanel}) with its history, test pad and tileset view, and the New Autotile
 * Table dialog. Uses {@code io} and {@code kit-procgen}; {@code map} uses this package for the terrain brush.
 */
package dev.ember2d.editor.autotile;
