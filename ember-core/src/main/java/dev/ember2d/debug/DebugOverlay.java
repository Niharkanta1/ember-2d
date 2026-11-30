package dev.ember2d.debug;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.FloatArray;
import dev.ember2d.core.PublicApi;

/**
 * Lightweight diagnostics that work in any build (F-014): a metrics panel and debug shapes drawn over the world.
 * Available as {@code context.debug()}; always present, and its methods do nothing while the overlay is hidden or
 * unavailable, so game code never checks first. Toggle with F3 in dev builds.
 *
 * <pre>{@code
 * context.debug().rect(collider.x, collider.y, collider.width, collider.height, Color.GREEN);
 * }</pre>
 */
@PublicApi
public final class DebugOverlay {

    private static final Color PANEL_BACKGROUND = new Color(0f, 0f, 0f, 0.6f);
    private static final Color TEXT = new Color(Color.WHITE);
    private static final float PADDING = 6f;
    private static final int LINE = 0;
    private static final int RECT = 1;
    private static final int CIRCLE = 2;

    private final boolean available;
    private boolean visible;
    private final FloatArray shapeData = new FloatArray(false, 64);
    private final Array<Color> shapeColors = new Array<>(false, 16);
    private final Matrix4 screen = new Matrix4();
    private final StringBuilder text = new StringBuilder(64);

    // Metrics: a one-second window, published when the window closes.
    private int windowFrames;
    private float windowSeconds;
    private float windowFrameSum;
    private float windowFrameMax;
    private double windowEngineSum;
    private double windowEngineMax;
    private long lastFixedTick = -1;
    private int fps;
    private float frameAverageMs;
    private float frameMaxMs;
    private float engineAverageMs;
    private float engineMaxMs;
    private long stepsLastFrame;
    private long droppedSteps;
    private int entities;
    private int renderCalls;
    private int passes;
    private float passMs;
    /** An optional fifth line from a subsystem (lighting, F-031); empty hides it. */
    private final StringBuilder extra = new StringBuilder();
    // world labels (F-038): text in one builder, per label x, y, start, end; drawn in screen space with the panel
    private final StringBuilder labelText = new StringBuilder(256);
    private final FloatArray labelData = new FloatArray(false, 32);
    private final Array<Color> labelColors = new Array<>(false, 8);
    private final Matrix4 lastWorld = new Matrix4();
    private final com.badlogic.gdx.math.Vector3 project = new com.badlogic.gdx.math.Vector3();
    private final StringBuilder labelLine = new StringBuilder(64);
    private final Array<DebugPanel> panels = new Array<>(true, 4, DebugPanel[]::new);

    /**
     * @param available whether the overlay can be shown (dev mode, or allowed in release by config)
     * @param visibleAtStart whether it starts visible (ignored when not available)
     */
    public DebugOverlay(boolean available, boolean visibleAtStart) {
        this.available = available;
        this.visible = available && visibleAtStart;
    }

    public boolean isAvailable() {
        return available;
    }

    public boolean isVisible() {
        return visible;
    }

    /** Shows or hides the overlay; showing does nothing when the overlay is not available. */
    public void setVisible(boolean visible) {
        boolean show = available && visible;
        if (show && !this.visible) {
            resetMetrics();
        }
        this.visible = show;
        if (!show) {
            shapeData.clear();
            shapeColors.clear();
        }
    }

    public void toggle() {
        setVisible(!visible);
    }

    /** Outlines a rectangle in world units for this frame. */
    public void rect(float x, float y, float width, float height, Color color) {
        if (visible) {
            addShape(RECT, x, y, width, height, color);
        }
    }

    /** Draws a line in world units for this frame. */
    public void line(float x1, float y1, float x2, float y2, Color color) {
        if (visible) {
            addShape(LINE, x1, y1, x2, y2, color);
        }
    }

    /** Outlines a circle in world units for this frame. */
    public void circle(float x, float y, float radius, Color color) {
        if (visible) {
            addShape(CIRCLE, x, y, radius, 0f, color);
        }
    }

    /**
     * Writes a label at a world position for this frame (F-038: agents' options, for example), drawn with the panel's
     * font at the screen position of that point. Several lines are separated by {@code '\n'}.
     */
    public void label(float x, float y, CharSequence text, Color color) {
        if (!visible || text == null) {
            return;
        }
        int start = labelText.length();
        labelText.append(text);
        labelData.add(x);
        labelData.add(y);
        labelData.add(start);
        labelData.add(labelText.length());
        labelColors.add(color);
    }

    /** Labels written this frame (tests). */
    public int labelCount() {
        return labelColors.size;
    }

    /**
     * Adds a dev-tools panel (F-038): {@code ember-devtools} shows each added panel in its Panels menu; games and kits
     * add theirs without the dev tools depending on them. Remove it when the scene ends.
     */
    public void addPanel(DebugPanel panel) {
        if (!panels.contains(panel, true)) {
            panels.add(panel);
        }
    }

    public void removePanel(DebugPanel panel) {
        panels.removeValue(panel, true);
    }

    /** The added panels, in order (dev tools). */
    public Array<DebugPanel> panels() {
        return panels;
    }

    /**
     * Engine hook, once per frame after the frame ran: feeds the metrics. Does nothing while hidden.
     *
     * @param frameSeconds real time since the previous frame
     * @param engineNanos CPU time the engine spent on this frame
     */
    /** A fifth panel line from a subsystem, such as lighting's light counts (F-031); empty hides it. */
    public void recordExtra(CharSequence line) {
        extra.setLength(0);
        if (line != null) {
            extra.append(line);
        }
    }

    /** Render passes this frame (I-700): how many, and their time in milliseconds; shown after the render calls. */
    public void recordPasses(int count, float millis) {
        passes = count;
        passMs = millis;
    }

    public void recordFrame(float frameSeconds, long engineNanos, long fixedTick, long droppedTotal, int entityCount,
            int renderCallCount) {
        labelText.setLength(0);   // labels live for one frame, also when nothing drew them (headless)
        labelData.clear();
        labelColors.clear();
        if (!visible) {
            return;
        }
        stepsLastFrame = lastFixedTick < 0 ? 0 : fixedTick - lastFixedTick;
        lastFixedTick = fixedTick;
        droppedSteps = droppedTotal;
        entities = entityCount;
        renderCalls = renderCallCount;
        windowFrames++;
        windowSeconds += frameSeconds;
        windowFrameSum += frameSeconds;
        windowFrameMax = Math.max(windowFrameMax, frameSeconds);
        windowEngineSum += engineNanos;
        windowEngineMax = Math.max(windowEngineMax, engineNanos);
        if (windowSeconds >= 1f) {
            fps = Math.round(windowFrames / windowSeconds);
            frameAverageMs = windowFrameSum / windowFrames * 1000f;
            frameMaxMs = windowFrameMax * 1000f;
            engineAverageMs = (float) (windowEngineSum / windowFrames / 1_000_000d);
            engineMaxMs = (float) (windowEngineMax / 1_000_000d);
            windowFrames = 0;
            windowSeconds = 0f;
            windowFrameSum = 0f;
            windowFrameMax = 0f;
            windowEngineSum = 0d;
            windowEngineMax = 0d;
        }
    }

    /** Engine hook: draws this frame's shapes with the world camera, then forgets them. */
    public void renderWorld(DebugCanvas canvas, Matrix4 worldProjection) {
        lastWorld.set(worldProjection);
        if (!visible || shapeColors.size == 0) {
            shapeData.clear();
            shapeColors.clear();
            return;
        }
        canvas.beginLines(worldProjection);
        float[] d = shapeData.items;
        for (int i = 0; i < shapeColors.size; i++) {
            int o = i * 5;
            Color color = shapeColors.get(i);
            switch ((int) d[o]) {
                case LINE -> canvas.line(d[o + 1], d[o + 2], d[o + 3], d[o + 4], color);
                case RECT -> canvas.rect(d[o + 1], d[o + 2], d[o + 3], d[o + 4], color);
                default -> canvas.circle(d[o + 1], d[o + 2], d[o + 3], color);
            }
        }
        canvas.endLines();
        shapeData.clear();
        shapeColors.clear();
    }

    /** Engine hook: draws the metrics panel in the top-left corner of the window. */
    public void renderPanel(DebugCanvas canvas, int screenWidth, int screenHeight) {
        if (!visible) {
            return;
        }
        screen.setToOrtho2D(0, 0, screenWidth, screenHeight);
        float lineHeight = canvas.lineHeight();
        int lines = extra.length() > 0 ? 5 : 4;
        float width = extra.length() > 0 ? 420f : 300f;
        float height = lines * lineHeight + 2 * PADDING;
        canvas.panel(0f, screenHeight - height, width, height, PANEL_BACKGROUND, screen);
        canvas.beginText(screen);
        float y = screenHeight - PADDING;
        canvas.text(line1(), PADDING, y, TEXT);
        canvas.text(line2(), PADDING, y - lineHeight, TEXT);
        canvas.text(line3(), PADDING, y - 2 * lineHeight, TEXT);
        canvas.text(line4(), PADDING, y - 3 * lineHeight, TEXT);
        if (extra.length() > 0) {
            canvas.text(extra, PADDING, y - 4 * lineHeight, TEXT);
        }
        renderLabels(canvas, screenWidth, screenHeight, lineHeight);
        canvas.endText();
    }

    private void renderLabels(DebugCanvas canvas, int screenWidth, int screenHeight, float lineHeight) {
        float[] d = labelData.items;
        for (int i = 0; i < labelColors.size; i++) {
            int o = i * 4;
            project.set(d[o], d[o + 1], 0f).prj(lastWorld);
            float sx = (project.x + 1f) * 0.5f * screenWidth;
            float sy = (project.y + 1f) * 0.5f * screenHeight;
            int start = (int) d[o + 2];
            int end = (int) d[o + 3];
            float y = sy + lineHeight;
            int from = start;
            for (int k = start; k <= end; k++) {
                if (k == end || labelText.charAt(k) == '\n') {
                    labelLine.setLength(0);
                    labelLine.append(labelText, from, k);
                    canvas.text(labelLine, sx, y, labelColors.get(i));
                    y -= lineHeight;
                    from = k + 1;
                }
            }
        }
        labelText.setLength(0);
        labelData.clear();
        labelColors.clear();
    }

    /** The panel's text lines (tests and dev tools). */
    public String[] panelLines() {
        String l4 = line4().toString();
        String l3 = line3().toString();
        String l2 = line2().toString();
        String l1 = line1().toString();
        return extra.length() > 0 ? new String[] {l1, l2, l3, l4, extra.toString()} : new String[] {l1, l2, l3, l4};
    }

    private CharSequence line1() {
        text.setLength(0);
        text.append("FPS ").append(fps).append("   frame ");
        appendMs(frameAverageMs);
        text.append(" ms (max ");
        appendMs(frameMaxMs);
        return text.append(')');
    }

    private CharSequence line2() {
        text.setLength(0);
        text.append("engine ");
        appendMs(engineAverageMs);
        text.append(" ms (max ");
        appendMs(engineMaxMs);
        return text.append(')');
    }

    private CharSequence line3() {
        text.setLength(0);
        text.append("fixed steps ").append(stepsLastFrame).append("   dropped ").append(droppedSteps);
        if (phasesRecorded) {
            text.append("   fixed ");
            appendMs(fixedMs);
            text.append("  update ");
            appendMs(updateMs);
            text.append("  render ");
            appendMs(renderMs);
            text.append(" ms");
        }
        return text;
    }

    /**
     * The scene world's time per phase in the last frame (F-037), averaged over the overlay's one-second window:
     * fixed (all steps of a frame), update and late together, and render (the systems; the renderer's passes and
     * post-processing are on their own line).
     */
    public void recordPhases(long fixedNanos, long updateNanos, long renderNanos) {
        if (!visible) {
            return;
        }
        phaseWindowFrames++;
        phaseFixedSum += fixedNanos;
        phaseUpdateSum += updateNanos;
        phaseRenderSum += renderNanos;
        if (phaseWindowFrames >= Math.max(1, fps)) {
            fixedMs = (float) (phaseFixedSum / phaseWindowFrames / 1_000_000d);
            updateMs = (float) (phaseUpdateSum / phaseWindowFrames / 1_000_000d);
            renderMs = (float) (phaseRenderSum / phaseWindowFrames / 1_000_000d);
            phaseWindowFrames = 0;
            phaseFixedSum = 0d;
            phaseUpdateSum = 0d;
            phaseRenderSum = 0d;
            phasesRecorded = true;
        }
    }

    private boolean phasesRecorded;
    private int phaseWindowFrames;
    private double phaseFixedSum;
    private double phaseUpdateSum;
    private double phaseRenderSum;
    private float fixedMs;
    private float updateMs;
    private float renderMs;

    private CharSequence line4() {
        text.setLength(0);
        text.append("entities ").append(entities).append("   render calls ").append(renderCalls);
        if (passes > 0) {
            text.append("   passes ").append(passes).append(" (");
            appendMs(passMs);
            text.append(" ms)");
        }
        return text;
    }

    /** Appends a millisecond value with two decimals, without String.format. */
    private void appendMs(float ms) {
        int hundredths = Math.round(ms * 100f);
        text.append(hundredths / 100).append('.');
        int fraction = hundredths % 100;
        if (fraction < 10) {
            text.append('0');
        }
        text.append(fraction);
    }

    private void addShape(int kind, float a, float b, float c, float d, Color color) {
        shapeData.add(kind, a, b, c);
        shapeData.add(d);
        shapeColors.add(color);
    }

    private void resetMetrics() {
        windowFrames = 0;
        windowSeconds = 0f;
        windowFrameSum = 0f;
        windowFrameMax = 0f;
        windowEngineSum = 0d;
        windowEngineMax = 0d;
        lastFixedTick = -1;
    }
}
