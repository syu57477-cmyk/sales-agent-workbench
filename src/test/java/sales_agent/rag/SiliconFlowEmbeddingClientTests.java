package sales_agent.rag;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SiliconFlowEmbeddingClientTests {

    private static final String BASE_URL = "https://api.siliconflow.cn/v1";
    private static final String TEST_API_KEY = "test-only-key";

    private SiliconFlowEmbeddingClient client;
    private MockRestServiceServer server;

    @AfterEach
    void closeClient() {
        if (client != null) {
            client.closeExecutor();
        }
    }

    @Test
    void postsRequiredRequestContractWithoutExposingCredentials() throws Exception {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TEST_API_KEY))
                .andExpect(jsonPath("$.model").value(SiliconFlowEmbeddingConfiguration.REQUIRED_MODEL))
                .andExpect(jsonPath("$.dimensions").value(1024))
                .andExpect(jsonPath("$.encoding_format").value("float"))
                .andExpect(jsonPath("$.input[0]").value("first"))
                .andExpect(jsonPath("$.input[1]").value("second"))
                .andRespond(withSuccess(responseJson(item(0, 1.0f), item(1, 2.0f)), MediaType.APPLICATION_JSON));

        List<float[]> vectors = client.embed(List.of("first", "second"));

        assertThat(vectors).hasSize(2);
        server.verify();
    }

    @Test
    void restoresProviderResponseOrderByIndex() throws Exception {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(withSuccess(responseJson(item(1, 2.0f), item(0, 1.0f)), MediaType.APPLICATION_JSON));

        List<float[]> vectors = client.embed(List.of("first", "second"));

        assertThat(vectors.get(0)[0]).isEqualTo(1.0f);
        assertThat(vectors.get(1)[0]).isEqualTo(2.0f);
        server.verify();
    }

    @Test
    void rejectsNullResponseBody() {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));

        assertUnavailable(() -> client.embed(List.of("one")), "count");
    }

    @Test
    void rejectsMissingData() {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertUnavailable(() -> client.embed(List.of("one")), "count");
    }

    @Test
    void rejectsMissingResponseItem() throws Exception {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(withSuccess(responseJson(item(0, 1.0f)), MediaType.APPLICATION_JSON));

        assertUnavailable(() -> client.embed(List.of("one", "two")), "count");
    }

    @Test
    void rejectsNullDataItem() {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(withSuccess("{\"data\":[null]}", MediaType.APPLICATION_JSON));

        assertUnavailable(() -> client.embed(List.of("one")), "index");
    }

    @Test
    void rejectsMissingIndex() throws Exception {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(withSuccess(responseJson(new SiliconFlowEmbeddingResponse.EmbeddingData(null, vector(1.0f))),
                        MediaType.APPLICATION_JSON));

        assertUnavailable(() -> client.embed(List.of("one")), "index");
    }

    @Test
    void rejectsDuplicateIndex() throws Exception {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(withSuccess(responseJson(item(0, 1.0f), item(0, 2.0f)), MediaType.APPLICATION_JSON));

        assertUnavailable(() -> client.embed(List.of("one", "two")), "duplicated");
    }

    @Test
    void rejectsNegativeIndex() throws Exception {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(withSuccess(responseJson(item(-1, 1.0f)), MediaType.APPLICATION_JSON));

        assertUnavailable(() -> client.embed(List.of("one")), "range");
    }

    @Test
    void rejectsIndexEqualToBatchSize() throws Exception {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(withSuccess(responseJson(item(1, 1.0f)), MediaType.APPLICATION_JSON));

        assertUnavailable(() -> client.embed(List.of("one")), "range");
    }

    @Test
    void rejectsMalformedJson() {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(withSuccess("{\"data\":", MediaType.APPLICATION_JSON));

        assertUnavailable(() -> client.embed(List.of("one")), "failed");
    }

    @Test
    void mapsTimeoutAndCancelsLateResult() {
        prepareClient(Duration.ofMillis(20));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(request -> {
                    try {
                        Thread.sleep(250);
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Synthetic delayed response interrupted", exception);
                    }
                    return withSuccess("{}", MediaType.APPLICATION_JSON).createResponse(request);
                });

        assertUnavailable(() -> client.embed(List.of("one")), "timed out");
    }

    @Test
    void mapsConnectionFailure() {
        ClientHttpRequestFactory failingFactory = (uri, method) -> {
            throw new IOException("Synthetic connection failure");
        };
        RestClient restClient = RestClient.builder().baseUrl(BASE_URL).requestFactory(failingFactory).build();
        client = new SiliconFlowEmbeddingClient(restClient, properties(Duration.ofSeconds(1)),
                Executors.newVirtualThreadPerTaskExecutor());

        assertUnavailable(() -> client.embed(List.of("one")), "failed");
    }

    @Test
    void mapsUnauthorizedWithoutLeakingResponseBody() {
        assertStatusFailure(401, "authentication", "sensitive-response-sentinel");
    }

    @Test
    void mapsForbiddenWithoutLeakingResponseBody() {
        assertStatusFailure(403, "authentication", "sensitive-response-sentinel");
    }

    @Test
    void mapsRateLimit() {
        assertStatusFailure(429, "rate limit", "retry-details-sentinel");
    }

    @Test
    void mapsServerFailure() {
        assertStatusFailure(503, "unavailable", "upstream-details-sentinel");
    }

    @Test
    void emptyInputDoesNotPerformHttpRequest() {
        prepareClient(Duration.ofSeconds(1));

        assertThat(client.embed(List.of())).isEmpty();
        server.verify();
    }

    private void assertStatusFailure(int status, String message, String responseBody) {
        prepareClient(Duration.ofSeconds(1));
        server.expect(once(), requestTo(BASE_URL + "/embeddings"))
                .andRespond(withStatus(org.springframework.http.HttpStatus.valueOf(status))
                        .contentType(MediaType.TEXT_PLAIN)
                        .body(responseBody));

        assertThatThrownBy(() -> client.embed(List.of("one")))
                .isInstanceOf(ExternalServiceUnavailableException.class)
                .hasMessageContaining(message)
                .hasMessageNotContaining(responseBody);
        server.verify();
    }

    private void assertUnavailable(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable, String message) {
        assertThatThrownBy(callable)
                .isInstanceOf(ExternalServiceUnavailableException.class)
                .hasMessageContaining(message);
    }

    private void prepareClient(Duration timeout) {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(BASE_URL)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TEST_API_KEY);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new SiliconFlowEmbeddingClient(builder.build(), properties(timeout),
                Executors.newVirtualThreadPerTaskExecutor());
    }

    private KnowledgeRagProperties properties(Duration timeout) {
        KnowledgeRagProperties properties = new KnowledgeRagProperties();
        properties.setEmbeddingBaseUrl(BASE_URL);
        properties.setEmbeddingApiKey(TEST_API_KEY);
        properties.setEmbeddingModel(SiliconFlowEmbeddingConfiguration.REQUIRED_MODEL);
        properties.setEmbeddingDimension(SiliconFlowEmbeddingConfiguration.REQUIRED_DIMENSION);
        properties.setEmbeddingTimeout(timeout);
        return properties;
    }

    private String responseJson(SiliconFlowEmbeddingResponse.EmbeddingData... items) throws Exception {
        return JsonMapper.builder().build()
                .writeValueAsString(new SiliconFlowEmbeddingResponse(List.of(items)));
    }

    private SiliconFlowEmbeddingResponse.EmbeddingData item(int index, float marker) {
        return new SiliconFlowEmbeddingResponse.EmbeddingData(index, vector(marker));
    }

    private float[] vector(float marker) {
        float[] vector = new float[SiliconFlowEmbeddingConfiguration.REQUIRED_DIMENSION];
        vector[0] = marker;
        return vector;
    }
}
