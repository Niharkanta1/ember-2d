package dev.ember2d.demo.levelsaves.android;

import android.content.pm.PackageManager;
import dev.ember2d.android.EmberAndroidLauncher;
import dev.ember2d.app.EngineConfig;
import dev.ember2d.demo.levelsaves.DemoLevelSavesGame;
import java.util.Locale;

/** Launches the game on Android. */
public class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        // scripted runs: adb shell am start -n dev.ember2d.demo.levelsaves/.android.AndroidLauncher --es script save
        // (then --es script restore; add --ez changed true for the changed room set)
        String script = getIntent().getStringExtra("script");
        EngineConfig config = DemoLevelSavesGame.config(devMode, versionName(), script == null
                ? DemoLevelSavesGame.Script.NONE : DemoLevelSavesGame.Script.valueOf(script.toUpperCase(Locale.ROOT)),
                getIntent().getBooleanExtra("changed", false), null);
        config.debugOverlayVisibleAtStart = devMode;   // phones have no F3 key
        return config;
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
