package dev.ember2d.demo.ai;

import dev.ember2d.assets.Assets;
import dev.ember2d.climate.Climate;
import dev.ember2d.kit.ai.schedule.Places;
import dev.ember2d.kit.ai.schedule.Residents;
import dev.ember2d.kit.ai.schedule.ScheduleClock;
import dev.ember2d.kit.ai.schedule.ScheduleLibrary;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import dev.ember2d.save.WorldFlags;
import dev.ember2d.tilemap.TileMap;

/**
 * The village's lasting state (F-038, I-1070), shared by the village scenes of its three maps: the places of every
 * map, the routines and the eight residents, who live on while their map is not shown. Built once per engine context.
 */
final class Village {

    static final String[] MAPS = {"town", "farm", "mill"};
    static final String[] VILLAGERS = {"robin", "eve", "cora", "dan", "gus", "ada", "ben", "finn"};

    final ActionRegistry actions = new ActionRegistry();
    final ScheduleLibrary routines;
    final Places places;
    final ScheduleClock day;
    final Residents residents;

    private static Village instance;
    private static Object owner;

    /** The village of this context (the climate is the context's), built on first use. */
    static Village of(Object context, Assets assets, Climate climate, WorldFlags flags, float pixelsPerUnit) {
        if (instance == null || owner != context) {
            Places places = new Places();
            for (String map : MAPS) {
                places.addFrom(map, TileMap.load(assets, "map." + map, pixelsPerUnit));
            }
            instance = new Village(assets, new ScheduleClock(climate.clock(), climate.weather(), flags), places);
            owner = context;
        }
        return instance;
    }

    /** Builds the village from the places of the three maps: the routines checked against them, the residents. */
    Village(Assets assets, ScheduleClock day, Places places) {
        this.day = day;
        this.places = places;
        routines = new ScheduleLibrary(assets, actions);
        residents = new Residents(routines, places, day);
        for (String v : VILLAGERS) {
            String routine = "ai/" + v + ".routine";
            routines.checkPlaces(routine, places);
            residents.add(v, routine, routines.routine(routine).home(), "villager");
        }
    }
}
