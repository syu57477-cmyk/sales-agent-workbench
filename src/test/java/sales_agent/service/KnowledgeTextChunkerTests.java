package sales_agent.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KnowledgeTextChunkerTests {

    private final KnowledgeTextChunker chunker = new KnowledgeTextChunker();

    @Test
    void shortTextProducesOneTrimmedChunk() {
        var result = chunker.chunk("  short knowledge  ");

        assertThat(result.content()).isEqualTo("short knowledge");
        assertThat(result.chunks()).hasSize(1);
        assertThat(result.chunks().getFirst().chunkIndex()).isZero();
        assertThat(result.chunks().getFirst().content()).isEqualTo("short knowledge");
    }

    @Test
    void longTextProducesMultipleChunksWithContinuousIndexes() {
        var result = chunker.chunk("a".repeat(2_000));

        assertThat(result.chunks()).hasSize(3);
        assertThat(result.chunks()).extracting(KnowledgeTextChunker.TextChunk::chunkIndex)
                .containsExactly(0, 1, 2);
        assertThat(result.chunks().get(0).content()).hasSize(800);
        assertThat(result.chunks().get(1).content()).hasSize(800);
        assertThat(result.chunks().get(2).content()).hasSize(600);
    }

    @Test
    void adjacentChunksOverlapByOneHundredCodePoints() {
        String content = distinctCodePoints(1_500);
        var chunks = chunker.chunk(content).chunks();

        int[] first = chunks.get(0).content().codePoints().toArray();
        int[] second = chunks.get(1).content().codePoints().toArray();
        assertThat(first).isNotEmpty();
        assertThat(second).isNotEmpty();
        assertThat(java.util.Arrays.copyOfRange(first, 700, 800))
                .containsExactly(java.util.Arrays.copyOfRange(second, 0, 100));
    }

    @Test
    void chineseAndEmojiRemainValidCodePoints() {
        String content = "知识😀".repeat(400);
        var result = chunker.chunk(content);

        assertThat(result.chunks()).hasSizeGreaterThan(1);
        String first = result.chunks().getFirst().content();
        assertThat(first.codePointCount(0, first.length())).isEqualTo(800);
        assertThat(first).doesNotContain("�");
        assertThat(result.chunks()).allSatisfy(chunk ->
                assertThat(chunk.content()).doesNotContain("�"));
    }

    @Test
    void blankTextIsRejected() {
        assertThatThrownBy(() -> chunker.chunk(" \n\t "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void oversizedTextIsRejectedByCodePointCount() {
        assertThatThrownBy(() -> chunker.chunk("文".repeat(100_001)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void equalInputAlwaysProducesEqualChunks() {
        String content = "deterministic".repeat(200);
        assertThat(chunker.chunk(content)).isEqualTo(chunker.chunk(content));
    }

    private String distinctCodePoints(int count) {
        StringBuilder value = new StringBuilder();
        for (int index = 0; index < count; index++) {
            value.appendCodePoint(0x4E00 + (index % 2_000));
        }
        return value.toString();
    }
}
