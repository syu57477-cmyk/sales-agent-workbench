package sales_agent.rag;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class KnowledgeEmbeddingService {

    static final String QUERY_INSTRUCTION =
            "Instruct: Given a sales knowledge-base question, retrieve relevant passages that answer the question\nQuery: ";

    private final RawEmbeddingClient client;
    private final KnowledgeRagProperties properties;

    public KnowledgeEmbeddingService(RawEmbeddingClient client, KnowledgeRagProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    public List<float[]> embedDocuments(List<String> documents) {
        return embedInBatches(documents);
    }

    public float[] embedQuery(String query) {
        return embedInBatches(List.of(QUERY_INSTRUCTION + query)).getFirst();
    }

    public String modelName() {
        return properties.getEmbeddingModel();
    }

    private List<float[]> embedInBatches(List<String> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return List.of();
        }
        List<float[]> validated = new ArrayList<>(inputs.size());
        int batchSize = Math.max(1, properties.getEmbeddingBatchSize());
        for (int start = 0; start < inputs.size(); start += batchSize) {
            List<String> batch = List.copyOf(inputs.subList(start, Math.min(start + batchSize, inputs.size())));
            List<float[]> response = client.embed(batch);
            validateBatch(batch.size(), response);
            validated.addAll(response);
        }
        return List.copyOf(validated);
    }

    private void validateBatch(int expectedCount, List<float[]> vectors) {
        if (vectors == null || vectors.size() != expectedCount) {
            throw new ExternalServiceUnavailableException("Embedding response count did not match the request");
        }
        for (float[] vector : vectors) {
            validateVector(vector);
        }
    }

    private void validateVector(float[] vector) {
        if (vector == null || vector.length == 0) {
            throw new ExternalServiceUnavailableException("Embedding service returned an empty vector");
        }
        if (vector.length != properties.getEmbeddingDimension()) {
            throw new ExternalServiceUnavailableException("Embedding service returned an unexpected vector dimension");
        }
        boolean nonZero = false;
        for (float value : vector) {
            if (!Double.isFinite(value)) {
                throw new ExternalServiceUnavailableException("Embedding service returned a non-finite vector value");
            }
            nonZero |= value != 0.0f;
        }
        if (!nonZero) {
            throw new ExternalServiceUnavailableException("Embedding service returned an all-zero vector");
        }
    }
}
