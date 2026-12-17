package sales_agent.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import sales_agent.entity.KnowledgeChunkEntity;
import sales_agent.entity.KnowledgeDocumentEntity;
import sales_agent.mapper.KnowledgeChunkMapper;
import sales_agent.mapper.KnowledgeDocumentMapper;
import sales_agent.rag.ExternalServiceUnavailableException;
import sales_agent.rag.KnowledgeEmbeddingService;
import sales_agent.rag.KnowledgeRagProperties;
import sales_agent.rag.KnowledgeVectorIndex;
import sales_agent.rag.KnowledgeVectorPoint;
import sales_agent.rag.VectorSearchHit;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowledgeIndexServiceTests {

    private KnowledgeDocumentMapper documentMapper;
    private KnowledgeChunkMapper chunkMapper;
    private KnowledgeIndexStateService stateService;
    private RecordingVectorIndex vectorIndex;
    private KnowledgeDocumentEntity document;
    private List<KnowledgeChunkEntity> chunks;

    @BeforeEach
    void setUp() {
        documentMapper = mock(KnowledgeDocumentMapper.class);
        chunkMapper = mock(KnowledgeChunkMapper.class);
        stateService = mock(KnowledgeIndexStateService.class);
        vectorIndex = new RecordingVectorIndex();
        document = document(7L, 3);
        chunks = List.of(chunk(71L, 7L, 0, "first"), chunk(72L, 7L, 1, "second"));
        when(documentMapper.findById(7L)).thenReturn(Optional.of(document));
        when(chunkMapper.findByDocumentId(7L)).thenReturn(chunks);
    }

    @Test
    void successfulIndexReplacesDocumentPointsAndMarksMatchingVersionReady() {
        KnowledgeIndexService service = service(texts -> texts.stream().map(ignored -> vector()).toList());

        service.index(7L, true);

        assertThat(vectorIndex.points).hasSize(2).allSatisfy(point -> {
            assertThat(point.documentId()).isEqualTo(7L);
            assertThat(point.indexVersion()).isEqualTo(3);
            assertThat(point.embeddingModel()).isEqualTo("Qwen/Qwen3-Embedding-0.6B");
        });
        verify(stateService).markReady(7L, 3, "Qwen/Qwen3-Embedding-0.6B");
    }

    @Test
    void indexingFailureMarksFailedButDoesNotDeleteMysqlDocumentOrChunks() {
        KnowledgeIndexService service = service(texts -> {
            throw new ExternalServiceUnavailableException("secret\nremote failure");
        });

        assertThatCode(() -> service.index(7L, false)).doesNotThrowAnyException();

        ArgumentCaptor<String> error = ArgumentCaptor.forClass(String.class);
        verify(stateService).markFailed(eq(7L), eq(3L), eq("Qwen/Qwen3-Embedding-0.6B"), error.capture());
        assertThat(error.getValue()).doesNotContain("\n").hasSizeLessThanOrEqualTo(300);
        verify(documentMapper, never()).deleteById(anyLong());
        verify(chunkMapper, never()).deleteByDocumentId(anyLong());
    }

    @Test
    void explicitReindexFailureIsFailFastAfterFailedStateIsRecorded() {
        KnowledgeIndexService service = service(texts -> {
            throw new ExternalServiceUnavailableException("offline");
        });

        assertThatThrownBy(() -> service.index(7L, true))
                .isInstanceOf(ExternalServiceUnavailableException.class);
        verify(stateService).markFailed(eq(7L), eq(3L), anyString(), anyString());
    }

    @Test
    void retryCanRecoverToReady() {
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        KnowledgeIndexService service = service(texts -> {
            if (attempts.getAndIncrement() == 0) {
                throw new ExternalServiceUnavailableException("temporary");
            }
            return texts.stream().map(ignored -> vector()).toList();
        });

        service.index(7L, false);
        service.index(7L, true);

        verify(stateService).markFailed(eq(7L), eq(3L), anyString(), anyString());
        verify(stateService).markReady(7L, 3, "Qwen/Qwen3-Embedding-0.6B");
    }

    @Test
    void repeatedRebuildReplacesRatherThanAppendsPoints() {
        KnowledgeIndexService service = service(texts -> texts.stream().map(ignored -> vector()).toList());

        service.index(7L, true);
        service.index(7L, true);

        assertThat(vectorIndex.replaceCalls).isEqualTo(2);
        assertThat(vectorIndex.points).extracting(KnowledgeVectorPoint::chunkId).containsExactly(71L, 72L);
    }

    @Test
    void prepareForHistoricalDocumentMarksPendingBeforeIndexing() {
        when(stateService.markPending(7L, "Qwen/Qwen3-Embedding-0.6B")).thenReturn(true);
        KnowledgeIndexService service = service(texts -> texts.stream().map(ignored -> vector()).toList());

        service.prepareAndIndex(7L);

        verify(stateService).markPending(7L, "Qwen/Qwen3-Embedding-0.6B");
        verify(stateService).markReady(7L, 3, "Qwen/Qwen3-Embedding-0.6B");
    }

    @Test
    void deleteRemovesAllDocumentVectors() {
        KnowledgeIndexService service = service(texts -> List.of());

        service.deleteVectorsBestEffort(7L);

        assertThat(vectorIndex.deletedDocumentIds).containsExactly(7L);
    }

    @Test
    void vectorDeleteFailureDoesNotUndoMysqlDeletePath() {
        vectorIndex.deleteFailure = new ExternalServiceUnavailableException("qdrant unavailable");
        KnowledgeIndexService service = service(texts -> List.of());

        assertThatCode(() -> service.deleteVectorsBestEffort(7L)).doesNotThrowAnyException();
    }

    @Test
    void missingDocumentDoesNotCallEmbeddingOrVectorStore() {
        when(documentMapper.findById(99L)).thenReturn(Optional.empty());
        var raw = mock(sales_agent.rag.RawEmbeddingClient.class);

        service(raw).index(99L, true);

        verify(raw, never()).embed(any());
        assertThat(vectorIndex.replaceCalls).isZero();
    }

    private KnowledgeIndexService service(sales_agent.rag.RawEmbeddingClient rawClient) {
        KnowledgeRagProperties properties = new KnowledgeRagProperties();
        properties.setEmbeddingDimension(1024);
        properties.setEmbeddingModel("Qwen/Qwen3-Embedding-0.6B");
        return new KnowledgeIndexService(documentMapper, chunkMapper,
                new KnowledgeEmbeddingService(rawClient, properties), vectorIndex, stateService);
    }

    private KnowledgeDocumentEntity document(long id, long version) {
        KnowledgeDocumentEntity result = new KnowledgeDocumentEntity();
        result.setId(id);
        result.setIndexVersion(version);
        return result;
    }

    private KnowledgeChunkEntity chunk(long id, long documentId, int index, String content) {
        KnowledgeChunkEntity result = new KnowledgeChunkEntity();
        result.setId(id);
        result.setDocumentId(documentId);
        result.setChunkIndex(index);
        result.setContent(content);
        return result;
    }

    private static float[] vector() {
        float[] vector = new float[1024];
        vector[0] = 1;
        return vector;
    }

    private static final class RecordingVectorIndex implements KnowledgeVectorIndex {
        private int replaceCalls;
        private List<KnowledgeVectorPoint> points = List.of();
        private final List<Long> deletedDocumentIds = new ArrayList<>();
        private ExternalServiceUnavailableException deleteFailure;

        @Override public void initialize() { }

        @Override
        public void replaceDocument(Long documentId, List<KnowledgeVectorPoint> points) {
            replaceCalls++;
            this.points = List.copyOf(points);
        }

        @Override
        public void deleteDocument(Long documentId) {
            if (deleteFailure != null) {
                throw deleteFailure;
            }
            deletedDocumentIds.add(documentId);
        }

        @Override public List<VectorSearchHit> search(float[] queryVector, int limit, double minimumScore) {
            return List.of();
        }
    }
}
