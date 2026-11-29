package dev.ember2d.demo.physics.android;

import android.content.pm.PackageManager;
import dev.ember2d.android.EmberAndroidLauncher;
import dev.ember2d.app.EngineConfig;
import dev.ember2d.demo.physics.DemoPhysicsPlatformerGame;

/** Launches the game on Android. */
public class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        startOptions();
        EngineConfig config = DemoPhysicsPlatformerGame.config(devMode, versionName());
        config.debugOverlayVisibleAtStart = devMode;   // phones have no F3 key
        return config;
    }

    /**
     * Measuring runs (F-036): intent extras named {@code demo.*} or {@code bench.*} become system properties, as
     * {@code -D} options do on desktop, for example
     * {@code adb shell am start -n <package>/.android.AndroidLauncher --es demo.level 2 --es demo.at 30 --es demo.fps 1}.
     */
    private void startOptions() {
        android.os.Bundle extras = getIntent() == null ? null : getIntent().getExtras();
        if (extras == null) {
            return;
        }
        for (String key : extras.keySet()) {
            Object value = extras.get(key);
            if ((key.startsWith("demo.") || key.startsWith("bench.")) && value != null) {
                System.setProperty(key, value.toString());
            }
        }
    }

    /** The package's version name (from the Gradle version), shown in the main menu (I-250). */
    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "dev";
        }
    }
}
