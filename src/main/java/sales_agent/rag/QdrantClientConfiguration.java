package sales_agent.rag;

import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@Profile("!demo")
@ConditionalOnProperty(name = "knowledge.rag.enabled", havingValue = "true", matchIfMissing = true)
public class QdrantClientConfiguration {

    static final int REQUIRED_GRPC_PORT = 6334;
    static final String REQUIRED_COLLECTION = "sales_knowledge_chunks";

    @Bean(destroyMethod = "close")
    QdrantClient qdrantClient(KnowledgeRagProperties properties) {
        validate(properties);
        QdrantGrpcClient grpcClient = QdrantGrpcClient.newBuilder(
                        properties.getQdrantHost().strip(),
                        properties.getQdrantGrpcPort(),
                        properties.isQdrantUseTls(),
                        false)
                .withApiKey(properties.getQdrantApiKey())
                .withTimeout(properties.getQdrantTimeout())
                .build();
        return new QdrantClient(grpcClient);
    }

    static void validate(KnowledgeRagProperties properties) {
        if (properties == null) {
            throw new IllegalStateException("Knowledge RAG properties are required");
        }
        String host = properties.getQdrantHost();
        if (host == null || host.isBlank()) {
            throw new IllegalStateException("Qdrant host is required");
        }
        String normalizedHost = host.strip();
        if (normalizedHost.contains("://") || normalizedHost.contains(":")
                || normalizedHost.contains("/") || normalizedHost.contains("\\")
                || !normalizedHost.matches("(?i)^[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?$")) {
            throw new IllegalStateException("Qdrant host must be a domain without scheme, port, or path");
        }
        if (properties.getQdrantGrpcPort() != REQUIRED_GRPC_PORT) {
            throw new IllegalStateException("Qdrant gRPC port must be 6334");
        }
        if (!properties.isQdrantUseTls()) {
            throw new IllegalStateException("Qdrant TLS must be enabled");
        }
        if (properties.getQdrantApiKey() == null || properties.getQdrantApiKey().isBlank()) {
            throw new IllegalStateException("Qdrant API key is required");
        }
        if (!REQUIRED_COLLECTION.equals(properties.getQdrantCollection())) {
            throw new IllegalStateException("Qdrant collection must be sales_knowledge_chunks");
        }
        if (properties.getEmbeddingDimension() != SiliconFlowEmbeddingConfiguration.REQUIRED_DIMENSION) {
            throw new IllegalStateException("Qdrant vector dimension must be 1024");
        }
        Duration timeout = properties.getQdrantTimeout();
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalStateException("Qdrant timeout must be positive");
        }
    }
}
