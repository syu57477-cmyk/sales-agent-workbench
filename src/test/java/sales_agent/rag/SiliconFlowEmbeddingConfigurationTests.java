package sales_agent.rag;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SiliconFlowEmbeddingConfigurationTests {

    @Test
    void acceptsRequiredCloudConfigurationAndBuildsClientWithoutCallingTheNetwork() {
        KnowledgeRagProperties properties = validProperties();

        RestClient client = new SiliconFlowEmbeddingConfiguration()
                .siliconFlowEmbeddingRestClient(RestClient.builder(), properties);

        assertThat(client).isNotNull();
    }

    @Test
    void rejectsBlankApiKey() {
        KnowledgeRagProperties properties = validProperties();
        properties.setEmbeddingApiKey(" ");

        assertInvalid(properties, "API key");
    }

    @Test
    void rejectsNonHttpsBaseUrl() {
        KnowledgeRagProperties properties = validProperties();
        properties.setEmbeddingBaseUrl("http://api.example.test/v1");

        assertInvalid(properties, "HTTPS");
    }

    @Test
    void rejectsWrongModel() {
        KnowledgeRagProperties properties = validProperties();
        properties.setEmbeddingModel("wrong-model");

        assertInvalid(properties, "model");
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
        properties.setEmbeddingTimeout(Duration.ZERO);

        assertInvalid(properties, "timeout");
    }

    private void assertInvalid(KnowledgeRagProperties properties, String message) {
        assertThatThrownBy(() -> SiliconFlowEmbeddingConfiguration.validate(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(message);
    }

    private KnowledgeRagProperties validProperties() {
        KnowledgeRagProperties properties = new KnowledgeRagProperties();
        properties.setEmbeddingApiKey("test-only-key");
        properties.setEmbeddingModel(SiliconFlowEmbeddingConfiguration.REQUIRED_MODEL);
        properties.setEmbeddingDimension(SiliconFlowEmbeddingConfiguration.REQUIRED_DIMENSION);
        properties.setEmbeddingTimeout(Duration.ofSeconds(1));
        return properties;
    }
}
