package dev.ember2d.kit.ai.schedule;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.ai.AiDataException;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Routine files by asset ID (F-038): parsed on first use and kept; a hot reload parses them again (a broken file
 * keeps the previous version and logs why).
 */
@PublicApi
public final class ScheduleLibrary {

    private static final Log LOG = Log.get("ai");

    private final Assets assets;
    private final ActionRegistry conditions;
    private final ObjectMap<String, RoutineSet> sets = new ObjectMap<>();
    private int generation;

    public ScheduleLibrary(Assets assets, ActionRegistry conditions) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.conditions = Objects.requireNonNull(conditions, "conditions");
        generation = assets.generation();
    }

    /**
     * A routine file by asset ID.
     *
     * @throws AiDataException for an unknown ID or invalid data
     */
    public RoutineSet routine(String id) {
        RoutineSet set = sets.get(id);
        if (set == null) {
            set = parse(id);
            sets.put(id, set);
        }
        return set;
    }

    /**
     * Checks that every place a routine names exists.
     *
     * @throws AiDataException listing the unknown places with their routine file
     */
    public void checkPlaces(String id, Places places) {
        RoutineSet set = routine(id);
        List<String> problems = new ArrayList<>();
        for (int r = 0; r < set.routineCount(); r++) {
            RoutineSet.Routine routine = set.routine(r);
            for (int i = 0; i < routine.size(); i++) {
                String place = routine.entry(i).place;
                if (!places.has(place)) {
                    problems.add("routines[" + r + "].entries[" + i + "].place: unknown place \"" + place + "\"");
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new AiDataException(assets.path(id), problems);
        }
    }

    /** Reads changed routine files again after a hot reload; true if there was one. */
    public boolean checkReload() {
        if (assets.generation() == generation) {
            return false;
        }
        generation = assets.generation();
        for (ObjectMap.Entry<String, RoutineSet> e : new ObjectMap<>(sets).entries()) {
            try {
                sets.put(e.key, parse(e.key));
            } catch (AiDataException ex) {
                LOG.error(ex.getMessage() + "\n  (keeping the previous routines)");
            }
        }
        return true;
    }

    private RoutineSet parse(String id) {
        if (!assets.contains(id)) {
            throw new AiDataException(assets.path(id), List.of("the manifest has no JSON asset \"" + id + "\""));
        }
        return RoutineSet.parse(assets.get(id, JsonValue.class), id, assets.path(id), conditions);
    }
}
