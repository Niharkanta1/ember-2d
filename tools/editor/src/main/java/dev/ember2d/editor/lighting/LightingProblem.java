package dev.ember2d.editor.lighting;

/**
 * One Lighting panel finding (F-060).
 *
 * @param entityId   the scene entity it is about, or null for the whole scene
 * @param entityName that entity's name, or null
 * @param message    the whole line shown in the panel and in Problems, naming the entity when there is one
 */
public record LightingProblem(String entityId, String entityName, String message) {
}
