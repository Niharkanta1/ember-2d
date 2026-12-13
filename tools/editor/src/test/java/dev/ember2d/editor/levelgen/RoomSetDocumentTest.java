package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Room Set tab's document (F-074): lossless edits in the runtime's format, checks and undo. */
class RoomSetDocumentTest {

    @TempDir
    Path temp;

    private Path write(String text) throws IOException {
        Path file = temp.resolve("set.rooms.json");
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void untouchedSetsAreWrittenAsTheyWere() throws IOException {
        String text = "{\n \"version\": 1,\n \"note\": \"kept\",\n \"rooms\": [\n  {\n   \"map\": \"room.a\",\n"
                + "   \"weight\": 2.5,\n   \"custom\": [1, 2]\n  }\n ]\n}\n";
        RoomSetDocument doc = RoomSetDocument.load(write(text));
        assertThat(doc.text()).isEqualTo(text);
        assertThat(doc.dirty()).isFalse();
        assertThat(doc.entries()).containsExactly(new RoomSetDocument.Entry("room.a", null, 2.5f, null, null, null));
        assertThatThrownBy(() -> RoomSetDocument.load(write("[1]"))).isInstanceOf(IOException.class)
                .hasMessageContaining("JSON object");
    }

    @Test
    void generatedRoomEntriesAreKeptAndListed() throws IOException {
        // F-077: an entry with a room graph instead of a map
        String text = "{\n \"version\": 1,\n \"rooms\": [\n  {\"map\": \"room.a\"},\n"
                + "  {\"graph\": \"levelgen/cave_room\", \"count\": 2, \"weight\": 2}\n ]\n}\n";
        RoomSetDocument doc = RoomSetDocument.load(write(text));
        assertThat(doc.entries()).containsExactly(new RoomSetDocument.Entry("room.a", null, null, null, null, null),
                new RoomSetDocument.Entry(null, null, 2f, null, null, null, "levelgen/cave_room", 2));
        assertThat(doc.maps()).containsExactly("room.a");
        doc.add("room.b");
        assertThat(doc.text()).contains("\"graph\": \"levelgen/cave_room\"", "\"count\": 2");
    }

    @Test
    void editsWriteTheRuntimeFormatAndUndo() throws IOException {
        RoomSetDocument doc = RoomSetDocument.load(write(RoomSetDocument.emptySet()));
        doc.add("room.a");
        doc.add("room.b");
        doc.add("room.c");
        doc.setOverride(1, "max", "1");
        doc.setOverride(1, "tags", "start, boss ,");
        doc.setOverride(1, "weight", "0.25");
        doc.setOverride(1, "difficulty", "3");
        assertThat(doc.entries().get(1)).isEqualTo(new RoomSetDocument.Entry("room.b",
                java.util.List.of("start", "boss"), 0.25f, null, 1, 3f));
        // keys in the runtime's documented order whatever order they were set in
        String text = doc.text();
        assertThat(text.indexOf("\"tags\"")).isLessThan(text.indexOf("\"weight\""));
        assertThat(text.indexOf("\"weight\"")).isLessThan(text.indexOf("\"max\""));
        assertThat(text.indexOf("\"max\"")).isLessThan(text.indexOf("\"difficulty\""));

        assertThatThrownBy(() -> doc.setOverride(0, "weight", "0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> doc.setOverride(0, "min", "-2")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> doc.setOverride(0, "min", "1.5")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> doc.setOverride(0, "colour", "red")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> doc.setOverride(9, "max", "1")).isInstanceOf(IllegalArgumentException.class);

        doc.move(2, 0);
        assertThat(doc.maps()).containsExactly("room.c", "room.a", "room.b");
        doc.remove(1);
        assertThat(doc.maps()).containsExactly("room.c", "room.b");
        doc.setOverride(1, "max", "");
        assertThat(doc.entries().get(1).max()).isNull();
        doc.undo();
        assertThat(doc.entries().get(1).max()).isEqualTo(1);
        doc.undo();
        doc.undo();
        assertThat(doc.maps()).containsExactly("room.a", "room.b", "room.c");
        doc.redo();
        assertThat(doc.maps()).containsExactly("room.c", "room.a", "room.b");

        assertThat(doc.dirty()).isTrue();
        doc.save();
        assertThat(doc.dirty()).isFalse();
        RoomSetDocument again = RoomSetDocument.load(doc.file());
        assertThat(again.entries()).isEqualTo(doc.entries());
    }
}
