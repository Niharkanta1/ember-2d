package dev.ember2d.kit.common.minimap;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;
import java.util.Objects;

/**
 * How minimaps look (F-081): colours, sizes in UI pixels, icon images. Everything is drawn with one white
 * {@link #pixel} region tinted by the colours, so a game needs no art; icons without an image are drawn as dots in
 * their {@link #iconColours} colour.
 */
@PublicApi
public final class MinimapStyle {

    /** A plain white region (any size); shapes are drawn by tinting it. */
    public TextureRegion pixel;
    public final Color background = new Color(0.04f, 0.03f, 0.08f, 0.7f);
    public final Color frame = new Color(1f, 1f, 1f, 0.6f);
    /** Room cells the player has been in. */
    public final Color visited = new Color(0.33f, 0.42f, 0.72f, 1f);
    /** Room cells the player has seen but not entered. */
    public final Color seen = new Color(0.33f, 0.42f, 0.72f, 0.35f);
    public final Color wall = new Color(0.92f, 0.9f, 1f, 1f);
    public final Color player = new Color(1f, 0.85f, 0.25f, 1f);
    public final Color marker = new Color(1f, 0.4f, 0.8f, 1f);
    /** Room cells: UI pixels per cell (along x; y follows the cell's shape). */
    public float cellPixels = 12f;
    /** Tile maps: UI pixels per block of tiles. */
    public float dotPixels = 2f;
    public float lineWidth = 1f;
    public float playerPixels = 4f;
    public float iconPixels = 6f;
    /** Icon images by icon name ({@code save}, {@code boss}, {@code door}, {@code marker}, ...). */
    public final ObjectMap<String, TextureRegion> icons = new ObjectMap<>();
    /** Dot colours for icons without an image; unknown names use {@link #marker}. */
    public final ObjectMap<String, Color> iconColours = new ObjectMap<>();
    /** The legend's font on the full map; null for no legend. */
    public BitmapFont font;

    /** Plain shapes: a white region for drawing, default colours, dots for save, boss, shop, exit and door icons. */
    public static MinimapStyle plain(TextureRegion white) {
        MinimapStyle s = new MinimapStyle();
        s.pixel = Objects.requireNonNull(white, "white");
        s.iconColours.put("save", new Color(0.35f, 0.95f, 0.85f, 1f));
        s.iconColours.put("boss", new Color(1f, 0.3f, 0.3f, 1f));
        s.iconColours.put("shop", new Color(0.5f, 1f, 0.4f, 1f));
        s.iconColours.put("exit", new Color(1f, 1f, 1f, 1f));
        s.iconColours.put("door", new Color(0.95f, 0.6f, 0.3f, 1f));
        return s;
    }

    /** The scale a map of this kind is drawn at by the corner minimap: UI pixels per world unit. */
    float pixelsPerUnit(MinimapData data) {
        return (data.kind() == MinimapData.Kind.ROOM_CELLS ? cellPixels : dotPixels) / data.cellWidth();
    }
}
