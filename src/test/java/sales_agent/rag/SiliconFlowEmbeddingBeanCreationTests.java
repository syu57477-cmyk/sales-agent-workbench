package sales_agent.rag;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.PropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

class SiliconFlowEmbeddingBeanCreationTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withPropertyValues(
                    "knowledge.rag.enabled=true",
                    "knowledge.rag.embedding-base-url=https://embedding.invalid/v1",
                    "knowledge.rag.embedding-api-key=test-only-key",
                    "knowledge.rag.embedding-model=Qwen/Qwen3-Embedding-0.6B",
                    "knowledge.rag.embedding-dimension=1024",
                    "knowledge.rag.embedding-timeout=1s"
            )
            .withBean(RestClient.Builder.class, RestClient::builder)
            .withUserConfiguration(EmbeddingBeanConfiguration.class);

    @Test
    void createsRealClientBeanWithoutLoadingEnvLocalOrCallingTheNetwork() {
        AtomicReference<SiliconFlowEmbeddingClient> clientReference = new AtomicReference<>();

        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(SiliconFlowEmbeddingClient.class);
            assertThat(context).hasSingleBean(RawEmbeddingClient.class);

            SiliconFlowEmbeddingClient client = context.getBean(SiliconFlowEmbeddingClient.class);
            assertThat(context.getBean(RawEmbeddingClient.class)).isSameAs(client);
            assertThat(StreamSupport.stream(context.getEnvironment().getPropertySources().spliterator(), false)
                    .map(PropertySource::getName)
                    .map(name -> name.toLowerCase(Locale.ROOT)))
                    .noneMatch(name -> name.contains(".env.local"));
            clientReference.set(client);
        });

        ExecutorService executor = (ExecutorService) ReflectionTestUtils.getField(
                clientReference.get(), "executor");
        assertThat(executor).isNotNull();
        assertThat(executor.isShutdown()).isTrue();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(KnowledgeRagProperties.class)
    @Import({SiliconFlowEmbeddingConfiguration.class, SiliconFlowEmbeddingClient.class})
    static class EmbeddingBeanConfiguration {
    }
}
