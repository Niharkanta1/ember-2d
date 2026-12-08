package dev.ember2d.editor.prefab;

import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.TypedFieldEditor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Prefab checks (F-053): component and field problems against the game's component schema (F-049), with the runtime's
 * value rules, and prefab files older than the game's other prefabs.
 */
public final class PrefabValidator {

    private PrefabValidator() {
    }

    /**
     * Every problem the runtime would report for the prefab: unknown components and fields, wrong value types and enum
     * values. Each message starts with {@code prefabs/<id>.json: <Component>}. A null schema checks nothing more than
     * the JSON shape, which the document already guarantees.
     */
    public static List<String> validate(PrefabDocument document, ComponentSchemaDocument schema) {
        List<String> problems = new ArrayList<>();
        if (schema == null) {
            return problems;
        }
        String file = PrefabStore.label(document.id());
        for (Map.Entry<String, String> c : document.components().entrySet()) {
            Optional<ComponentSchemaDocument.ComponentTypeSchema> type = schema.component(c.getKey());
            if (type.isEmpty()) {
                problems.add(file + ": unknown component '" + c.getKey() + "'");
                continue;
            }
            try {
                for (TypedFieldEditor.Row row : TypedFieldEditor.rows(type.get(), c.getValue(), null)) {
                    if (row.error() == null) {
                        continue;
                    }
                    problems.add(file + ": " + c.getKey() + "." + row.name() + ": "
                            + (row.unknown() ? "unknown field" : row.error()));
                }
            } catch (IllegalArgumentException e) {
                problems.add(file + ": " + c.getKey() + ": " + e.getMessage());
            }
        }
        return problems;
    }

    /** The highest version among the prefabs, or 1 when there are none: the version new prefabs get (decision 1). */
    public static int highest(Map<String, Integer> versionsById) {
        int highest = 1;
        for (Integer v : versionsById.values()) {
            if (v != null && v > highest) {
                highest = v;
            }
        }
        return highest;
    }

    /** A message for each prefab whose version is lower than the highest in the game, sorted by ID. */
    public static List<String> oldVersions(Map<String, Integer> versionsById) {
        int highest = highest(versionsById);
        List<String> out = new ArrayList<>();
        versionsById.entrySet().stream()
                .filter(e -> e.getValue() != null && e.getValue() < highest)
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> out.add(PrefabStore.label(e.getKey()) + ": version " + e.getValue()
                        + " is older than version " + highest + " used by other prefabs; the game loads it only "
                        + "with a migration from " + e.getValue() + " (PrefabLibrary.addMigration)"));
        return out;
    }
}
