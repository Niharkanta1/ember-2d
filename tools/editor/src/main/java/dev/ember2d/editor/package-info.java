/**
 * The standalone Ember2D editor (ADR-027, F-041): {@link dev.ember2d.editor.EditorMain} starts it. Feature packages:
 * {@code app} (the window, menus and panels), {@code project} (workspace, game projects, Gradle tasks),
 * {@code scene} (scene documents, history and typed fields), {@code sceneview} (the Scene View), {@code play}
 * (play from editor and the editor-game link), {@code map} (the map editor), {@code autotile} (autotile rule tables)
 * {@code assets} (the asset browser and references, F-054, F-055), {@code health} (Project Health, F-055),
 * {@code lighting} (the lit Scene View, light gizmos and the Lighting panel, F-060), {@code particles} (Particle
 * tabs for {@code .p} effects: document, values, curves, validation, presets and preview, F-061), {@code uilayout}
 * (UI Layout tabs for {@code *.ui.json}: document, widget tables, screen profiles, checks and preview, F-062),
 * {@code levelgen} (Room Set tabs for {@code *.rooms.json}: document, overrides and the stitched preview, F-074;
 * Level Graph tabs for {@code *.graph.json}: node canvas, forms, templates, F-075; Bake and pinned levels, F-076),
 * {@code io} (lossless Tiled file trees), {@code log} (the session log and frame guard, F-069) and {@code ui} (theme,
 * fonts, icons and toolbar, F-068). Dependencies point one way: {@code app} uses every feature package;
 * {@code sceneview} uses {@code scene}, {@code project} and {@code lighting}; {@code lighting} uses {@code scene};
 * {@code play} uses {@code scene}; {@code scene} uses
 * {@code project}; {@code map} uses {@code io}, {@code sceneview}, {@code scene}, {@code project} and {@code autotile};
 * {@code levelgen} uses {@code io}, {@code map} and {@code project};
 * {@code autotile} and {@code assets} use {@code io}; {@code health} uses {@code assets}; {@code project} and
 * {@code io} use none of them; {@code particles} and {@code uilayout} use none of the feature packages; {@code log} and {@code ui} use
 * none of the feature packages (any package may use them).
 */
package dev.ember2d.editor;
