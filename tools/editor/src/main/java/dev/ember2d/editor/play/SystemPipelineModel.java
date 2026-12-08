package dev.ember2d.editor.play;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.Phase;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The linked game's systems (F-052), read from a {@code systems} reply: phases in {@link Phase} order with their time
 * in the last frame, and each phase's systems in run order. Read-only; rebuilt from every reply.
 */
final class SystemPipelineModel {

    /** One system as the game reported it. */
    record SystemRow(Phase phase, int index, String className, List<String> required, List<String> excluded,
                     int entities, boolean enabled, boolean runsWhenPaused) {

        SystemRow {
            required = List.copyOf(required);
            excluded = List.copyOf(excluded);
        }

        /** The class name without its package (and outer classes). */
        String simpleName() {
            String s = className.substring(className.lastIndexOf('.') + 1);
            return s.substring(s.lastIndexOf('$') + 1);
        }

        /** The family as "Transform, Sprite − Hidden". */
        String family() {
            String text = String.join(", ", required);
            if (!excluded.isEmpty()) {
                text += " − " + String.join(", ", excluded);
            }
            return text.isEmpty() ? "(any entity)" : text;
        }

        /** Whether it stops while the game is paused: only UPDATE and LATE pause, unless it runs when paused. */
        boolean stopsWhenPaused() {
            return (phase == Phase.UPDATE || phase == Phase.LATE) && !runsWhenPaused;
        }
    }

    /** One phase: its time in the last frame (ms) and its systems in run order. */
    record PhaseRow(Phase phase, double millis, List<SystemRow> systems) {
        PhaseRow {
            systems = List.copyOf(systems);
        }

        String label() {
            return phase.name() + "  " + String.format(Locale.ROOT, "%.2f ms", millis) + "  (" + systems.size()
                    + (systems.size() == 1 ? " system)" : " systems)");
        }
    }

    private SystemPipelineModel() {
    }

    /**
     * Reads a {@code systems} reply: phases sorted in {@link Phase} order, systems by index.
     *
     * @throws IllegalArgumentException when the reply is malformed (no phases, an unknown phase, a system without a
     *     class name)
     */
    static List<PhaseRow> fromLink(JsonValue body) {
        JsonValue phases = body == null ? null : body.get("phases");
        if (phases == null || !phases.isArray()) {
            throw new IllegalArgumentException("The game's systems reply has no phases");
        }
        List<PhaseRow> out = new ArrayList<>();
        for (JsonValue p = phases.child; p != null; p = p.next) {
            Phase phase = phase(p.getString("phase", null));
            List<SystemRow> systems = new ArrayList<>();
            JsonValue list = p.get("systems");
            for (JsonValue s = list == null ? null : list.child; s != null; s = s.next) {
                String className = s.getString("class", null);
                if (className == null || className.isBlank()) {
                    throw new IllegalArgumentException("A system in " + phase + " has no class name");
                }
                systems.add(new SystemRow(phase, s.getInt("index", systems.size()), className,
                        strings(s.get("required")), strings(s.get("excluded")), s.getInt("entities", 0),
                        s.getBoolean("enabled", true), s.getBoolean("runsWhenPaused", false)));
            }
            systems.sort(Comparator.comparingInt(SystemRow::index));
            out.add(new PhaseRow(phase, Math.max(0.0, p.getDouble("millis", 0.0)), systems));
        }
        out.sort(Comparator.comparingInt(r -> r.phase().ordinal()));
        return List.copyOf(out);
    }

    private static Phase phase(String name) {
        if (name == null) {
            throw new IllegalArgumentException("A phase in the game's systems reply has no name");
        }
        try {
            return Phase.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown phase \"" + name + "\" in the game's systems reply");
        }
    }

    private static List<String> strings(JsonValue array) {
        List<String> out = new ArrayList<>();
        for (JsonValue s = array == null ? null : array.child; s != null; s = s.next) {
            out.add(s.asString());
        }
        return out;
    }
}
