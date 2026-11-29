package dev.ember2d.demo.platformer.android;

import android.content.pm.PackageManager;
import dev.ember2d.android.EmberAndroidLauncher;
import dev.ember2d.app.EngineConfig;
import dev.ember2d.demo.platformer.PlatformerDemo;

/** Launches the platformer demo on Android. */
public class AndroidLauncher extends EmberAndroidLauncher {

    /**
     * The S-04 spike's checks (Java 17 features, reflection and Json under R8) run when the app is started with
     * {@code adb shell am start -n <package>/.android.AndroidLauncher --ez spike.r8 true}; they log with tag S04.
     */
    @Override
    protected void onCreate(android.os.Bundle savedInstanceState) {
        if (getIntent() != null && getIntent().getBooleanExtra("spike.r8", false)) {
            dev.ember2d.demo.platformer.android.spike.SpikeChecks.run();
        }
        super.onCreate(savedInstanceState);
    }

    @Override
    protected EngineConfig config(boolean devMode) {
        EngineConfig config = PlatformerDemo.config(devMode, versionName());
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
