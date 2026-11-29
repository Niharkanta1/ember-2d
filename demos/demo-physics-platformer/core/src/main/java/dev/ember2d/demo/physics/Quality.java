package dev.ember2d.demo.physics;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import dev.ember2d.save.SaveData;

/**
 * The demo's look settings (F-036), kept in the global save data: post-processing off, low (no light shafts or
 * aberration, lighter bloom; the default on phones) or high, and lights on or off.
 */
final class Quality {

    static final int OFF = 0;
    static final int LOW = 1;
    static final int HIGH = 2;
    private static final String POST = "fx.post";
    private static final String LIGHTS = "fx.lights";

    private Quality() {
    }

    static int post(SaveData global) {
        String forced = System.getProperty("demo.post");   // measuring runs: 0, 1 or 2 regardless of the setting
        if (forced != null) {
            return Integer.parseInt(forced.trim());
        }
        boolean phone = Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android;
        return global.getInt(POST, phone ? LOW : HIGH);
    }

    static void setPost(SaveData global, int value) {
        global.set(POST, value);
    }

    static boolean lights(SaveData global) {
        return global.getInt(LIGHTS, 1) == 1;
    }

    static void setLights(SaveData global, boolean on) {
        global.set(LIGHTS, on ? 1 : 0);
    }

    static String label(int post) {
        return switch (post) {
            case OFF -> "Off";
            case LOW -> "Low";
            default -> "High";
        };
    }
}
