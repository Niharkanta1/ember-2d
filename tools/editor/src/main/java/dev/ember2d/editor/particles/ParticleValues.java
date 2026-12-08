package dev.ember2d.editor.particles;

import com.badlogic.gdx.graphics.g2d.ParticleEmitter;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.ParticleValue;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Every value a libGDX particle emitter stores (F-061), in the {@code .p} file's order, grouped as the file groups
 * them. The Particle tab draws its widgets from these rows; the tests use them to check every value can be edited.
 */
public final class ParticleValues {

    /** How a value is edited. */
    public enum Kind {
        /** {@code RangedNumericValue}: a low min–max pair (Delay, Duration, X/Y Offset). */
        RANGED,
        /** {@code ScaledNumericValue}: low and high pairs, relative, and a curve over the particle's life. */
        SCALED,
        /** {@code IndependentScaledNumericValue}: scaled, plus "independent" (Life, Life Offset). */
        INDEPENDENT_SCALED,
        /** {@code GradientColorValue}: colour stops (Tint). */
        GRADIENT,
        /** {@code SpawnShapeValue}: point, line, square or ellipse, edges and side. */
        SPAWN_SHAPE
    }

    /** One stored value: its group, label, unit and kind, and where it is on an emitter. */
    public record Row(String group, String label, String unit, Kind kind,
                      Function<ParticleEmitter, ParticleValue> value) {
    }

    /** One stored option flag. */
    public record Option(String label, String tooltip, Predicate<ParticleEmitter> get,
                         BiConsumer<ParticleEmitter, Boolean> set) {
    }

    public static final String EMISSION = "Emission";
    public static final String SHAPE = "Spawn";
    public static final String SIZE = "Size";
    public static final String MOTION = "Motion";
    public static final String LOOK = "Colour";

    private static final List<Row> ROWS = List.of(
            new Row(EMISSION, "Delay", "ms", Kind.RANGED, ParticleEmitter::getDelay),
            new Row(EMISSION, "Duration", "ms", Kind.RANGED, ParticleEmitter::getDuration),
            new Row(EMISSION, "Emission", "per s", Kind.SCALED, ParticleEmitter::getEmission),
            new Row(EMISSION, "Life", "ms", Kind.INDEPENDENT_SCALED, ParticleEmitter::getLife),
            new Row(EMISSION, "Life Offset", "ms", Kind.INDEPENDENT_SCALED, ParticleEmitter::getLifeOffset),
            new Row(SHAPE, "X Offset", "px", Kind.RANGED, ParticleEmitter::getXOffsetValue),
            new Row(SHAPE, "Y Offset", "px", Kind.RANGED, ParticleEmitter::getYOffsetValue),
            new Row(SHAPE, "Spawn Shape", "", Kind.SPAWN_SHAPE, ParticleEmitter::getSpawnShape),
            new Row(SHAPE, "Spawn Width", "px", Kind.SCALED, ParticleEmitter::getSpawnWidth),
            new Row(SHAPE, "Spawn Height", "px", Kind.SCALED, ParticleEmitter::getSpawnHeight),
            new Row(SIZE, "X Scale", "px", Kind.SCALED, ParticleEmitter::getXScale),
            new Row(SIZE, "Y Scale", "px", Kind.SCALED, ParticleEmitter::getYScale),
            new Row(MOTION, "Velocity", "px/s", Kind.SCALED, ParticleEmitter::getVelocity),
            new Row(MOTION, "Angle", "deg", Kind.SCALED, ParticleEmitter::getAngle),
            new Row(MOTION, "Rotation", "deg", Kind.SCALED, ParticleEmitter::getRotation),
            new Row(MOTION, "Wind", "px/s", Kind.SCALED, ParticleEmitter::getWind),
            new Row(MOTION, "Gravity", "px/s", Kind.SCALED, ParticleEmitter::getGravity),
            new Row(LOOK, "Tint", "", Kind.GRADIENT, ParticleEmitter::getTint),
            new Row(LOOK, "Transparency", "", Kind.SCALED, ParticleEmitter::getTransparency));

    private static final List<Option> OPTIONS = List.of(
            new Option("Attached", "Live particles move with the emitter", ParticleEmitter::isAttached,
                    ParticleEmitter::setAttached),
            new Option("Continuous", "Starts again when its duration ends; the effect never completes",
                    ParticleEmitter::isContinuous, ParticleEmitter::setContinuous),
            new Option("Aligned", "Particles turn to face their direction", ParticleEmitter::isAligned,
                    ParticleEmitter::setAligned),
            new Option("Additive", "Additive blending (glows)", ParticleEmitter::isAdditive,
                    ParticleEmitter::setAdditive),
            new Option("Behind", "Drawn behind (a flag the game may use)", ParticleEmitter::isBehind,
                    ParticleEmitter::setBehind),
            new Option("Premultiplied Alpha", "The images have premultiplied alpha",
                    ParticleEmitter::isPremultipliedAlpha, ParticleEmitter::setPremultipliedAlpha));

    /** The groups in display order. */
    public static final List<String> GROUPS = List.of(EMISSION, SHAPE, SIZE, MOTION, LOOK);

    private ParticleValues() {
    }

    public static List<Row> rows() {
        return ROWS;
    }

    public static List<Option> options() {
        return OPTIONS;
    }

    /** Whether the row's value is always written as active (the file holds no "active" line for it). */
    public static boolean alwaysActive(Row row, ParticleEmitter emitter) {
        return row.value().apply(emitter).isAlwaysActive();
    }
}
