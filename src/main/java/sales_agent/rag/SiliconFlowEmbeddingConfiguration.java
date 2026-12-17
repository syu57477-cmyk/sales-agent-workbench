package sales_agent.rag;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@Profile("!demo")
@ConditionalOnProperty(name = "knowledge.rag.enabled", havingValue = "true", matchIfMissing = true)
public class SiliconFlowEmbeddingConfiguration {

    static final String CLIENT_BEAN_NAME = "siliconFlowEmbeddingRestClient";
    static final String REQUIRED_MODEL = "Qwen/Qwen3-Embedding-0.6B";
    static final int REQUIRED_DIMENSION = 1024;

    @Bean
    @Qualifier(CLIENT_BEAN_NAME)
    RestClient siliconFlowEmbeddingRestClient(RestClient.Builder builder, KnowledgeRagProperties properties) {
        validate(properties);
        Duration timeout = properties.getEmbeddingTimeout();
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(timeout);
        return builder.clone()
                .baseUrl(stripTrailingSlash(properties.getEmbeddingBaseUrl()))
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getEmbeddingApiKey())
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    static void validate(KnowledgeRagProperties properties) {
        if (properties == null) {
            throw new IllegalStateException("Knowledge RAG properties are required");
        }
        URI baseUrl;
        try {
            baseUrl = URI.create(properties.getEmbeddingBaseUrl());
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Embedding base URL is invalid", exception);
        }
        if (!"https".equalsIgnoreCase(baseUrl.getScheme()) || baseUrl.getHost() == null) {
            throw new IllegalStateException("Embedding base URL must use HTTPS");
        }
        if (properties.getEmbeddingApiKey() == null || properties.getEmbeddingApiKey().isBlank()) {
            throw new IllegalStateException("Embedding API key is required");
        }
        if (!REQUIRED_MODEL.equals(properties.getEmbeddingModel())) {
            throw new IllegalStateException("Embedding model must match the configured knowledge index model");
        }
        if (properties.getEmbeddingDimension() != REQUIRED_DIMENSION) {
            throw new IllegalStateException("Embedding dimension must be 1024");
        }
        if (properties.getEmbeddingTimeout() == null
                || properties.getEmbeddingTimeout().isZero()
                || properties.getEmbeddingTimeout().isNegative()) {
            throw new IllegalStateException("Embedding timeout must be positive");
        }
    }

    private String stripTrailingSlash(String baseUrl) {
        String normalized = baseUrl.strip();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }
}
