package dev.ember2d.data;

import com.badlogic.gdx.utils.JsonReader;
import java.util.List;

/** Test access to {@link SceneLightingData#parse} without a scene file or manifest. */
public final class SceneLightingDataAccess {

    private SceneLightingDataAccess() {
    }

    public static SceneLightingData parse(String json, List<String> problems) {
        return SceneLightingData.parse("lighting", new JsonReader().parse(json), null, problems);
    }
}
