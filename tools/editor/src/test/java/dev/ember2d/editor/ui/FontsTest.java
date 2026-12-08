package dev.ember2d.editor.ui;

import static org.assertj.core.api.Assertions.assertThat;

import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.type.ImInt;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Loads the bundled fonts into a real ImGui context without a window, and checks the icon code points exist. */
class FontsTest {

    @BeforeEach
    void createContext() {
        ImGui.createContext();
        ImGuiIO io = ImGui.getIO();
        io.setDisplaySize(1280, 720);
        io.setDeltaTime(1f / 60f);
    }

    @AfterEach
    void destroyContext() {
        ImGui.destroyContext();
    }

    @Test
    void bundledFontsLoadWithIcons() {
        ImGuiIO io = ImGui.getIO();
        Fonts.Loaded loaded = Fonts.load(io, 1f);
        io.getFonts().getTexDataAsRGBA32(new ImInt(), new ImInt());
        assertThat(loaded.bundled()).isTrue();
        assertThat(Icons.available()).isTrue();
        assertThat(loaded.ui()).isNotNull();
        assertThat(loaded.uiBold()).isNotNull();
        assertThat(loaded.mono()).isNotNull();
        ImGui.newFrame();
        ImGui.begin("Fonts");
        ImGui.text(Icons.label(Icons.PLAY, "Play"));
        Fonts.bold(() -> ImGui.text("Bold"));
        Fonts.mono(() -> ImGui.text("assets/gfx/player.png"));
        java.util.Map<String, Float> widths = new java.util.LinkedHashMap<>();
        for (String icon : Icons.ALL) {
            widths.put(String.format("U+%04X", icon.codePointAt(0)), ImGui.calcTextSizeX(icon));
        }
        ImGui.end();
        ImGui.render();
        // Lucide glyphs get the fixed advance (GlyphMinAdvanceX); a glyph from Inter's own private-use set would not
        assertThat(widths.values()).allSatisfy(w -> assertThat(w).isEqualTo(Fonts.SIZE));
    }

    @Test
    void everyIconIsInTheIconFontAndTheUiFontsCoverAscii() {
        Set<Integer> icons = cmap(Fonts.resource(Fonts.ICONS));
        for (String icon : Icons.ALL) {
            assertThat(icons).as("U+%04X", icon.codePointAt(0)).contains(icon.codePointAt(0));
        }
        assertThat(new HashSet<>(Icons.ALL)).hasSameSizeAs(Icons.ALL);
        for (String font : new String[] {Fonts.REGULAR, Fonts.SEMIBOLD, Fonts.MONO}) {
            Set<Integer> covered = cmap(Fonts.resource(font));
            for (int c = 0x20; c < 0x7F; c++) {
                assertThat(covered).as("%s U+%04X", font, c).contains(c);
            }
            for (String icon : Icons.ALL) {
                int c = icon.codePointAt(0);
                boolean excluded = c >= (Fonts.ICON_RANGE[0] & 0xFFFF) && c <= (Fonts.ICON_RANGE[1] & 0xFFFF);
                assertThat(excluded || !covered.contains(c)).as("%s covers icon U+%04X", font, c).isTrue();
            }
        }
    }

    @Test
    void assetIconsFollowTypeThenExtension() {
        assertThat(Icons.forAsset("texture", "gfx/a.png")).isEqualTo(Icons.IMAGE);
        assertThat(Icons.forAsset("music", "sfx/a.ogg")).isEqualTo(Icons.AUDIO);
        assertThat(Icons.forAsset("map", "maps/a.tmx")).isEqualTo(Icons.MAP);
        assertThat(Icons.forAsset("prefab", "prefabs/a.prefab.json")).isEqualTo(Icons.PREFAB);
        assertThat(Icons.forAsset(null, "data/a.json")).isEqualTo(Icons.FILE_TEXT);
        assertThat(Icons.forAsset(null, "gfx/a.PNG")).isEqualTo(Icons.IMAGE);
        assertThat(Icons.forAsset(null, "x.bin")).isEqualTo(Icons.FILE);
    }

    /** The BMP code points of a TrueType font's format-4 cmap subtable. */
    static Set<Integer> cmap(byte[] ttf) {
        ByteBuffer b = ByteBuffer.wrap(ttf);
        int tables = b.getShort(4) & 0xFFFF;
        int cmap = -1;
        for (int i = 0; i < tables; i++) {
            int rec = 12 + i * 16;
            if (new String(ttf, rec, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("cmap")) {
                cmap = b.getInt(rec + 8);
            }
        }
        assertThat(cmap).as("cmap table").isPositive();
        int subtables = b.getShort(cmap + 2) & 0xFFFF;
        Set<Integer> result = new HashSet<>();
        for (int i = 0; i < subtables; i++) {
            int offset = cmap + b.getInt(cmap + 4 + i * 8 + 4);
            if ((b.getShort(offset) & 0xFFFF) != 4) {
                continue;
            }
            int segments = (b.getShort(offset + 6) & 0xFFFF) / 2;
            int ends = offset + 14;
            int starts = ends + segments * 2 + 2;
            int deltas = starts + segments * 2;
            int ranges = deltas + segments * 2;
            for (int s = 0; s < segments; s++) {
                int end = b.getShort(ends + s * 2) & 0xFFFF;
                int start = b.getShort(starts + s * 2) & 0xFFFF;
                int delta = b.getShort(deltas + s * 2);
                int rangeOffset = b.getShort(ranges + s * 2) & 0xFFFF;
                for (int c = start; c <= end && c != 0xFFFF; c++) {
                    int glyph;
                    if (rangeOffset == 0) {
                        glyph = (c + delta) & 0xFFFF;
                    } else {
                        int at = ranges + s * 2 + rangeOffset + (c - start) * 2;
                        glyph = b.getShort(at) & 0xFFFF;
                        if (glyph != 0) {
                            glyph = (glyph + delta) & 0xFFFF;
                        }
                    }
                    if (glyph != 0) {
                        result.add(c);
                    }
                }
            }
        }
        return result;
    }
}
