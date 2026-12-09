package dev.ember2d.demo.audio;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.input.InputBindings;
import dev.ember2d.input.TouchControlsConfig;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The audio demo's files, headless (F-064): manifest, scene music, WAV headers, bindings and the status text. */
class AudioDemoTest {

    static final Path ASSETS = Path.of("assets");

    static JsonValue json(String path) throws IOException {
        return new JsonReader().parse(Files.readString(ASSETS.resolve(path)));
    }

    @Test
    void theManifestHasTwoTracksAndThreeSounds() throws IOException {
        List<String> music = new ArrayList<>();
        List<String> sounds = new ArrayList<>();
        for (JsonValue e = json("manifest.json").get("assets").child; e != null; e = e.next) {
            if (e.getString("type").equals("music")) {
                music.add(e.getString("id"));
            } else if (e.getString("type").equals("sound")) {
                sounds.add(e.getString("id"));
            }
        }
        assertThat(music).containsExactly("music.calm", "music.storm");
        assertThat(sounds).containsExactly("sfx.blip", "sfx.chime", "sfx.thud");
    }

    @Test
    void theSceneFilePlaysCalmWithAOneSecondFadeLooping() throws IOException {
        JsonValue music = json("scenes/main.scene.json").get("settings").get("music");
        assertThat(music.getString("id")).isEqualTo(MainScene.CALM);
        assertThat(music.getFloat("fade")).isEqualTo(1f);
        assertThat(music.getBoolean("loop")).isTrue();
    }

    @Test
    void everyFileIsMono16BitPcmAt22050Hz() throws IOException {
        for (String f : List.of("music/calm.wav", "music/storm.wav", "sfx/blip.wav", "sfx/chime.wav",
                "sfx/thud.wav")) {
            ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(ASSETS.resolve(f))).order(ByteOrder.LITTLE_ENDIAN);
            assertThat(b.getShort(20)).as(f + " PCM").isEqualTo((short) 1);
            assertThat(b.getShort(22)).as(f + " mono").isEqualTo((short) 1);
            assertThat(b.getInt(24)).as(f + " rate").isEqualTo(22050);
            assertThat(b.getShort(34)).as(f + " bits").isEqualTo((short) 16);
            assertThat(b.getInt(40)).as(f + " data").isEqualTo(b.capacity() - 44);
        }
    }

    @Test
    void keysAndTouchButtonsPlaySwapAndChangeVolumes() throws IOException {
        InputBindings b = InputBindings.parse(json("input.json"), "input.json");
        assertThat(b.actionInputs("blip")).containsExactly(InputBindings.keyName(Keys.NUM_1), "PAD_A");
        assertThat(b.actionInputs("swap_music")).containsExactly("M", "PAD_Y");
        assertThat(b.actionInputs("music_up")).contains("UP");
        assertThat(b.actionInputs("sfx_down")).contains("LEFT");
        assertThat(b.touchControls().buttons()).extracting(TouchControlsConfig.Button::action)
                .containsExactly("blip", "chime", "thud", "swap_music");
    }

    @Test
    void swapVolumeStepsAndStatus() {
        assertThat(MainScene.other(MainScene.CALM)).isEqualTo(MainScene.STORM);
        assertThat(MainScene.other(MainScene.STORM)).isEqualTo(MainScene.CALM);
        assertThat(MainScene.other(null)).isEqualTo(MainScene.CALM);
        assertThat(MainScene.volumeStep(1f, 1)).isEqualTo(1f);
        assertThat(MainScene.volumeStep(0.7f, -1)).isEqualTo(0.6f);
        assertThat(MainScene.volumeStep(0.05f, -1)).isEqualTo(0f);
        assertThat(MainScene.status("music.calm", 0.5f, 1f)).startsWith("music  music.calm\nmusic volume  50%")
                .contains("sfx volume   100%").endsWith("M crossfade (1.5 s)");
    }
}
