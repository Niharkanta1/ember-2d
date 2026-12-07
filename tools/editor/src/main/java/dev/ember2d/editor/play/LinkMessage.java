package dev.ember2d.editor.play;

import com.badlogic.gdx.utils.JsonValue;

/**
 * One line of the editor link (F-051): its {@code type}, its request {@code id} (0 when it has none) and the whole
 * JSON object. The game's dev tools have their own copy of this record and of {@link LinkProtocol}.
 */
public record LinkMessage(String type, int id, JsonValue body) {
}
