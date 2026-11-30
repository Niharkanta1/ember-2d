package dev.ember2d.kit.ai;

import dev.ember2d.core.PublicApi;

/** The type of a blackboard slot (F-038). */
@PublicApi
public enum SlotType {
    FLOAT, INT, BOOL, ENTITY, POINT;

    static SlotType parse(String name) {
        return switch (name) {
            case "float" -> FLOAT;
            case "int" -> INT;
            case "bool" -> BOOL;
            case "entity" -> ENTITY;
            case "point" -> POINT;
            default -> null;
        };
    }

    /** Lower-case name, as in layout files. */
    public String label() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
