package sales_agent.rag;

import io.qdrant.client.ConditionFactory;
import io.qdrant.client.PointIdFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.ValueFactory;
import io.qdrant.client.VectorsFactory;
import io.qdrant.client.WithPayloadSelectorFactory;
import io.qdrant.client.grpc.Collections;
import io.qdrant.client.grpc.Common;
import io.qdrant.client.grpc.JsonWithInt;
import io.qdrant.client.grpc.Points;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

@Component
@Profile("!demo")
@ConditionalOnProperty(name = "knowledge.rag.enabled", havingValue = "true", matchIfMissing = true)
public class QdrantKnowledgeVectorIndex implements KnowledgeVectorIndex {

    private static final String DOCUMENT_ID_PAYLOAD = "document_id";

    private final QdrantClient client;
    private final KnowledgeRagProperties properties;
    private volatile boolean initialized;

    public QdrantKnowledgeVectorIndex(QdrantClient client, KnowledgeRagProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    @Override
    public synchronized void initialize() {
        if (initialized) {
            return;
        }
        String collection = properties.getQdrantCollection();
        Duration timeout = properties.getQdrantTimeout();
        try {
            boolean exists = client.collectionExistsAsync(collection, timeout).get();
            if (!exists) {
                Collections.VectorParams params = Collections.VectorParams.newBuilder()
                        .setSize(properties.getEmbeddingDimension())
                        .setDistance(Collections.Distance.Cosine)
                        .build();
                client.createCollectionAsync(collection, params, timeout).get();
                createDocumentIdPayloadIndex(collection, timeout);
            } else {
                Collections.CollectionInfo info = client.getCollectionInfoAsync(collection, timeout).get();
                verifyCollection(info);
                ensureDocumentIdPayloadIndex(info, collection, timeout);
            }
            initialized = true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw unavailable("Qdrant initialization was interrupted", exception);
        } catch (ExecutionException exception) {
            throw unavailable("Qdrant initialization failed", exception.getCause());
        }
    }

    private void ensureDocumentIdPayloadIndex(
            Collections.CollectionInfo info,
            String collection,
            Duration timeout
    ) throws ExecutionException, InterruptedException {
        Collections.PayloadSchemaInfo payloadSchema = info.getPayloadSchemaMap().get(DOCUMENT_ID_PAYLOAD);
        if (payloadSchema == null) {
            createDocumentIdPayloadIndex(collection, timeout);
            return;
        }
        if (payloadSchema.getDataType() != Collections.PayloadSchemaType.Integer) {
            throw new IllegalStateException("Qdrant document_id payload index must be INTEGER");
        }
    }

    private void createDocumentIdPayloadIndex(String collection, Duration timeout)
            throws ExecutionException, InterruptedException {
        client.createPayloadIndexAsync(
                collection,
                DOCUMENT_ID_PAYLOAD,
                Collections.PayloadSchemaType.Integer,
                null,
                true,
                null,
                timeout
        ).get();
    }

    private void verifyCollection(Collections.CollectionInfo info) {
        if (!info.hasConfig() || !info.getConfig().hasParams()
                || !info.getConfig().getParams().hasVectorsConfig()
                || !info.getConfig().getParams().getVectorsConfig().hasParams()) {
            throw new IllegalStateException("Qdrant collection must use one unnamed dense vector");
        }
        Collections.VectorParams params = info.getConfig().getParams().getVectorsConfig().getParams();
        if (params.getSize() != properties.getEmbeddingDimension()) {
            throw new IllegalStateException("Qdrant collection vector dimension does not match configuration");
        }
        if (params.getDistance() != Collections.Distance.Cosine) {
            throw new IllegalStateException("Qdrant collection distance must be COSINE");
        }
    }

    @Override
    public void replaceDocument(Long documentId, List<KnowledgeVectorPoint> points) {
        ensureInitialized();
        deleteDocument(documentId);
        int batchSize = Math.max(1, properties.getEmbeddingBatchSize());
        for (int start = 0; start < points.size(); start += batchSize) {
            List<Points.PointStruct> batch = points.subList(start, Math.min(start + batchSize, points.size()))
                    .stream().map(this::toPoint).toList();
            try {
                client.upsertAsync(properties.getQdrantCollection(), batch, properties.getQdrantTimeout()).get();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw unavailable("Qdrant upsert was interrupted", exception);
            } catch (ExecutionException exception) {
                throw unavailable("Qdrant upsert failed", exception.getCause());
            }
        }
    }

    @Override
    public void deleteDocument(Long documentId) {
        ensureInitialized();
        Common.Filter filter = Common.Filter.newBuilder()
                .addMust(ConditionFactory.match("document_id", documentId))
                .build();
        try {
            client.deleteAsync(properties.getQdrantCollection(), filter, properties.getQdrantTimeout()).get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw unavailable("Qdrant delete was interrupted", exception);
        } catch (ExecutionException exception) {
            throw unavailable("Qdrant delete failed", exception.getCause());
        }
    }

    @Override
    public List<VectorSearchHit> search(float[] queryVector, int limit, double minimumScore) {
        ensureInitialized();
        Points.SearchPoints request = Points.SearchPoints.newBuilder()
                .setCollectionName(properties.getQdrantCollection())
                .addAllVector(toFloatList(queryVector))
                .setLimit(limit)
                .setScoreThreshold((float) minimumScore)
                .setWithPayload(WithPayloadSelectorFactory.enable(true))
                .build();
        try {
            return client.searchAsync(request, properties.getQdrantTimeout()).get().stream()
                    .map(this::toHit)
                    .filter(java.util.Objects::nonNull)
                    .toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw unavailable("Qdrant search was interrupted", exception);
        } catch (ExecutionException exception) {
            throw unavailable("Qdrant search failed", exception.getCause());
        }
    }

    private void ensureInitialized() {
        if (!initialized) {
            initialize();
        }
    }

    private Points.PointStruct toPoint(KnowledgeVectorPoint point) {
        Map<String, JsonWithInt.Value> payload = new HashMap<>();
        payload.put(DOCUMENT_ID_PAYLOAD, ValueFactory.value(point.documentId()));
        payload.put("chunk_id", ValueFactory.value(point.chunkId()));
        payload.put("chunk_index", ValueFactory.value(point.chunkIndex()));
        payload.put("index_version", ValueFactory.value(point.indexVersion()));
        payload.put("embedding_model", ValueFactory.value(point.embeddingModel()));
        return Points.PointStruct.newBuilder()
                .setId(PointIdFactory.id(point.chunkId()))
                .setVectors(VectorsFactory.vectors(point.vector()))
                .putAllPayload(payload)
                .build();
    }

    private VectorSearchHit toHit(Points.ScoredPoint point) {
        Map<String, JsonWithInt.Value> payload = point.getPayloadMap();
        try {
            return new VectorSearchHit(
                    requiredLong(payload, "document_id"),
                    requiredLong(payload, "chunk_id"),
                    Math.toIntExact(requiredLong(payload, "chunk_index")),
                    requiredLong(payload, "index_version"),
                    requiredString(payload, "embedding_model"),
                    point.getScore()
            );
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private long requiredLong(Map<String, JsonWithInt.Value> payload, String key) {
        JsonWithInt.Value value = payload.get(key);
        if (value == null || !value.hasIntegerValue()) {
            throw new IllegalArgumentException("Missing integer payload");
        }
        return value.getIntegerValue();
    }

    private String requiredString(Map<String, JsonWithInt.Value> payload, String key) {
        JsonWithInt.Value value = payload.get(key);
        if (value == null || !value.hasStringValue() || value.getStringValue().isBlank()) {
            throw new IllegalArgumentException("Missing string payload");
        }
        return value.getStringValue();
    }

    private List<Float> toFloatList(float[] vector) {
        List<Float> values = new ArrayList<>(vector.length);
        for (float value : vector) {
            values.add(value);
        }
        return values;
    }

    private ExternalServiceUnavailableException unavailable(String message, Throwable cause) {
        return new ExternalServiceUnavailableException(ExternalServiceUnavailableException.Stage.VECTOR_INDEX, message, cause);
    }
}
