package sales_agent.rag;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
@Profile("!demo")
@ConditionalOnProperty(name = "knowledge.rag.enabled", havingValue = "true", matchIfMissing = true)
public class SiliconFlowEmbeddingClient implements RawEmbeddingClient {

    private static final Logger LOGGER = LoggerFactory.getLogger(SiliconFlowEmbeddingClient.class);

    private final RestClient restClient;
    private final KnowledgeRagProperties properties;
    private final ExecutorService executor;

    @Autowired
    public SiliconFlowEmbeddingClient(
            @Qualifier(SiliconFlowEmbeddingConfiguration.CLIENT_BEAN_NAME) RestClient restClient,
            KnowledgeRagProperties properties
    ) {
        this(restClient, properties, Executors.newVirtualThreadPerTaskExecutor());
    }

    SiliconFlowEmbeddingClient(
            RestClient restClient,
            KnowledgeRagProperties properties,
            ExecutorService executor
    ) {
        this.restClient = restClient;
        this.properties = properties;
        this.executor = executor;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        List<String> input = List.copyOf(texts);
        long startedAt = System.nanoTime();
        Future<List<float[]>> future = executor.submit(() -> requestEmbeddings(input));
        Duration timeout = properties.getEmbeddingTimeout();
        try {
            List<float[]> result = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            LOGGER.info("Embedding completed: provider=siliconflow, model={}, batchSize={}, elapsedMs={}",
                    properties.getEmbeddingModel(), input.size(), elapsedMillis(startedAt));
            return result;
        } catch (TimeoutException exception) {
            future.cancel(true);
            LOGGER.warn("Embedding failed: provider=siliconflow, model={}, batchSize={}, errorType=timeout",
                    properties.getEmbeddingModel(), input.size());
            throw embeddingFailure("Embedding service timed out", exception);
        } catch (InterruptedException exception) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw embeddingFailure("Embedding service call was interrupted", exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof ExternalServiceUnavailableException unavailable) {
                throw unavailable;
            }
            if (cause instanceof ProviderStatusException statusException) {
                LOGGER.warn("Embedding failed: provider=siliconflow, model={}, batchSize={}, status={}",
                        properties.getEmbeddingModel(), input.size(), statusException.statusCode());
                throw statusFailure(statusException);
            }
            LOGGER.warn("Embedding failed: provider=siliconflow, model={}, batchSize={}, errorType={}",
                    properties.getEmbeddingModel(), input.size(), cause.getClass().getSimpleName());
            throw embeddingFailure("Embedding service call failed", cause);
        }
    }

    private List<float[]> requestEmbeddings(List<String> input) {
        SiliconFlowEmbeddingRequest request = new SiliconFlowEmbeddingRequest(
                properties.getEmbeddingModel(), input, properties.getEmbeddingDimension(), "float");
        final SiliconFlowEmbeddingResponse response;
        try {
            response = restClient.post()
                    .uri("/embeddings")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError,
                            (httpRequest, httpResponse) -> {
                                throw new ProviderStatusException(httpResponse.getStatusCode().value());
                            })
                    .body(SiliconFlowEmbeddingResponse.class);
        } catch (ProviderStatusException exception) {
            throw exception;
        } catch (RestClientException exception) {
            throw embeddingFailure("Embedding service call failed", exception);
        }
        return restoreOrder(input.size(), response);
    }

    private List<float[]> restoreOrder(int expectedCount, SiliconFlowEmbeddingResponse response) {
        if (response == null || response.data() == null || response.data().size() != expectedCount) {
            throw embeddingFailure("Embedding response count did not match the request", null);
        }
        List<float[]> ordered = new ArrayList<>(Collections.nCopies(expectedCount, null));
        for (SiliconFlowEmbeddingResponse.EmbeddingData item : response.data()) {
            if (item == null || item.index() == null) {
                throw embeddingFailure("Embedding response index was missing", null);
            }
            int index = item.index();
            if (index < 0 || index >= expectedCount) {
                throw embeddingFailure("Embedding response index was out of range", null);
            }
            if (ordered.get(index) != null) {
                throw embeddingFailure("Embedding response index was duplicated", null);
            }
            ordered.set(index, item.embedding());
        }
        if (ordered.stream().anyMatch(java.util.Objects::isNull)) {
            throw embeddingFailure("Embedding response index was missing", null);
        }
        return List.copyOf(ordered);
    }

    private ExternalServiceUnavailableException statusFailure(ProviderStatusException exception) {
        return switch (exception.statusCode()) {
            case 401, 403 -> embeddingFailure(
                    "Embedding service authentication failed", exception);
            case 429 -> embeddingFailure(
                    "Embedding service rate limit was exceeded", exception);
            default -> embeddingFailure(
                    "Embedding service returned an unavailable status", exception);
        };
    }

    private static ExternalServiceUnavailableException embeddingFailure(String message, Throwable cause) {
        return new ExternalServiceUnavailableException(ExternalServiceUnavailableException.Stage.EMBEDDING,
                message, cause);
    }

    private long elapsedMillis(long startedAt) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
    }

    @PreDestroy
    void closeExecutor() {
        executor.shutdownNow();
    }

    private static final class ProviderStatusException extends RuntimeException {

        private final int statusCode;

        private ProviderStatusException(int statusCode) {
            super("Embedding provider returned HTTP " + statusCode);
            this.statusCode = statusCode;
        }

        private int statusCode() {
            return statusCode;
        }
    }
}
