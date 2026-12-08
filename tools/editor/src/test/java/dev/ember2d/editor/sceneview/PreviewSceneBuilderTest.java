package dev.ember2d.editor.sceneview;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.EcsSceneDocument;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** What the Scene View draws for a scene (F-050): inline and prefab entities, markers and missing assets. */
class PreviewSceneBuilderTest {

    private static final String SCHEMA = """
            {"version": 1, "components": [],
             "prefabs": {"coin": {"Sprite": {"regionId": "atlas.items/coin", "origin": [8, 8], "z": 2},
                                  "Transform": {"scale": [2, 2], "rotation": 45}},
                         "sign": {"Text": {"font": "font.pixel", "text": "Shop", "align": "CENTER"}}}}
            """;
    private static final Set<String> MANIFEST = Set.of("atlas.items", "tex.hero", "font.pixel");

    private final ComponentSchemaDocument schema;
    private final List<String> problems = new ArrayList<>();

    PreviewSceneBuilderTest() throws IOException {
        schema = ComponentSchemaDocument.parse(SCHEMA, "schema");
    }

    private EcsSceneDocument scene() {
        EcsSceneDocument document = EcsSceneDocument.empty().addEntity().addEntity().addEntity().addEntity();
        List<EcsSceneDocument.EntityDocument> e = document.entities();
        return document
                .updateEntity(e.get(0).id(), "Hero", List.of())
                .updatePlacement(e.get(0).id(), null, 3f, 4f)
                .addComponent(e.get(0).id(), "Sprite")
                .updateComponent(e.get(0).id(), "Sprite",
                        "{\"regionId\": \"tex.hero\", \"flipX\": true, \"tint\": \"#ff000080\", \"layer\": \"fg\"}")
                .updateEntity(e.get(1).id(), "Coin", List.of())
                .updatePlacement(e.get(1).id(), "coin", 5f, 1f)
                .addComponent(e.get(1).id(), "Sprite")
                .updateComponent(e.get(1).id(), "Sprite", "{\"z\": 7}")
                .updateEntity(e.get(2).id(), "Spawn", List.of())
                .addComponent(e.get(2).id(), "Health")
                .updateEntity(e.get(3).id(), "Ghost", List.of())
                .addComponent(e.get(3).id(), "Sprite")
                .updateComponent(e.get(3).id(), "Sprite", "{\"regionId\": \"tex.ghost\"}");
    }

    @Test
    void inlineEntitiesKeepTheirOwnValues() {
        List<PreviewSceneBuilder.PreviewItem> items = PreviewSceneBuilder.build(scene(), schema, MANIFEST::contains,
                problems::add);
        PreviewSceneBuilder.PreviewItem hero = items.get(0);
        assertThat(hero.name()).isEqualTo("Hero");
        assertThat(hero.x()).isEqualTo(3f);
        assertThat(hero.y()).isEqualTo(4f);
        assertThat(hero.sprite().regionId()).isEqualTo("tex.hero");
        assertThat(hero.sprite().flipX()).isTrue();
        assertThat(hero.sprite().tint()).containsExactly(1f, 0f, 0f, 128 / 255f);
        assertThat(hero.sprite().layer()).isEqualTo("fg");
        assertThat(hero.sprite().missing()).isFalse();
        assertThat(hero.marker()).isFalse();
    }

    @Test
    void prefabEntitiesUseThePrefabWithTheScenesFieldsOnTop() {
        List<PreviewSceneBuilder.PreviewItem> items = PreviewSceneBuilder.build(scene(), schema, MANIFEST::contains,
                problems::add);
        PreviewSceneBuilder.PreviewItem coin = items.get(1);
        assertThat(coin.sprite().regionId()).isEqualTo("atlas.items/coin");
        assertThat(coin.sprite().originX()).isEqualTo(8f);
        assertThat(coin.sprite().z()).isEqualTo(7f);   // the scene's override
        assertThat(coin.scaleX()).isEqualTo(2f);
        assertThat(coin.rotation()).isEqualTo(45f);
        assertThat(coin.sprite().layer()).isEqualTo("world");

        // without a schema the prefab's payloads are unknown: only the scene's fields remain
        List<PreviewSceneBuilder.PreviewItem> bare = PreviewSceneBuilder.build(scene(), null, MANIFEST::contains,
                problems::add);
        assertThat(bare.get(1).marker()).isTrue();
    }

    @Test
    void entitiesWithNothingDrawableAreMarkers() {
        List<PreviewSceneBuilder.PreviewItem> items = PreviewSceneBuilder.build(scene(), schema, MANIFEST::contains,
                problems::add);
        assertThat(items.get(2).marker()).isTrue();
        assertThat(items.get(2).name()).isEqualTo("Spawn");

        EcsSceneDocument noFont = EcsSceneDocument.empty().addEntity();
        String id = noFont.entities().get(0).id();
        noFont = noFont.addComponent(id, "Text").updateComponent(id, "Text", "{\"text\": \"Hi\"}");
        assertThat(PreviewSceneBuilder.build(noFont, schema, MANIFEST::contains, problems::add).get(0).marker())
                .isTrue();
    }

    @Test
    void assetsTheManifestDoesNotListAreReportedAndMarkedMissing() {
        List<PreviewSceneBuilder.PreviewItem> items = PreviewSceneBuilder.build(scene(), schema, MANIFEST::contains,
                problems::add);
        assertThat(items.get(3).sprite().missing()).isTrue();
        assertThat(problems).containsExactly("Entity Ghost: Sprite.regionId 'tex.ghost' is not in the manifest");
        assertThat(PreviewSceneBuilder.assetIds(items)).containsExactly("tex.hero", "atlas.items");
    }

    @Test
    void prefabTextUsesTheSchemasValues() {
        EcsSceneDocument document = EcsSceneDocument.empty().addEntity();
        String id = document.entities().get(0).id();
        document = document.updatePlacement(id, "sign", 0f, 0f);
        PreviewSceneBuilder.PreviewItem sign = PreviewSceneBuilder.build(document, schema, MANIFEST::contains,
                problems::add).get(0);
        assertThat(sign.text().text()).isEqualTo("Shop");
        assertThat(sign.text().align()).isEqualTo("CENTER");
        assertThat(sign.text().scale()).isEqualTo(1f);
        assertThat(PreviewSceneBuilder.assetIds(List.of(sign))).containsExactly("font.pixel");
    }
    @Test
    void spritesCarryTheirMaterialAndGameMaterialsAreLoaded() {
        EcsSceneDocument document = EcsSceneDocument.empty().addEntity().addEntity();
        List<EcsSceneDocument.EntityDocument> e = document.entities();
        document = document.addComponent(e.get(0).id(), "Sprite")
                .updateComponent(e.get(0).id(), "Sprite", "{\"regionId\": \"tex.hero\", \"materialId\": "
                        + "\"material.glow\", \"params\": {\"u_strength\": 1.5, \"u_tint\": \"#ff0000ff\", "
                        + "\"u_dir\": [1, 0]}}")
                .addComponent(e.get(1).id(), "Sprite")
                .updateComponent(e.get(1).id(), "Sprite",
                        "{\"regionId\": \"tex.hero\", \"materialId\": \"material.water\"}");
        List<PreviewSceneBuilder.PreviewItem> items = PreviewSceneBuilder.build(document, schema,
                id -> MANIFEST.contains(id) || id.equals("material.glow"), problems::add);
        PreviewSceneBuilder.SpriteItem glow = items.get(0).sprite();
        assertThat(glow.materialId()).isEqualTo("material.glow");
        dev.ember2d.render.MaterialParams params = PreviewSceneBuilder.params(glow.paramsJson());
        assertThat(params.size()).isEqualTo(3);
        assertThat(params.get("u_strength", 0f)).isEqualTo(1.5f);
        assertThat(items.get(1).sprite().paramsJson()).isNull();
        assertThat(PreviewSceneBuilder.params(null).isEmpty()).isTrue();
        assertThat(PreviewSceneBuilder.assetIds(items)).containsExactly("tex.hero", "material.glow");
    }
}
