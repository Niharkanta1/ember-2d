package dev.ember2d.demo.overworld.android;

import android.content.pm.PackageManager;
import dev.ember2d.android.EmberAndroidLauncher;
import dev.ember2d.app.EngineConfig;
import dev.ember2d.demo.overworld.DemoOverworldGame;

/** Launches the game on Android. */
public class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        // scripted runs: adb shell am start -n dev.ember2d.demo.overworld/.android.AndroidLauncher --ez script true
        //   (measures frames close up and of the whole map, saves, continues, logs it all and quits)
        EngineConfig config = DemoOverworldGame.config(devMode, versionName(),
                getIntent().getBooleanExtra("script", false));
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
