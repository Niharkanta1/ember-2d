/**
 * The standalone Ember2D editor (ADR-027, F-041): {@link dev.ember2d.editor.EditorMain} starts it. Feature packages:
 * {@code app} (the window, menus and panels), {@code project} (workspace, game projects, Gradle tasks),
 * {@code scene} (scene documents, history and typed fields), {@code sceneview} (the Scene View), {@code play}
 * (play from editor and the editor-game link), {@code map} (the map editor), {@code autotile} (autotile rule tables)
 * and {@code io} (lossless Tiled file trees). Dependencies point one way: {@code app} uses every feature package;
 * {@code sceneview} uses {@code scene} and {@code project}; {@code play} uses {@code scene}; {@code scene} uses
 * {@code project}; {@code map} uses {@code io}, {@code sceneview}, {@code project} and {@code autotile};
 * {@code autotile} uses {@code io}; {@code project} and {@code io} use none of them.
 */
package dev.ember2d.editor;
