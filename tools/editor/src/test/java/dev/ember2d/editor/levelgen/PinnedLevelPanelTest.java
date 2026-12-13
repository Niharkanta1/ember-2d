package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.map.MapFiles;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.state.PinnedLevel;
import dev.ember2d.tools.assets.ManifestTool;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * F-076 (I-1444): a pinned level pinned from the preview, opened as a working map, edited the way the Map tab
 * writes it, saved as changes, reopened equal; the game's {@code PinnedLevel.load} gives the editor's level; undoing
 * an edit removes its change; orphans are kept until removed; demos cannot pin.
 */
class PinnedLevelPanelTest {

    @TempDir
    Path temp;
    private Path assets;
    private GameManifest[] manifest;
    private final StepRegistry steps = GameSteps.builtIn().registry();

    @BeforeEach
    void setUp() throws IOException {
        LevelgenTestSupport.installGdx();
        assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
        manifest = new GameManifest[] {GameManifest.read(assets.resolve("manifest.json"))};
    }

    @AfterEach
    void tearDown() {
        LevelgenTestSupport.clearGdx();
    }

    private Path pin() throws IOException {
        Path[] pinned = new Path[1];
        LevelGraphPanel.Host host = new LevelGraphPanel.Host() {
            @Override
            public GameManifest manifest() {
                return manifest[0];
            }

            @Override
            public void pinned(Path file) {
                pinned[0] = file;
            }
        };
        LevelGraphPanel panel = LevelGraphPanel.open(assets.resolve("levelgen/dungeon_graph.graph.json"), null);
        try {
            GraphPreview pv = panel.preview(host::manifest);
            panel.seed(42L);
            panel.requestPreview(0L);
            pv.finishNow();
            assertThat(panel.pin(host, pv, "keep")).isNull();
            assertThat(panel.pin(host, pv, "keep")).as("an existing file is not replaced").contains("exists");
        } finally {
            panel.dispose();
        }
        LevelGraphPanel demo = LevelGraphPanel.open(assets.resolve("levelgen/dungeon_graph.graph.json"),
                "Built-in demo: not saved");
        try {
            GraphPreview pv = demo.preview(host::manifest);
            demo.requestPreview(0L);
            pv.finishNow();
            assertThat(demo.bakeBlockedReason(pv)).as("Pin Level is off for demos as Bake is").contains("demos");
        } finally {
            demo.dispose();
        }
        assertThat(pinned[0]).isEqualTo(assets.resolve("levels/keep.level.json").toAbsolutePath().normalize());
        ManifestTool.update(assets, false);
        manifest[0] = GameManifest.read(assets.resolve("manifest.json"));
        return pinned[0];
    }

    @Test
    void editsBecomeChangesThatReopenAndLoadInTheGameTheSame() throws IOException {
        Path file = pin();
        PinnedLevel fresh = PinnedLevel.parse(Files.readString(file, StandardCharsets.UTF_8), "keep");
        assertThat(fresh.source()).isEqualTo("levelgen/dungeon_graph");
        assertThat(fresh.seed()).isEqualTo(42L);
        assertThat(fresh.changes().isEmpty()).isTrue();

        PinnedLevelSession s = PinnedLevelSession.open(file, () -> manifest[0], steps);
        String original;
        GeneratedLevel generated;
        try {
            assertThat(s.orphans()).isEmpty();
            assertThat(MapFiles.roundTripProblems(s.workMap())).isEmpty();
            original = Files.readString(s.workMap(), StandardCharsets.UTF_8);
            assertThat(original).contains("source=\"" + assets.toAbsolutePath().normalize().resolve("maps/dungeon.tsx")
                    .toString().replace('\\', '/') + "\"");
            generated = s.generated();
            assertThat(generated.objects().size()).as("dungeon_graph places objects").isGreaterThan(2);

            // what the Map tab writes after: a tile painted, an object moved, one deleted, a chest added
            Files.writeString(s.workMap(), edited(original), StandardCharsets.UTF_8);
            assertThat(s.save()).isNull();
            assertThat(s.warnings()).isEmpty();
            PinnedLevel saved = s.pinned();
            assertThat(saved.changeKeys()).hasSize(4);
            assertThat(saved.changeKeys()).filteredOn(k -> k.startsWith("tile:")).hasSize(1);
            assertThat(saved.changeKeys().stream().map(saved::describe))
                    .anyMatch(d -> d.contains("moved to")).anyMatch(d -> d.endsWith(": removed"))
                    .anyMatch(d -> d.contains("added chest"));
        } finally {
            s.dispose();
        }
        assertThat(s.workMap()).doesNotExist();

        PinnedLevelSession again = PinnedLevelSession.open(file, () -> manifest[0], steps);
        try {
            assertThat(again.pinned().toJson()).isEqualTo(Files.readString(file, StandardCharsets.UTF_8));
            String reopened = Files.readString(again.workMap(), StandardCharsets.UTF_8);
            assertThat(PinnedDiff.of(again.generated(), reopened).changes().size())
                    .as("the reopened working map holds the same edits").isEqualTo(4);
            long editor = again.level().checksum();
            assertThat(editor).isNotEqualTo(generated.checksum());

            // the game: PinnedLevel.load through the manifest gives the editor's level
            String id = manifest[0].entries().stream().filter(e -> e.path().equals("levels/keep.level.json"))
                    .findFirst().orElseThrow().id();
            EditorAssets gameAssets = new EditorAssets(() -> manifest[0]);
            try {
                GeneratedLevel game = PinnedLevel.load(new LevelGenerator(gameAssets, steps), gameAssets, id);
                assertThat(game.checksum()).isEqualTo(editor);
            } finally {
                gameAssets.dispose();
            }

            // undo in the Map tab, save: the changes are gone
            Files.writeString(again.workMap(), original, StandardCharsets.UTF_8);
            assertThat(again.save()).isNull();
            assertThat(again.pinned().changes().isEmpty()).isTrue();
            assertThat(again.level().checksum()).isEqualTo(generated.checksum());
        } finally {
            again.dispose();
        }
    }

    @Test
    void orphansStayUntilRemoved() throws IOException {
        Path file = pin();
        String text = Files.readString(file, StandardCharsets.UTF_8).replace("\"objects\": []",
                "\"objects\": [\n   {\"id\": \"gone/7\", \"removed\": true}]")
                .replace("\"tiles\": []", "\"tiles\": [\n   {\"layer\": \"lava\", \"x\": 1, \"y\": 1, \"gid\": 3}]");
        Files.writeString(file, text, StandardCharsets.UTF_8);
        PinnedLevelSession s = PinnedLevelSession.open(file, () -> manifest[0], steps);
        try {
            assertThat(s.orphans()).containsExactly("tile:lava:1,1", "object:gone/7");
            Files.writeString(s.workMap(), edited(Files.readString(s.workMap(), StandardCharsets.UTF_8)),
                    StandardCharsets.UTF_8);
            assertThat(s.save()).isNull();
            assertThat(s.pinned().changeKeys()).contains("tile:lava:1,1", "object:gone/7").hasSize(6);
            assertThat(s.removeOrphan("object:gone/7")).isNull();
            assertThat(s.orphans()).containsExactly("tile:lava:1,1");
            assertThat(Files.readString(file, StandardCharsets.UTF_8)).doesNotContain("gone/7").contains("lava");
        } finally {
            s.dispose();
        }
    }

    @Test
    void aPinnedLevelBakesWithItsChanges() throws IOException {
        Path file = pin();
        PinnedLevelSession s = PinnedLevelSession.open(file, () -> manifest[0], steps);
        try {
            Files.writeString(s.workMap(), edited(Files.readString(s.workMap(), StandardCharsets.UTF_8)),
                    StandardCharsets.UTF_8);
            assertThat(s.save()).isNull();
            Path[] baked = new Path[1];
            assertThat(s.bake("keep", false, f -> baked[0] = f)).isNull();
            assertThat(baked[0]).isEqualTo(assets.resolve("maps/keep.tmx").toAbsolutePath().normalize());
            assertThat(MapFiles.roundTripProblems(baked[0])).isEmpty();
            assertThat(Files.readString(baked[0], StandardCharsets.UTF_8)).contains("type=\"chest\"",
                    "source=\"dungeon.tsx\"");
            Files.writeString(baked[0], "edited", StandardCharsets.UTF_8);
            baked[0] = null;
            assertThat(s.bake("keep", false, f -> baked[0] = f)).isNull();
            assertThat(s.pendingBake()).as("asks before replacing").isNotNull();
            assertThat(baked[0]).isNull();
        } finally {
            s.dispose();
        }
    }

    /** The Map tab's edits as text: the first tile changed, an object moved one cell, one removed, a chest added. */
    static String edited(String tmx) {
        Matcher csv = Pattern.compile("<data encoding=\"csv\">\\s*(\\d+)").matcher(tmx);
        assertThat(csv.find()).isTrue();
        String gid = csv.group(1).equals("44") ? "43" : "44";
        String out = tmx.substring(0, csv.start(1)) + gid + tmx.substring(csv.end(1));
        Matcher objects = Pattern.compile("(?s)  <object id=\"\\d+\"[^>]*? x=\"([0-9.]+)\".*?</object>\\n").matcher(out);
        assertThat(objects.find()).isTrue();
        int moveStart = objects.start(1);
        int moveEnd = objects.end(1);
        String moved = Integer.toString((int) Float.parseFloat(objects.group(1)) + 16);
        assertThat(objects.find()).isTrue();
        int removeStart = objects.start();
        int removeEnd = objects.end();
        out = out.substring(0, moveStart) + moved + out.substring(moveEnd, removeStart) + out.substring(removeEnd);
        int group = out.indexOf("</objectgroup>");
        return out.substring(0, group) + "  <object id=\"999\" type=\"chest\" x=\"48\" y=\"48\">\n   <point/>\n"
                + "  </object>\n" + out.substring(group);
    }
}
