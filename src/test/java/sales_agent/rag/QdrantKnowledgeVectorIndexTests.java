package sales_agent.rag;

import com.google.common.util.concurrent.Futures;
import io.qdrant.client.PointIdFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.ValueFactory;
import io.qdrant.client.grpc.Collections;
import io.qdrant.client.grpc.Points;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QdrantKnowledgeVectorIndexTests {

    private QdrantClient client;
    private KnowledgeRagProperties properties;
    private QdrantKnowledgeVectorIndex index;

    @BeforeEach
    void setUp() {
        client = mock(QdrantClient.class);
        properties = new KnowledgeRagProperties();
        properties.setEmbeddingDimension(1024);
        properties.setEmbeddingBatchSize(2);
        properties.setQdrantCollection("sales_knowledge_chunks");
        properties.setQdrantTimeout(Duration.ofSeconds(1));
        index = new QdrantKnowledgeVectorIndex(client, properties);
        when(client.createPayloadIndexAsync(
                eq(collection()),
                eq("document_id"),
                eq(Collections.PayloadSchemaType.Integer),
                isNull(),
                eq(true),
                isNull(),
                eq(timeout())))
                .thenReturn(Futures.immediateFuture(Points.UpdateResult.getDefaultInstance()));
    }

    @Test
    void createsMissingCollectionWithRequiredDimensionAndCosineDistance() {
        when(client.collectionExistsAsync(collection(), timeout())).thenReturn(Futures.immediateFuture(false));
        when(client.createCollectionAsync(eq(collection()), any(Collections.VectorParams.class), eq(timeout())))
                .thenReturn(Futures.immediateFuture(Collections.CollectionOperationResponse.getDefaultInstance()));

        index.initialize();

        ArgumentCaptor<Collections.VectorParams> params = ArgumentCaptor.forClass(Collections.VectorParams.class);
        verify(client).createCollectionAsync(eq(collection()), params.capture(), eq(timeout()));
        assertThat(params.getValue().getSize()).isEqualTo(1024);
        assertThat(params.getValue().getDistance()).isEqualTo(Collections.Distance.Cosine);
        verifyDocumentIdPayloadIndexCreated();
    }

    @Test
    void acceptsExistingCompatibleCollectionWithoutCreatingIt() {
        existingCollection(collectionInfo(1024, Collections.Distance.Cosine));

        index.initialize();

        verify(client, never()).createCollectionAsync(eq(collection()), any(Collections.VectorParams.class), eq(timeout()));
        verifyDocumentIdPayloadIndexCreated();
    }

    @Test
    void acceptsExistingIntegerDocumentIdPayloadIndexWithoutRecreatingIt() {
        existingCollection(collectionInfoWithDocumentIdPayload(Collections.PayloadSchemaType.Integer));

        index.initialize();

        verify(client, never()).createPayloadIndexAsync(
                eq(collection()),
                eq("document_id"),
                any(Collections.PayloadSchemaType.class),
                isNull(),
                eq(true),
                isNull(),
                eq(timeout()));
    }

    @Test
    void rejectsExistingDocumentIdPayloadIndexWithWrongType() {
        existingCollection(collectionInfoWithDocumentIdPayload(Collections.PayloadSchemaType.Keyword));

        assertThatThrownBy(index::initialize)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("document_id")
                .hasMessageContaining("INTEGER");
        verify(client, never()).createPayloadIndexAsync(
                eq(collection()),
                eq("document_id"),
                any(Collections.PayloadSchemaType.class),
                isNull(),
                eq(true),
                isNull(),
                eq(timeout()));
    }

    @Test
    void rejectsExistingCollectionWithWrongDimensionWithoutRecreatingIt() {
        existingCollection(collectionInfo(768, Collections.Distance.Cosine));

        assertThatThrownBy(index::initialize)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("dimension");
        verify(client, never()).createCollectionAsync(eq(collection()), any(Collections.VectorParams.class), eq(timeout()));
    }

    @Test
    void rejectsExistingCollectionWithWrongDistanceWithoutRecreatingIt() {
        existingCollection(collectionInfo(1024, Collections.Distance.Dot));

        assertThatThrownBy(index::initialize)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("COSINE");
        verify(client, never()).createCollectionAsync(eq(collection()), any(Collections.VectorParams.class), eq(timeout()));
    }

    @Test
    void rejectsNamedOrMultiVectorCollectionWithoutRecreatingIt() {
        Collections.VectorParams vectorParams = vectorParams(1024, Collections.Distance.Cosine);
        Collections.VectorsConfig vectors = Collections.VectorsConfig.newBuilder()
                .setParamsMap(Collections.VectorParamsMap.newBuilder().putMap("named", vectorParams))
                .build();
        existingCollection(collectionInfo(vectors));

        assertThatThrownBy(index::initialize)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unnamed dense vector");
        verify(client, never()).createCollectionAsync(eq(collection()), any(Collections.VectorParams.class), eq(timeout()));
    }

    @Test
    void replaceDeletesOldDocumentPointsAndUpsertsStableIdsAndPayloadInBatches() {
        initializeCompatible();
        properties.setEmbeddingBatchSize(1);
        when(client.deleteAsync(eq(collection()), any(io.qdrant.client.grpc.Common.Filter.class), eq(timeout())))
                .thenReturn(Futures.immediateFuture(Points.UpdateResult.getDefaultInstance()));
        when(client.upsertAsync(eq(collection()), any(), eq(timeout())))
                .thenReturn(Futures.immediateFuture(Points.UpdateResult.getDefaultInstance()));
        List<KnowledgeVectorPoint> points = List.of(
                point(7L, 11L, 0, 3L),
                point(7L, 12L, 1, 3L));

        index.replaceDocument(7L, points);

        verify(client).deleteAsync(eq(collection()), any(io.qdrant.client.grpc.Common.Filter.class), eq(timeout()));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Points.PointStruct>> batches = ArgumentCaptor.forClass(List.class);
        verify(client, times(2)).upsertAsync(eq(collection()), batches.capture(), eq(timeout()));
        List<Points.PointStruct> sent = batches.getAllValues().stream().flatMap(List::stream).toList();
        assertThat(sent).hasSize(2);
        assertThat(sent.get(0).getId().getNum()).isEqualTo(11L);
        assertThat(sent.get(1).getId().getNum()).isEqualTo(12L);
        assertThat(sent.get(0).getPayloadOrThrow("document_id").getIntegerValue()).isEqualTo(7L);
        assertThat(sent.get(0).getPayloadOrThrow("chunk_index").getIntegerValue()).isZero();
        assertThat(sent.get(0).getPayloadOrThrow("index_version").getIntegerValue()).isEqualTo(3L);
        assertThat(sent.get(0).getPayloadOrThrow("embedding_model").getStringValue())
                .isEqualTo(SiliconFlowEmbeddingConfiguration.REQUIRED_MODEL);
    }

    @Test
    void searchUsesRequiredCollectionThresholdAndPayloadAndMapsHit() {
        initializeCompatible();
        Points.ScoredPoint scoredPoint = Points.ScoredPoint.newBuilder()
                .setId(PointIdFactory.id(11L))
                .setScore(0.91f)
                .putAllPayload(payload(7L, 11L, 0, 3L))
                .build();
        when(client.searchAsync(any(Points.SearchPoints.class), eq(timeout())))
                .thenReturn(Futures.immediateFuture(List.of(scoredPoint)));

        List<VectorSearchHit> hits = index.search(vector(), 5, 0.35);

        ArgumentCaptor<Points.SearchPoints> request = ArgumentCaptor.forClass(Points.SearchPoints.class);
        verify(client).searchAsync(request.capture(), eq(timeout()));
        assertThat(request.getValue().getCollectionName()).isEqualTo(collection());
        assertThat(request.getValue().getVectorCount()).isEqualTo(1024);
        assertThat(request.getValue().getLimit()).isEqualTo(5);
        assertThat(request.getValue().getScoreThreshold()).isEqualTo(0.35f);
        assertThat(request.getValue().getWithPayload().getEnable()).isTrue();
        assertThat(hits).containsExactly(new VectorSearchHit(
                7L, 11L, 0, 3L, SiliconFlowEmbeddingConfiguration.REQUIRED_MODEL, scoredPoint.getScore()));
    }

    @Test
    void searchDropsHitWithMalformedPayload() {
        initializeCompatible();
        Points.ScoredPoint malformed = Points.ScoredPoint.newBuilder()
                .setId(PointIdFactory.id(11L))
                .setScore(0.91f)
                .putPayload("document_id", ValueFactory.value(7L))
                .build();
        when(client.searchAsync(any(Points.SearchPoints.class), eq(timeout())))
                .thenReturn(Futures.immediateFuture(List.of(malformed)));

        assertThat(index.search(vector(), 5, 0.35)).isEmpty();
    }

    @Test
    void mapsQdrantFutureFailureWithoutExposingProviderDetails() {
        when(client.collectionExistsAsync(collection(), timeout()))
                .thenReturn(Futures.immediateFailedFuture(new IllegalStateException("provider-detail-sentinel")));

        assertThatThrownBy(index::initialize)
                .isInstanceOf(ExternalServiceUnavailableException.class)
                .hasMessage("Qdrant initialization failed")
                .hasMessageNotContaining("provider-detail-sentinel");
    }

    private void initializeCompatible() {
        existingCollection(collectionInfo(1024, Collections.Distance.Cosine));
        index.initialize();
    }

    private void existingCollection(Collections.CollectionInfo info) {
        when(client.collectionExistsAsync(collection(), timeout())).thenReturn(Futures.immediateFuture(true));
        when(client.getCollectionInfoAsync(collection(), timeout())).thenReturn(Futures.immediateFuture(info));
    }

    private Collections.CollectionInfo collectionInfo(long dimension, Collections.Distance distance) {
        return collectionInfo(Collections.VectorsConfig.newBuilder()
                .setParams(vectorParams(dimension, distance))
                .build());
    }

    private Collections.CollectionInfo collectionInfo(Collections.VectorsConfig vectors) {
        return Collections.CollectionInfo.newBuilder()
                .setConfig(Collections.CollectionConfig.newBuilder()
                        .setParams(Collections.CollectionParams.newBuilder()
                                .setVectorsConfig(vectors)))
                .build();
    }

    private Collections.CollectionInfo collectionInfoWithDocumentIdPayload(
            Collections.PayloadSchemaType schemaType
    ) {
        return Collections.CollectionInfo.newBuilder(collectionInfo(1024, Collections.Distance.Cosine))
                .putPayloadSchema("document_id", Collections.PayloadSchemaInfo.newBuilder()
                        .setDataType(schemaType)
                        .build())
                .build();
    }

    private void verifyDocumentIdPayloadIndexCreated() {
        verify(client).createPayloadIndexAsync(
                eq(collection()),
                eq("document_id"),
                eq(Collections.PayloadSchemaType.Integer),
                isNull(),
                eq(true),
                isNull(),
                eq(timeout()));
    }

    private Collections.VectorParams vectorParams(long dimension, Collections.Distance distance) {
        return Collections.VectorParams.newBuilder().setSize(dimension).setDistance(distance).build();
    }

    private KnowledgeVectorPoint point(Long documentId, Long chunkId, int chunkIndex, long version) {
        return new KnowledgeVectorPoint(documentId, chunkId, chunkIndex, version,
                SiliconFlowEmbeddingConfiguration.REQUIRED_MODEL, vector());
    }

    private Map<String, io.qdrant.client.grpc.JsonWithInt.Value> payload(
            long documentId, long chunkId, int chunkIndex, long version
    ) {
        return Map.of(
                "document_id", ValueFactory.value(documentId),
                "chunk_id", ValueFactory.value(chunkId),
                "chunk_index", ValueFactory.value(chunkIndex),
                "index_version", ValueFactory.value(version),
                "embedding_model", ValueFactory.value(SiliconFlowEmbeddingConfiguration.REQUIRED_MODEL));
    }

    private float[] vector() {
        float[] vector = new float[1024];
        vector[0] = 1.0f;
        return vector;
    }

    private String collection() {
        return properties.getQdrantCollection();
    }

    private Duration timeout() {
        return properties.getQdrantTimeout();
    }
}
