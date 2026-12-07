package dev.ember2d.editor.scene;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EntityFilterTest {

    private static final EcsSceneDocument.EntityDocument PLAYER = entity("e-player", "Player", "player", "persistent");
    private static final EcsSceneDocument.EntityDocument SLIME = entity("e-slime", "Slime", "enemy");
    private static final EcsSceneDocument.EntityDocument COIN = entity("e-coin", "Coin");
    private static final EcsSceneDocument DOCUMENT = new EcsSceneDocument(List.of(PLAYER, SLIME, COIN));

    @Test
    void emptyOrBlankQueryReturnsEveryEntityInOrder() {
        assertThat(EntityFilter.apply(DOCUMENT, "")).containsExactly(PLAYER, SLIME, COIN);
        assertThat(EntityFilter.apply(DOCUMENT, "   ")).containsExactly(PLAYER, SLIME, COIN);
        assertThat(EntityFilter.apply(DOCUMENT, null)).containsExactly(PLAYER, SLIME, COIN);
    }

    @Test
    void matchesNameIdAndTagsCaseInsensitively() {
        assertThat(EntityFilter.apply(DOCUMENT, "PLAY")).containsExactly(PLAYER);
        assertThat(EntityFilter.apply(DOCUMENT, "e-coin")).containsExactly(COIN);
        assertThat(EntityFilter.apply(DOCUMENT, "enemy")).containsExactly(SLIME);
    }

    @Test
    void tagPrefixMatchesTagsOnly() {
        assertThat(EntityFilter.apply(DOCUMENT, "tag:enemy")).containsExactly(SLIME);
        assertThat(EntityFilter.apply(DOCUMENT, "Tag: PERSIST")).containsExactly(PLAYER);
        assertThat(EntityFilter.apply(DOCUMENT, "tag:coin")).isEmpty();
    }

    @Test
    void bareTagPrefixReturnsTaggedEntities() {
        assertThat(EntityFilter.apply(DOCUMENT, "tag:")).containsExactly(PLAYER, SLIME);
    }

    @Test
    void unmatchedQueryReturnsEmptyList() {
        assertThat(EntityFilter.apply(DOCUMENT, "dragon")).isEmpty();
    }

    private static EcsSceneDocument.EntityDocument entity(String id, String name, String... tags) {
        return new EcsSceneDocument.EntityDocument(id, name, List.of(tags), null, 0f, 0f, Map.of());
    }
}
