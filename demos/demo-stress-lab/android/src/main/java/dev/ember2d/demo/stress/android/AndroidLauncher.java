package dev.ember2d.demo.stress.android;

import android.content.pm.PackageManager;
import dev.ember2d.android.EmberAndroidLauncher;
import dev.ember2d.app.EngineConfig;
import dev.ember2d.demo.stress.DemoStressLabGame;

/** Launches the game on Android; intent extras {@code stress.*} start a measuring run (F-037). */
public class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        startOptions();
        EngineConfig config = DemoStressLabGame.config(devMode, versionName());
        config.debugOverlayVisibleAtStart = devMode;   // phones have no F3 key
        return config;
    }

    /**
     * Measuring runs (F-037): intent extras named {@code stress.*} become system properties, as {@code -D} options do
     * on desktop, for example
     * {@code adb shell am start -n <package>/.android.AndroidLauncher --es stress.scene swarm --es stress.ramp 1}.
     */
    private void startOptions() {
        android.os.Bundle extras = getIntent() == null ? null : getIntent().getExtras();
        if (extras == null) {
            return;
        }
        for (String key : extras.keySet()) {
            Object value = extras.get(key);
            if (key.startsWith("stress.") && value != null) {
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
