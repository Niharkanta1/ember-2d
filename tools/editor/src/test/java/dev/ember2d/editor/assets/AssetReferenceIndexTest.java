package dev.ember2d.editor.assets;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** References from data files to assets (F-055), one fixture per user type. */
class AssetReferenceIndexTest {

    @TempDir
    Path assets;

    void write(String path, String text) throws IOException {
        Path file = assets.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    @BeforeEach
    void setUp() throws IOException {
        write("manifest.json", """
                { "version": 1, "assets": [
                  {"id": "tex.coin", "path": "gfx/coin.png", "type": "texture"},
                  {"id": "atlas.items", "path": "gfx/items.atlas", "type": "atlas"},
                  {"id": "font.ui", "path": "fonts/ui.fnt", "type": "font"},
                  {"id": "music.theme", "path": "music/theme.ogg", "type": "music"},
                  {"id": "map.level1", "path": "maps/level1.tmx", "type": "map"},
                  {"id": "anim.hero", "path": "anim/hero.clips.json", "type": "clips"},
                  {"id": "asm.hero", "path": "anim/hero.asm.json", "type": "asm"},
                  {"id": "shader.glow.frag", "path": "shaders/glow.frag", "type": "shader"},
                  {"id": "material.glow", "path": "shaders/glow.material.json", "type": "material"},
                  {"id": "coin", "path": "prefabs/coin.json", "type": "prefab"},
                  {"id": "scene.main", "path": "scenes/main.scene.json", "type": "scene"}
                ] }""");
        write("gfx/coin.png", "x");
        write("gfx/items.atlas", "\nitems.png\nsize: 4,4\nfilter: Nearest,Nearest\ngem\n  xy: 0, 0\nstar\nbounds:0,0,1,1\n");
        write("gfx/items.png", "x");
        write("fonts/ui.fnt", "page id=0 file=\"ui.png\"\n");
        write("fonts/ui.png", "x");
        write("music/theme.ogg", "x");
        write("shaders/glow.frag", "x");
        write("shaders/glow.material.json", """
                { "fragment": "shader.glow.frag", "textures": { "u_noise": "tex.coin", "u_bad": "tex.nope" } }""");
        write("anim/hero.clips.json", """
                { "version": 1, "clips": { "run": {"sheet": "tex.coin", "frames": [0, 1]},
                  "spin": {"atlas": "atlas.items", "region": "gem"} } }""");
        write("anim/hero.asm.json", "{ \"version\": 1, \"clipSet\": \"anim.hero\", \"states\": {} }");
        write("prefabs/coin.json", """
                { "version": 1, "components": { "Sprite": { "regionId": "atlas.items/gem" },
                  "Pickup": { "sounds": ["sfx.ding", "plain words"], "note": "hero.png", "icon": "tex.coin2" } } }""");
        write("scenes/main.scene.json", """
                {
                "version": 1,
                "settings": { "map": "map.level1", "music": { "id": "music.theme", "fade": 1 } },
                "entities": [
                	{ "id": "a7c1d2e3-0000", "name": "Coin", "prefab": "coin", "components": {
                		"Sprite": { "regionId": "atlas.items/ruby" },
                		"Text": { "font": "font.ui", "text": "Hello. World" },
                		"Glow": { "material": "material.wind" } } },
                	{ "id": "b2", "prefab": "ghost" }
                ]
                }""");
        write("maps/level1.tmx", """
                <?xml version="1.0" encoding="UTF-8"?>
                <map version="1.10" orientation="orthogonal" width="2" height="2" tilewidth="16" tileheight="16">
                 <properties><property name="music" value="music.theme"/></properties>
                 <tileset firstgid="1" source="../tiles/ground.tsx"/>
                 <imagelayer id="2" name="sky"><image source="../gfx/sky.png"/></imagelayer>
                 <objectgroup id="3" name="things">
                  <object id="12" type="coin" x="1" y="1"/>
                  <object id="13" class="spawn" x="1" y="1"/>
                 </objectgroup>
                </map>""");
        write("tiles/ground.tsx", """
                <?xml version="1.0" encoding="UTF-8"?>
                <tileset version="1.10" name="ground" tilewidth="16" tileheight="16" tilecount="1" columns="1">
                 <image source="ground.png" width="16" height="16"/>
                </tileset>""");
        write("tiles/ground.png", "x");
        write("maps/level2.tmj", """
                { "layers": [ { "type": "objectgroup", "objects": [
                    { "id": 4, "type": "coin", "x": 0, "y": 0 } ] } ],
                  "tilesets": [ { "firstgid": 1, "source": "../tiles/ground.tsx" } ],
                  "properties": [ { "name": "music", "type": "string", "value": "music.gone" } ] }""");
        write("data/items.json", "{ \"icon\": \"tex.coin\" }");
    }

    private AssetReferenceIndex build() throws IOException {
        return AssetReferenceIndex.build(assets, AssetIndex.scan(assets), null);
    }

    @Test
    void scenesReferToSettingsPrefabsAndComponentStrings() throws IOException {
        AssetReferenceIndex refs = build();

        assertThat(refs.usersOf("map.level1")).extracting(AssetRef::location)
                .containsExactly("scene main · settings · map");
        assertThat(refs.usersOf("music.theme")).extracting(AssetRef::location)
                .containsExactlyInAnyOrder("scene main · settings · music", "maps/level1.tmx · property music");
        List<AssetRef> coin = refs.usesOfEntity("scenes/main.scene.json", "a7c1d2e3-0000");
        assertThat(coin).extracting(AssetRef::location).containsExactly(
                "scene main · entity \"Coin\" (a7c1d2e3) · prefab",
                "scene main · entity \"Coin\" (a7c1d2e3) · Sprite.regionId",
                "scene main · entity \"Coin\" (a7c1d2e3) · Text.font",
                "scene main · entity \"Coin\" (a7c1d2e3) · Glow.material");
        AssetRef ruby = coin.get(1);
        assertThat(ruby.target()).isEqualTo("atlas.items");
        assertThat(ruby.region()).isEqualTo("ruby");
        assertThat(ruby.state()).isEqualTo(AssetRef.State.MISSING_REGION);
        assertThat(ruby.pointer()).containsExactly("entities", "#0", "components", "Sprite", "regionId");
        assertThat(coin.get(3).state()).as("built-in material").isEqualTo(AssetRef.State.OK);
        assertThat(refs.usesOfEntity("scenes/main.scene.json", "b2")).singleElement()
                .satisfies(r -> {
                    assertThat(r.kind()).isEqualTo(RefKind.PREFAB);
                    assertThat(r.state()).isEqualTo(AssetRef.State.MISSING_ID);
                });
        assertThat(refs.usersOf("coin")).extracting(AssetRef::user).containsExactlyInAnyOrder(
                "scenes/main.scene.json", "maps/level1.tmx", "maps/level2.tmj");
    }

    @Test
    void prefabStringsMatchIdsRegionsAndKnownPrefixesOnly() throws IOException {
        List<AssetRef> uses = build().usesOf("prefabs/coin.json");

        // "sfx" is not a prefix the manifest uses, so "sfx.ding" is not a reference; words and file names never are
        assertThat(uses).extracting(AssetRef::location).containsExactly(
                "prefab coin · Sprite.regionId", "prefab coin · Pickup.icon");
        assertThat(uses.get(0).state()).isEqualTo(AssetRef.State.OK);
        assertThat(uses.get(0).opener()).isEqualTo(new Opener(Opener.Kind.PREFAB, "prefabs/coin.json", "coin"));
        assertThat(uses.get(1).state()).as("tex. is a manifest prefix").isEqualTo(AssetRef.State.MISSING_ID);
        assertThat(uses.get(1).target()).isEqualTo("tex.coin2");
    }

    @Test
    void clipsStateMachinesAndMaterials() throws IOException {
        AssetReferenceIndex refs = build();

        assertThat(refs.usesOf("anim/hero.clips.json")).extracting(AssetRef::location, AssetRef::target).containsExactly(
                org.assertj.core.groups.Tuple.tuple("anim/hero.clips.json · clips.run.sheet", "tex.coin"),
                org.assertj.core.groups.Tuple.tuple("anim/hero.clips.json · clips.spin.atlas", "atlas.items"));
        assertThat(refs.usesOf("anim/hero.asm.json")).singleElement()
                .satisfies(r -> assertThat(r.target()).isEqualTo("anim.hero"));
        List<AssetRef> material = refs.usesOf("shaders/glow.material.json");
        assertThat(material).extracting(AssetRef::target)
                .containsExactly("shader.glow.frag", "tex.coin", "tex.nope");
        assertThat(material.get(2).state()).isEqualTo(AssetRef.State.MISSING_ID);
        assertThat(material.get(2).pointer()).containsExactly("textures", "u_bad");
        assertThat(refs.usesOf("data/items.json")).as("the game's own JSON is not read").isEmpty();
    }

    @Test
    void tiledFilesReferToFilesPrefabsAndIds() throws IOException {
        AssetReferenceIndex refs = build();

        List<AssetRef> tmx = refs.usesOf("maps/level1.tmx");
        assertThat(tmx).extracting(AssetRef::location).containsExactly(
                "maps/level1.tmx · property music", "maps/level1.tmx · tileset 1", "maps/level1.tmx · image",
                "maps/level1.tmx · object 12 · class");
        assertThat(refs.usersOfFile("tiles/ground.tsx")).extracting(AssetRef::user)
                .containsExactlyInAnyOrder("maps/level1.tmx", "maps/level2.tmj");
        assertThat(refs.usersOfFile("gfx/sky.png")).singleElement()
                .satisfies(r -> assertThat(r.state()).isEqualTo(AssetRef.State.MISSING_FILE));
        assertThat(refs.usersOfFile("tiles/ground.png")).singleElement()
                .satisfies(r -> assertThat(r.user()).isEqualTo("tiles/ground.tsx"));
        assertThat(tmx.get(0).rewritable()).isFalse();
        assertThat(tmx.get(3).opener()).isEqualTo(new Opener(Opener.Kind.MAP, "maps/level1.tmx", null));
        assertThat(refs.usesOf("maps/level2.tmj")).extracting(AssetRef::state).contains(AssetRef.State.MISSING_ID);
    }

    @Test
    void filesLoadedByAnotherAssetAreUsedByIt() throws IOException {
        AssetReferenceIndex refs = build();
        assertThat(refs.usersOfFile("gfx/items.png")).extracting(AssetRef::user).containsExactly("gfx/items.atlas");
        assertThat(refs.usersOfFile("fonts/ui.png")).extracting(AssetRef::user).containsExactly("fonts/ui.fnt");
        assertThat(refs.regionsOf("atlas.items")).containsExactly("gem", "star");
    }

    @Test
    void unchangedFilesComeFromTheCacheAndBrokenFilesAreListed() throws IOException {
        AssetReferenceIndex first = build();
        assertThat(first.parsedThisBuild()).contains("scenes/main.scene.json", "maps/level1.tmx");

        write("prefabs/coin.json", "{ \"components\": ");
        Files.setLastModifiedTime(assets.resolve("prefabs/coin.json"), FileTime.from(Instant.now().plusSeconds(5)));
        AssetReferenceIndex second = AssetReferenceIndex.build(assets, AssetIndex.scan(assets), first);

        assertThat(second.parsedThisBuild()).containsExactly("prefabs/coin.json");
        assertThat(second.unreadable()).singleElement().asString().startsWith("prefabs/coin.json: ");
        assertThat(second.usesOf("scenes/main.scene.json")).hasSameSizeAs(first.usesOf("scenes/main.scene.json"));
    }

    @Test
    void resolvesRelativePaths() {
        assertThat(AssetReferenceIndex.resolve("maps/", "../tiles/a.tsx")).isEqualTo("tiles/a.tsx");
        assertThat(AssetReferenceIndex.resolve("", "./a.png")).isEqualTo("a.png");
        assertThat(AssetReferenceIndex.resolve("a/b/", "..\\c.png")).isEqualTo("a/c.png");
    }
}
