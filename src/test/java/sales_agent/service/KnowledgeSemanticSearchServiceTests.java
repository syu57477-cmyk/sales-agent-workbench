package sales_agent.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sales_agent.entity.AuthoritativeKnowledgeChunk;
import sales_agent.mapper.KnowledgeChunkMapper;
import sales_agent.rag.KnowledgeEmbeddingService;
import sales_agent.rag.KnowledgeRagProperties;
import sales_agent.rag.KnowledgeVectorIndex;
import sales_agent.rag.KnowledgeVectorPoint;
import sales_agent.rag.VectorSearchHit;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KnowledgeSemanticSearchServiceTests {

    private KnowledgeChunkMapper chunkMapper;
    private FakeVectorIndex vectorIndex;
    private KnowledgeRagProperties properties;
    private KnowledgeSemanticSearchService service;

    @BeforeEach
    void setUp() {
        chunkMapper = mock(KnowledgeChunkMapper.class);
        vectorIndex = new FakeVectorIndex();
        properties = new KnowledgeRagProperties();
        properties.setMinimumScore(0.35);
        properties.setCandidateMultiplier(4);
        KnowledgeEmbeddingService embeddings = new KnowledgeEmbeddingService(
                texts -> texts.stream().map(ignored -> validVector()).toList(), properties);
        service = new KnowledgeSemanticSearchService(embeddings, vectorIndex, chunkMapper, properties);
    }

    @Test
    void normalizesQueryAndReturnsAuthoritativeMysqlContent() {
        vectorIndex.hits = List.of(hit(1, 11, 0, 1, 0.9));
        when(chunkMapper.findAuthoritativeChunk(1L, 11L, 1, "Qwen/Qwen3-Embedding-0.6B"))
                .thenReturn(Optional.of(chunk(1, 11, 0, "价格手册", "权威正文")));

        var response = service.search("  企业版价格  ", 5);

        assertThat(response.query()).isEqualTo("企业版价格");
        assertThat(response.items()).singleElement().satisfies(item -> {
            assertThat(item.content()).isEqualTo("权威正文");
            assertThat(item.score()).isEqualTo(0.9);
        });
    }

    @Test
    void sortsByScoreThenStableDocumentChunkAndIdOrder() {
        vectorIndex.hits = List.of(
                hit(2, 21, 0, 1, 0.8), hit(1, 13, 1, 1, 0.8),
                hit(1, 12, 1, 1, 0.8), hit(3, 31, 0, 1, 0.9));
        when(chunkMapper.findAuthoritativeChunk(anyLong(), anyLong(), anyLong(), anyString()))
                .thenAnswer(invocation -> Optional.of(chunk(invocation.getArgument(0), invocation.getArgument(1),
                        invocation.<Long>getArgument(1).intValue(), "title", "content")));

        var items = service.search("query", 10).items();

        assertThat(items).extracting(item -> item.chunkId()).containsExactly(31L, 12L, 13L, 21L);
    }

    @Test
    void dropsScoresBelowThresholdAndNonFiniteScores() {
        vectorIndex.hits = List.of(
                hit(1, 11, 0, 1, 0.34), hit(1, 12, 1, 1, Double.NaN),
                hit(1, 13, 2, 1, Double.POSITIVE_INFINITY));

        assertThat(service.search("query", 5).items()).isEmpty();
    }

    @Test
    void removesDuplicateChunkHits() {
        vectorIndex.hits = List.of(hit(1, 11, 0, 1, 0.9), hit(1, 11, 0, 1, 0.8));
        when(chunkMapper.findAuthoritativeChunk(1L, 11L, 1, "Qwen/Qwen3-Embedding-0.6B"))
                .thenReturn(Optional.of(chunk(1, 11, 0, "title", "content")));

        assertThat(service.search("query", 5).items()).hasSize(1);
    }

    @Test
    void dropsOrphanStaleFailedOrWrongModelHitsWhenMysqlRejectsThem() {
        vectorIndex.hits = List.of(hit(1, 11, 0, 99, 0.9), hit(2, 21, 0, 1, 0.8));
        when(chunkMapper.findAuthoritativeChunk(anyLong(), anyLong(), anyLong(), anyString()))
                .thenReturn(Optional.empty());

        assertThat(service.search("query", 5).items()).isEmpty();
    }

    @Test
    void limitsFinalItemsAfterAuthoritativeFiltering() {
        vectorIndex.hits = List.of(hit(1, 11, 0, 1, 0.9), hit(1, 12, 1, 1, 0.8));
        when(chunkMapper.findAuthoritativeChunk(anyLong(), anyLong(), anyLong(), anyString()))
                .thenAnswer(invocation -> Optional.of(chunk(1, invocation.getArgument(1), 0, "t", "c")));

        assertThat(service.search("query", 1).items()).hasSize(1)
                .extracting(item -> item.chunkId()).containsExactly(11L);
    }

    @Test
    void requestsOversampledCandidatesWithConfiguredThreshold() {
        service.search("query", 5);

        assertThat(vectorIndex.requestedLimit).isEqualTo(20);
        assertThat(vectorIndex.requestedMinimumScore).isEqualTo(0.35);
    }

    @Test
    void capsCandidateRequestAtEighty() {
        properties.setCandidateMultiplier(10);

        service.search("query", 20);

        assertThat(vectorIndex.requestedLimit).isEqualTo(80);
    }

    @Test
    void rejectsBlankOversizedAndInvalidLimit() {
        assertThatThrownBy(() -> service.search("  ", 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.search("😀".repeat(2_001), 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.search("query", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.search("query", 21)).isInstanceOf(IllegalArgumentException.class);
    }

    private VectorSearchHit hit(long documentId, long chunkId, int chunkIndex, long version, double score) {
        return new VectorSearchHit(documentId, chunkId, chunkIndex, version, "Qwen/Qwen3-Embedding-0.6B", score);
    }

    private AuthoritativeKnowledgeChunk chunk(long documentId, long chunkId, int chunkIndex,
                                               String title, String content) {
        AuthoritativeKnowledgeChunk chunk = new AuthoritativeKnowledgeChunk();
        chunk.setDocumentId(documentId);
        chunk.setChunkId(chunkId);
        chunk.setChunkIndex(chunkIndex);
        chunk.setTitle(title);
        chunk.setContent(content);
        chunk.setIndexVersion(1);
        chunk.setEmbeddingModel("Qwen/Qwen3-Embedding-0.6B");
        return chunk;
    }

    private static float[] validVector() {
        float[] vector = new float[1024];
        vector[0] = 1;
        return vector;
    }

    private static final class FakeVectorIndex implements KnowledgeVectorIndex {
        private List<VectorSearchHit> hits = new ArrayList<>();
        private int requestedLimit;
        private double requestedMinimumScore;

        @Override public void initialize() { }
        @Override public void replaceDocument(Long documentId, List<KnowledgeVectorPoint> points) { }
        @Override public void deleteDocument(Long documentId) { }

        @Override
        public List<VectorSearchHit> search(float[] queryVector, int limit, double minimumScore) {
            requestedLimit = limit;
            requestedMinimumScore = minimumScore;
            return hits;
        }
    }
}
