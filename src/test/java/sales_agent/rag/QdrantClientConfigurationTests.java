package sales_agent.rag;

import io.qdrant.client.QdrantClient;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QdrantClientConfigurationTests {

    @Test
    void buildsOfficialTlsClientWithoutCallingTheNetwork() {
        QdrantClient client = new QdrantClientConfiguration().qdrantClient(validProperties());
        try {
            assertThat(client.grpcClient().channel().authority()).isEqualTo("localhost:6334");
        } finally {
            client.close();
        }
    }

    @Test
    void rejectsBlankApiKey() {
        KnowledgeRagProperties properties = validProperties();
        properties.setQdrantApiKey(" ");
        assertInvalid(properties, "API key");
    }

    @Test
    void rejectsHostWithScheme() {
        KnowledgeRagProperties properties = validProperties();
        properties.setQdrantHost("https://cluster.example.test");
        assertInvalid(properties, "domain");
    }

    @Test
    void rejectsHostWithPort() {
        KnowledgeRagProperties properties = validProperties();
        properties.setQdrantHost("cluster.example.test:6334");
        assertInvalid(properties, "domain");
    }

    @Test
    void rejectsHostWithPath() {
        KnowledgeRagProperties properties = validProperties();
        properties.setQdrantHost("cluster.example.test/collections");
        assertInvalid(properties, "domain");
    }

    @Test
    void rejectsNonTlsConfiguration() {
        KnowledgeRagProperties properties = validProperties();
        properties.setQdrantUseTls(false);
        assertInvalid(properties, "TLS");
    }

    @Test
    void rejectsWrongGrpcPort() {
        KnowledgeRagProperties properties = validProperties();
        properties.setQdrantGrpcPort(6333);
        assertInvalid(properties, "6334");
    }

    @Test
    void rejectsWrongCollection() {
        KnowledgeRagProperties properties = validProperties();
        properties.setQdrantCollection("other_collection");
        assertInvalid(properties, "sales_knowledge_chunks");
    }

    @Test
    void rejectsWrongDimension() {
        KnowledgeRagProperties properties = validProperties();
        properties.setEmbeddingDimension(768);
        assertInvalid(properties, "1024");
    }

    @Test
    void rejectsNonPositiveTimeout() {
        KnowledgeRagProperties properties = validProperties();
        properties.setQdrantTimeout(Duration.ZERO);
        assertInvalid(properties, "timeout");
    }

    private void assertInvalid(KnowledgeRagProperties properties, String message) {
        assertThatThrownBy(() -> QdrantClientConfiguration.validate(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(message);
    }

    private KnowledgeRagProperties validProperties() {
        KnowledgeRagProperties properties = new KnowledgeRagProperties();
        properties.setQdrantHost("localhost");
        properties.setQdrantGrpcPort(QdrantClientConfiguration.REQUIRED_GRPC_PORT);
        properties.setQdrantUseTls(true);
        properties.setQdrantApiKey("test-only-key");
        properties.setQdrantCollection(QdrantClientConfiguration.REQUIRED_COLLECTION);
        properties.setEmbeddingDimension(SiliconFlowEmbeddingConfiguration.REQUIRED_DIMENSION);
        properties.setQdrantTimeout(Duration.ofSeconds(1));
        return properties;
    }
}
