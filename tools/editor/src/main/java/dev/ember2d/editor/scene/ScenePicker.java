package dev.ember2d.editor.scene;

import java.util.List;

/** Finds the entity under the cursor in the Scene View (F-050). Pure math, no GL. */
public final class ScenePicker {

    /** A drawn entity's world rectangle; markers get a box of a fixed screen size around the entity's position. */
    public record Target(String entityId, float x, float y, float width, float height) {

        public static Target marker(String entityId, float worldX, float worldY, float worldSize) {
            return new Target(entityId, worldX - worldSize / 2f, worldY - worldSize / 2f, worldSize, worldSize);
        }

        boolean contains(float worldX, float worldY) {
            return worldX >= x && worldX <= x + width && worldY >= y && worldY <= y + height;
        }
    }

    private ScenePicker() {
    }

    /** The top-most target (the last in draw order) containing the point, or null for empty space. */
    public static String pick(List<Target> targetsInDrawOrder, float worldX, float worldY) {
        for (int i = targetsInDrawOrder.size() - 1; i >= 0; i--) {
            Target target = targetsInDrawOrder.get(i);
            if (target.contains(worldX, worldY)) {
                return target.entityId();
            }
        }
        return null;
    }
}
