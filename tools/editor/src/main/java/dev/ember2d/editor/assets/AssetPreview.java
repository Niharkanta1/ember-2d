package dev.ember2d.editor.assets;

import com.badlogic.gdx.utils.Disposable;

/**
 * One file's preview in the Asset Preview panel (F-054). It owns every GL and audio object it made; {@link #dispose}
 * releases them (and stops sound first).
 */
interface AssetPreview extends Disposable {

    /** Draws the preview into the current ImGui window, in the given space. */
    void draw(float width, float height);
}
