package sales_agent.rag;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KnowledgeEmbeddingServiceTests {

    @Test
    void documentEmbeddingDoesNotAddQueryInstruction() {
        RecordingClient client = new RecordingClient();
        KnowledgeEmbeddingService service = service(client, 16);

        service.embedDocuments(List.of("客户资料"));

        assertThat(client.batches).containsExactly(List.of("客户资料"));
    }

    @Test
    void queryEmbeddingAddsRequiredQwenRetrievalInstruction() {
        RecordingClient client = new RecordingClient();
        KnowledgeEmbeddingService service = service(client, 16);

        service.embedQuery("如何处理价格异议？");

        assertThat(client.batches.getFirst().getFirst())
                .isEqualTo(KnowledgeEmbeddingService.QUERY_INSTRUCTION + "如何处理价格异议？");
    }

    @Test
    void batchesDocumentEmbeddingsWithoutChangingOrder() {
        RecordingClient client = new RecordingClient();
        KnowledgeEmbeddingService service = service(client, 2);

        List<float[]> vectors = service.embedDocuments(List.of("one", "two", "three", "four", "five"));

        assertThat(client.batches).containsExactly(
                List.of("one", "two"), List.of("three", "four"), List.of("five"));
        assertThat(vectors).hasSize(5);
    }

    @Test
    void emptyInputDoesNotCallEmbeddingDependency() {
        RecordingClient client = new RecordingClient();

        assertThat(service(client, 16).embedDocuments(List.of())).isEmpty();
        assertThat(client.batches).isEmpty();
    }

    @Test
    void rejectsWrongResponseCount() {
        assertUnavailable(() -> service(texts -> List.of(), 16).embedDocuments(List.of("one")));
    }

    @Test
    void rejectsNullResponse() {
        assertUnavailable(() -> service(texts -> null, 16).embedDocuments(List.of("one")));
    }

    @Test
    void rejectsWrongEmbeddingDimension() {
        assertUnavailable(() -> service(texts -> List.of(new float[3]), 16).embedDocuments(List.of("one")));
    }

    @Test
    void rejectsNullEmbeddingVector() {
        assertUnavailable(() -> service(texts -> java.util.Collections.singletonList(null), 16)
                .embedDocuments(List.of("one")));
    }

    @Test
    void rejectsEmptyEmbeddingVector() {
        assertUnavailable(() -> service(texts -> List.of(new float[0]), 16).embedDocuments(List.of("one")));
    }

    @Test
    void rejectsAllZeroEmbedding() {
        assertUnavailable(() -> service(texts -> List.of(new float[1024]), 16).embedDocuments(List.of("one")));
    }

    @Test
    void rejectsNanEmbeddingValue() {
        float[] vector = validVector();
        vector[2] = Float.NaN;
        assertUnavailable(() -> service(texts -> List.of(vector), 16).embedDocuments(List.of("one")));
    }

    @Test
    void rejectsInfiniteEmbeddingValue() {
        float[] vector = validVector();
        vector[2] = Float.POSITIVE_INFINITY;
        assertUnavailable(() -> service(texts -> List.of(vector), 16).embedDocuments(List.of("one")));
    }

    @Test
    void exposesConfiguredEmbeddingModelName() {
        assertThat(service(new RecordingClient(), 16).modelName())
                .isEqualTo(SiliconFlowEmbeddingConfiguration.REQUIRED_MODEL);
    }

    private KnowledgeEmbeddingService service(RawEmbeddingClient client, int batchSize) {
        KnowledgeRagProperties properties = new KnowledgeRagProperties();
        properties.setEmbeddingDimension(1024);
        properties.setEmbeddingBatchSize(batchSize);
        properties.setEmbeddingModel(SiliconFlowEmbeddingConfiguration.REQUIRED_MODEL);
        return new KnowledgeEmbeddingService(client, properties);
    }

    private void assertUnavailable(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable) {
        assertThatThrownBy(callable).isInstanceOf(ExternalServiceUnavailableException.class);
    }

    private static float[] validVector() {
        float[] vector = new float[1024];
        vector[0] = 1.0f;
        return vector;
    }

    private static final class RecordingClient implements RawEmbeddingClient {
        private final List<List<String>> batches = new ArrayList<>();

        @Override
        public List<float[]> embed(List<String> texts) {
            batches.add(List.copyOf(texts));
            return texts.stream().map(ignored -> validVector()).toList();
        }
    }
}
