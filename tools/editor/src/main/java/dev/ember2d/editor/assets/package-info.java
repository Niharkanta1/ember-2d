/**
 * The asset browser (F-054): a game's assets folder joined with its manifest
 * ({@link dev.ember2d.editor.assets.AssetIndex}, using the asset tools' own rules for files the manifest does not list),
 * copying files in ({@link dev.ember2d.editor.assets.ImportPlan}), one preview at a time for textures, atlases, fonts,
 * audio, particle effects and text, and the Assets and Asset Preview panels
 * ({@link dev.ember2d.editor.assets.AssetsPanel}). Uses {@code io} and {@code tools:asset-tools}; no engine internals.
 */
package dev.ember2d.editor.assets;
