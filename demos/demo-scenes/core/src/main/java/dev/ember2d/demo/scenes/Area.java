package dev.ember2d.demo.scenes;

import com.badlogic.gdx.graphics.Color;

/** One per scene file: the area's name and ground colour, shown by {@link AreaScene}. Edit both in the Inspector. */
public final class Area {

    /** Shown at the top of the screen. */
    public String title = "Area";
    /** The ground colour behind everything. */
    public final Color color = new Color(0.2f, 0.2f, 0.25f, 1f);
}
