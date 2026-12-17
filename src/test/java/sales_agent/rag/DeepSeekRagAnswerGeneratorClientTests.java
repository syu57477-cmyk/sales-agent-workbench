package sales_agent.rag;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.deepseek.DeepSeekChatModel;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.deepseek.api.DeepSeekApi;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryAutoConfiguration;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatProperties;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekConnectionProperties;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;

import javax.net.ssl.SSLHandshakeException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.StreamSupport;
import java.util.stream.Stream;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class DeepSeekRagAnswerGeneratorClientTests {

    private static final String BASE_URL = "https://deepseek.invalid";
    private static final String COMPLETIONS_URL = BASE_URL + "/chat/completions";
    private static final String MODEL = "deepseek-v4-flash";
    private static final String TEST_API_KEY = "FAKE_API_KEY_SENSITIVE_MARKER";
    private static final String PROMPT_MARKER = "FAKE_PROMPT_SENSITIVE_MARKER";
    private static final String CONTEXT_MARKER = "FAKE_CONTEXT_SENSITIVE_MARKER";
    private static final String RESPONSE_MARKER = "FAKE_RESPONSE_SENSITIVE_MARKER";
    private static final Logger REST_CLIENT_LOGGER =
            (Logger) LoggerFactory.getLogger("org.springframework.web.client.DefaultRestClient");
    private static final Logger RETRY_LOGGER =
            (Logger) LoggerFactory.getLogger(SpringAiRetryAutoConfiguration.class);
    private static Level originalRestClientLogLevel;
    private static Level originalRetryLogLevel;

    @BeforeAll
    static void suppressRequestBodyLogging() {
        originalRestClientLogLevel = REST_CLIENT_LOGGER.getLevel();
        originalRetryLogLevel = RETRY_LOGGER.getLevel();
        REST_CLIENT_LOGGER.setLevel(Level.INFO);
        RETRY_LOGGER.setLevel(Level.ERROR);
    }

    @AfterAll
    static void restoreRequestBodyLogging() {
        REST_CLIENT_LOGGER.setLevel(originalRestClientLogLevel);
        RETRY_LOGGER.setLevel(originalRetryLogLevel);
    }

    @Test
    void realClientChainPostsOnceToExactPathWithConfiguredModel() {
        ClientHarness harness = clientHarness(neverRetry());
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.model").value(MODEL))
                .andRespond(withSuccess(successResponse(), MediaType.APPLICATION_JSON));

        String answer = harness.generator().generate(PROMPT_MARKER, CONTEXT_MARKER, 1);

        assertThat(answer).isEqualTo("建议先确认需求。[来源1]");
        harness.server().verify();
    }

    @Test
    void realClientChainProducesSafeInspectableRequestStructure() {
        ClientHarness harness = clientHarness(neverRetry());
        AtomicReference<SafeRequestSnapshot> captured = new AtomicReference<>();
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> captured.set(safeSnapshot((MockClientHttpRequest) request)))
                .andRespond(withSuccess(successResponse(), MediaType.APPLICATION_JSON));

        harness.generator().generate(PROMPT_MARKER, CONTEXT_MARKER, 1);

        SafeRequestSnapshot snapshot = captured.get();
        assertThat(snapshot).isNotNull();
        assertThat(snapshot.fields()).containsExactly(
                new FieldShape("max_tokens", "NUMBER", "800"),
                new FieldShape("messages", "ARRAY", "count=2"),
                new FieldShape("model", "STRING", MODEL),
                new FieldShape("stream", "BOOLEAN", "false"),
                new FieldShape("temperature", "NUMBER", "0.1")
        );
        assertThat(snapshot.messages()).hasSize(2);
        assertThat(snapshot.messages()).extracting(MessageShape::role)
                .containsExactly("system", "user");
        assertThat(snapshot.messages()).allSatisfy(message -> {
            assertThat(message.contentType()).isEqualTo("STRING");
            assertThat(message.contentCodePoints()).isPositive();
            assertThat(message.empty()).isFalse();
        });
        assertThat(snapshot.headerNames()).containsExactly("Authorization", "Content-Length", "Content-Type");
        assertThat(snapshot.bodyByteLength()).isBetween(1, 64 * 1024);
        harness.server().verify();
    }

    @ParameterizedTest
    @CsvSource({
            "400, BAD_REQUEST, NON_TRANSIENT_AI",
            "401, UNAUTHORIZED, NON_TRANSIENT_AI",
            "402, PAYMENT_REQUIRED, NON_TRANSIENT_AI",
            "403, FORBIDDEN, NON_TRANSIENT_AI",
            "404, NOT_FOUND, NON_TRANSIENT_AI",
            "422, UNPROCESSABLE_ENTITY, NON_TRANSIENT_AI",
            "429, RATE_LIMITED, NON_TRANSIENT_AI",
            "500, SERVER_ERROR, TRANSIENT_AI",
            "503, SERVER_ERROR, TRANSIENT_AI"
    })
    void realClientChainObservesProviderStatusWithoutExposingResponseBody(
            int status,
            DeepSeekSafeHttpObservationInterceptor.HttpFailureCategory expectedHttpCategory,
            DeepSeekFailureClassifier.Category expectedCategory
    ) {
        ClientHarness harness = clientHarness(neverRetry());
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andRespond(withStatus(HttpStatus.valueOf(status))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"error":{
                                  "type":"invalid_request_error",
                                  "code":"model_not_found",
                                  "message":"%s"
                                }}
                                """.formatted(RESPONSE_MARKER)));
        CapturedLogs observerLogs = captureLogs(DeepSeekSafeHttpObservationInterceptor.class);
        ExternalServiceUnavailableException thrown;
        try {
            thrown = org.assertj.core.api.Assertions.catchThrowableOfType(
                    () -> harness.generator().generate(PROMPT_MARKER, CONTEXT_MARKER, 1),
                    ExternalServiceUnavailableException.class);
        } finally {
            observerLogs.close();
        }

        assertThat(thrown.getCause()).isInstanceOfAny(NonTransientAiException.class, TransientAiException.class);
        assertThat(DeepSeekFailureClassifier.classify(thrown.getCause()).category()).isEqualTo(expectedCategory);
        assertThat(DeepSeekFailureClassifier.classify(thrown.getCause()).httpStatus()).isNull();
        assertThat(observerLogs.events()).hasSize(1);
        ILoggingEvent event = observerLogs.events().getFirst();
        assertThat(event.getFormattedMessage())
                .contains("event=deepseek_http_failed")
                .contains("httpStatus=" + status)
                .contains("category=" + expectedHttpCategory)
                .contains("errorType=invalid_request_error")
                .contains("errorCode=model_not_found")
                .contains("proxyMode=direct")
                .doesNotContain(TEST_API_KEY, RESPONSE_MARKER, PROMPT_MARKER, CONTEXT_MARKER);
        assertThat(event.getThrowableProxy()).isNull();
        harness.server().verify();
    }

    @Test
    void observedErrorResponseCanBeReadAgainByDownstreamHandler() throws Exception {
        byte[] responseBody = ("""
                {"error":{"type":"invalid_request_error","code":"model_not_found","message":"%s"}}
                """.formatted(RESPONSE_MARKER)).getBytes(StandardCharsets.UTF_8);
        DeepSeekSafeHttpObservationInterceptor interceptor = new DeepSeekSafeHttpObservationInterceptor(
                new ObjectMapper(), DeepSeekSafeHttpObservationInterceptor.ProxyMode.DIRECT);
        MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.POST, java.net.URI.create(COMPLETIONS_URL));
        MockClientHttpResponse original = new MockClientHttpResponse(responseBody, HttpStatus.BAD_REQUEST);

        org.springframework.http.client.ClientHttpResponse observed = interceptor.intercept(
                request, new byte[0], (ignoredRequest, ignoredBody) -> original);
        try {
            assertThat(observed.getBody().readAllBytes()).isEqualTo(responseBody);
            assertThat(observed.getBody().readAllBytes()).isEqualTo(responseBody);
        } finally {
            observed.close();
        }
    }

    @Test
    void knownOversizedErrorResponseIsNotPreReadAndLogsNoMetadata() throws Exception {
        byte[] responseBody = oversizedErrorResponse();
        DeepSeekSafeHttpObservationInterceptor interceptor = new DeepSeekSafeHttpObservationInterceptor(
                new ObjectMapper(), DeepSeekSafeHttpObservationInterceptor.ProxyMode.DIRECT);
        MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.POST, URI.create(COMPLETIONS_URL));
        MockClientHttpResponse original = new MockClientHttpResponse(responseBody, HttpStatus.BAD_REQUEST);
        original.getHeaders().setContentLength(responseBody.length);

        CapturedLogs observerLogs = captureLogs(DeepSeekSafeHttpObservationInterceptor.class);
        org.springframework.http.client.ClientHttpResponse observed;
        try {
            observed = interceptor.intercept(request, new byte[0], (ignoredRequest, ignoredBody) -> original);
        } finally {
            observerLogs.close();
        }

        try {
            assertThat(observed).isSameAs(original);
            assertThat(observed.getBody().readAllBytes()).isEqualTo(responseBody);
            assertOversizedObserverLog(observerLogs);
        } finally {
            observed.close();
        }
    }

    @Test
    void unknownLengthOversizedErrorResponseIsBoundedAndFullyReplayed() throws Exception {
        byte[] responseBody = oversizedErrorResponse();
        DeepSeekSafeHttpObservationInterceptor interceptor = new DeepSeekSafeHttpObservationInterceptor(
                new ObjectMapper(), DeepSeekSafeHttpObservationInterceptor.ProxyMode.DIRECT);
        MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.POST, URI.create(COMPLETIONS_URL));
        MockClientHttpResponse original = new MockClientHttpResponse(responseBody, HttpStatus.BAD_REQUEST);
        original.getHeaders().set(HttpHeaders.TRANSFER_ENCODING, "chunked");
        assertThat(original.getHeaders().getContentLength()).isEqualTo(-1);

        CapturedLogs observerLogs = captureLogs(DeepSeekSafeHttpObservationInterceptor.class);
        org.springframework.http.client.ClientHttpResponse observed;
        try {
            observed = interceptor.intercept(request, new byte[0], (ignoredRequest, ignoredBody) -> original);
        } finally {
            observerLogs.close();
        }

        try {
            assertThat(observed).isNotSameAs(original);
            assertThat(observed.getBody().readAllBytes()).isEqualTo(responseBody);
            assertOversizedObserverLog(observerLogs);
        } finally {
            observed.close();
        }
    }

    @Test
    void oversizedErrorStillReachesSpringAiHandlerWithoutLeakingBody() {
        ClientHarness harness = clientHarness(neverRetry());
        String responseBody = new String(oversizedErrorResponse(), StandardCharsets.UTF_8);
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(responseBody));
        CapturedLogs observerLogs = captureLogs(DeepSeekSafeHttpObservationInterceptor.class);
        ExternalServiceUnavailableException thrown;
        try {
            thrown = org.assertj.core.api.Assertions.catchThrowableOfType(
                    () -> harness.generator().generate(PROMPT_MARKER, CONTEXT_MARKER, 1),
                    ExternalServiceUnavailableException.class);
        } finally {
            observerLogs.close();
        }

        assertThat(thrown).hasCauseInstanceOf(NonTransientAiException.class);
        assertOversizedObserverLog(observerLogs);
        harness.server().verify();
    }

    @Test
    void independentRestClientDoesNotUseDeepSeekObserver() {
        RestClient.Builder independentBuilder = RestClient.builder();
        MockRestServiceServer independentServer = MockRestServiceServer.bindTo(independentBuilder).build();
        RestClient independentClient = independentBuilder.baseUrl("https://embedding.invalid/v1").build();
        independentServer.expect(once(), requestTo("https://embedding.invalid/v1/embeddings"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body(RESPONSE_MARKER));
        CapturedLogs observerLogs = captureLogs(DeepSeekSafeHttpObservationInterceptor.class);
        try {
            assertThatThrownBy(() -> independentClient.post().uri("/embeddings").retrieve().toBodilessEntity())
                    .isInstanceOf(org.springframework.web.client.RestClientResponseException.class);
        } finally {
            observerLogs.close();
        }

        assertThat(observerLogs.events()).isEmpty();
        independentServer.verify();
    }

    @Test
    void structuredRestClientStatusUsesStatusCodeWithoutReadingBody() {
        HttpClientErrorException clientError = HttpClientErrorException.create(
                HttpStatus.UNAUTHORIZED,
                "ignored status text",
                HttpHeaders.EMPTY,
                RESPONSE_MARKER.getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8
        );
        HttpServerErrorException serverError = HttpServerErrorException.create(
                HttpStatus.SERVICE_UNAVAILABLE,
                "ignored status text",
                HttpHeaders.EMPTY,
                RESPONSE_MARKER.getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8
        );

        assertThat(DeepSeekFailureClassifier.classify(clientError))
                .extracting(DeepSeekFailureClassifier.Details::category,
                        DeepSeekFailureClassifier.Details::httpStatus)
                .containsExactly(DeepSeekFailureClassifier.Category.HTTP_CLIENT_ERROR, 401);
        assertThat(DeepSeekFailureClassifier.classify(serverError))
                .extracting(DeepSeekFailureClassifier.Details::category,
                        DeepSeekFailureClassifier.Details::httpStatus)
                .containsExactly(DeepSeekFailureClassifier.Category.HTTP_SERVER_ERROR, 503);
    }

    @ParameterizedTest
    @MethodSource("resourceFailures")
    void classifiesResourceAccessRootCauses(
            RuntimeException failure,
            DeepSeekFailureClassifier.Category expectedCategory,
            Class<? extends Throwable> expectedRootType
    ) {
        DeepSeekFailureClassifier.Details details = DeepSeekFailureClassifier.classify(failure);

        assertThat(details.category()).isEqualTo(expectedCategory);
        assertThat(details.rootType()).isEqualTo(expectedRootType.getName());
        assertThat(details.httpStatus()).isNull();
    }

    @Test
    void invalidJsonIsClassifiedAsResponseConversionFailure() {
        ClientHarness harness = clientHarness(neverRetry());
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andRespond(withSuccess("not-json-" + RESPONSE_MARKER, MediaType.APPLICATION_JSON));

        ExternalServiceUnavailableException thrown = org.assertj.core.api.Assertions.catchThrowableOfType(
                () -> harness.generator().generate(PROMPT_MARKER, CONTEXT_MARKER, 1),
                ExternalServiceUnavailableException.class);

        assertThat(thrown.getCause()).isNotNull();
        assertThat(DeepSeekFailureClassifier.classify(thrown.getCause()).category())
                .isEqualTo(DeepSeekFailureClassifier.Category.RESPONSE_CONVERSION);
        harness.server().verify();
    }

    @Test
    void safeLogContainsOnlyClassificationAndTypeMetadata() {
        ClientHarness harness = clientHarness(neverRetry());
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"" + RESPONSE_MARKER + "\"}"));
        Logger logger = (Logger) LoggerFactory.getLogger(DeepSeekRagAnswerGenerator.class);
        Level originalLevel = logger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.WARN);
        try {
            assertThatThrownBy(() -> harness.generator().generate(PROMPT_MARKER, CONTEXT_MARKER, 1))
                    .isInstanceOf(ExternalServiceUnavailableException.class)
                    .hasCauseInstanceOf(NonTransientAiException.class);
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(originalLevel);
            appender.stop();
        }

        assertThat(appender.list).hasSize(1);
        ILoggingEvent event = appender.list.getFirst();
        assertThat(event.getFormattedMessage())
                .contains("event=rag_model_call_failed")
                .contains("category=NON_TRANSIENT_AI")
                .contains("outerType=")
                .contains("rootType=")
                .contains("httpStatus=none")
                .doesNotContain(TEST_API_KEY, RESPONSE_MARKER, PROMPT_MARKER, CONTEXT_MARKER);
        assertThat(event.getThrowableProxy()).isNull();
        harness.server().verify();
    }

    @Test
    void originalCauseIsPreserved() {
        ClientHarness harness = clientHarness(neverRetry());
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body(RESPONSE_MARKER));

        ExternalServiceUnavailableException thrown = org.assertj.core.api.Assertions.catchThrowableOfType(
                () -> harness.generator().generate(PROMPT_MARKER, CONTEXT_MARKER, 1),
                ExternalServiceUnavailableException.class);

        assertThat(thrown.getCause()).isInstanceOf(NonTransientAiException.class);
        harness.server().verify();
    }

    @Test
    void classifierTerminatesWhenCauseChainContainsACycle() {
        RuntimeException cyclic = new RuntimeException("sensitive") {
            @Override
            public synchronized Throwable getCause() {
                return this;
            }
        };

        DeepSeekFailureClassifier.Details details = DeepSeekFailureClassifier.classify(cyclic);

        assertThat(details.category()).isEqualTo(DeepSeekFailureClassifier.Category.UNKNOWN);
        assertThat(details.outerType()).isEqualTo(cyclic.getClass().getName());
        assertThat(details.rootType()).isEqualTo(cyclic.getClass().getName());
    }

    @Test
    void retryPropertyZeroAllowsContextAndSendsOnePhysicalRequest() {
        assertRetryRequestCount(0, 1);
    }

    @Test
    void retryPropertyOneAllowsContextAndSendsTwoPhysicalRequests() {
        assertRetryRequestCount(1, 2);
    }

    @Test
    void deepSeekBeansAreCreatedWithoutLoadingEnvLocalOrExternalSystems() {
        deepSeekBeanContext(TEST_API_KEY)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ChatClient.class);
                    assertThat(context).hasBean(DeepSeekRagClientConfiguration.CHAT_CLIENT_BEAN_NAME);
                    assertThat(context).hasSingleBean(DeepSeekRagAnswerGenerator.class);
                    assertThat(StreamSupport.stream(
                                    context.getEnvironment().getPropertySources().spliterator(), false)
                            .map(propertySource -> propertySource.getName().toLowerCase())
                            .noneMatch(name -> name.contains(".env.local"))).isTrue();
                });
    }

    @Test
    void explicitProxyIsScopedToDeepSeekBeanAndDoesNotLoadEnvLocal() {
        deepSeekBeanContext(TEST_API_KEY)
                .withPropertyValues(
                        "deepseek.rag.proxy-host=127.0.0.1",
                        "deepseek.rag.proxy-port=7897"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ChatClient.class);
                    assertThat(context).doesNotHaveBean(ProxySelector.class);
                    assertThat(context).doesNotHaveBean(HttpClient.class);
                    assertThat(StreamSupport.stream(
                                    context.getEnvironment().getPropertySources().spliterator(), false)
                            .map(propertySource -> propertySource.getName().toLowerCase())
                            .noneMatch(name -> name.contains(".env.local"))).isTrue();
                });
    }

    @Test
    void explicitProxySelectorUsesConfiguredEndpointWithoutResolvingIt() {
        ProxySelector selector = DeepSeekRagClientConfiguration.explicitProxySelector("127.0.0.1", 7897);

        List<Proxy> proxies = selector.select(URI.create("https://api.deepseek.com/models"));

        assertThat(proxies).hasSize(1);
        assertThat(proxies.getFirst().type()).isEqualTo(Proxy.Type.HTTP);
        assertThat(proxies.getFirst().address()).isInstanceOfSatisfying(InetSocketAddress.class, address -> {
            assertThat(address.getHostString()).isEqualTo("127.0.0.1");
            assertThat(address.getPort()).isEqualTo(7897);
            assertThat(address.isUnresolved()).isTrue();
        });
    }

    @Test
    void customTimeoutPropertiesCreateBeanWithoutNetwork() {
        deepSeekBeanContext(TEST_API_KEY)
                .withPropertyValues(
                        "deepseek.rag.connect-timeout=7s",
                        "deepseek.rag.read-timeout=11s"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasBean(DeepSeekRagClientConfiguration.CHAT_CLIENT_BEAN_NAME);
                });
    }

    @Test
    void dedicatedTransportAppliesConnectAndReadTimeoutsWithoutNetwork() {
        Duration connectTimeout = Duration.ofSeconds(7);
        Duration readTimeout = Duration.ofSeconds(11);

        DeepSeekRagClientConfiguration.DeepSeekHttpTransport transport =
                DeepSeekRagClientConfiguration.deepSeekHttpTransport(
                        "", 0, connectTimeout, readTimeout);

        assertThat(transport.proxyConfigured()).isFalse();
        assertThat(transport.httpClient().connectTimeout()).contains(connectTimeout);
        assertThat(ReflectionTestUtils.getField(transport.requestFactory(), "readTimeout"))
                .isEqualTo(readTimeout);
    }

    @Test
    void rejectsNonPositiveDeepSeekTimeoutsBeforeAnyRequest() {
        assertThatThrownBy(() -> DeepSeekRagClientConfiguration.deepSeekHttpTransport(
                "", 0, Duration.ZERO, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("DeepSeek connect timeout must be positive");
        assertThatThrownBy(() -> DeepSeekRagClientConfiguration.deepSeekHttpTransport(
                "", 0, Duration.ofSeconds(1), Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("DeepSeek read timeout must be positive");
    }

    @Test
    void incompleteProxyConfigurationFailsBeforeAnyRequest() {
        deepSeekBeanContext(TEST_API_KEY)
                .withPropertyValues("deepseek.rag.proxy-host=127.0.0.1")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseMessage("DeepSeek proxy port must be between 1 and 65535");
                });
    }

    @Test
    void unresolvedApiKeyPlaceholderFailsBeforeAnyRequest() {
        deepSeekBeanContext("${DEEPSEEK_API_KEY}")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseMessage("DeepSeek API key must resolve");
                });
    }

    private void assertRetryRequestCount(int configuredRetries, int expectedRequests) {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SpringAiRetryAutoConfiguration.class))
                .withPropertyValues(
                        "spring.ai.retry.max-attempts=" + configuredRetries,
                        "spring.ai.retry.backoff.initial-interval=1ms",
                        "spring.ai.retry.backoff.max-interval=1ms"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    RetryTemplate retryTemplate = context.getBean(RetryTemplate.class);
                    ClientHarness harness = clientHarness(retryTemplate);
                    harness.server().expect(ExpectedCount.times(expectedRequests), requestTo(COMPLETIONS_URL))
                            .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).body(RESPONSE_MARKER));

                    assertThatThrownBy(() -> harness.generator().generate(PROMPT_MARKER, CONTEXT_MARKER, 1))
                            .isInstanceOf(ExternalServiceUnavailableException.class);
                    harness.server().verify();
                });
    }

    private ApplicationContextRunner deepSeekBeanContext(String apiKey) {
        return new ApplicationContextRunner()
                .withUserConfiguration(DeepSeekRagClientConfiguration.class)
                .withBean(DeepSeekConnectionProperties.class, () -> {
                    DeepSeekConnectionProperties properties = new DeepSeekConnectionProperties();
                    properties.setBaseUrl(BASE_URL);
                    properties.setApiKey(apiKey);
                    return properties;
                })
                .withBean(DeepSeekChatProperties.class, () -> {
                    DeepSeekChatProperties properties = new DeepSeekChatProperties();
                    properties.setModel(MODEL);
                    properties.setCompletionsPath("/chat/completions");
                    properties.setBetaPrefixPath("/beta");
                    properties.setTemperature(0.2);
                    properties.setMaxTokens(1200);
                    return properties;
                })
                .withBean(RetryTemplate.class, DeepSeekRagAnswerGeneratorClientTests::neverRetry)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(DeepSeekRagAnswerGenerator.class);
    }

    private ClientHarness clientHarness(RetryTemplate retryTemplate) {
        DeepSeekSafeHttpObservationInterceptor observer = new DeepSeekSafeHttpObservationInterceptor(
                new ObjectMapper(), DeepSeekSafeHttpObservationInterceptor.ProxyMode.DIRECT);
        RestClient.Builder restClientBuilder = RestClient.builder().requestInterceptor(observer);
        MockRestServiceServer server = MockRestServiceServer.bindTo(restClientBuilder).build();
        DeepSeekApi api = DeepSeekApi.builder()
                .baseUrl(BASE_URL)
                .apiKey(TEST_API_KEY)
                .restClientBuilder(restClientBuilder)
                .webClientBuilder(WebClient.builder())
                .build();
        DeepSeekChatModel model = DeepSeekChatModel.builder()
                .deepSeekApi(api)
                .options(DeepSeekChatOptions.builder()
                        .model(MODEL)
                        .temperature(0.2)
                        .maxTokens(1200)
                        .build())
                .retryTemplate(retryTemplate)
                .build();
        return new ClientHarness(new DeepSeekRagAnswerGenerator(ChatClient.builder(model).build()), server);
    }

    private static CapturedLogs captureLogs(Class<?> loggerType) {
        Logger logger = (Logger) LoggerFactory.getLogger(loggerType);
        Level originalLevel = logger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.WARN);
        return new CapturedLogs(logger, originalLevel, appender);
    }

    private static SafeRequestSnapshot safeSnapshot(MockClientHttpRequest request) {
        assertThat(request.getHeaders().getContentType()).isNotNull();
        assertThat(request.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        assertThat(request.getHeaders().containsHeader(HttpHeaders.AUTHORIZATION)).isTrue();
        byte[] requestBody = request.getBodyAsBytes();
        JsonNode root = new ObjectMapper().readTree(requestBody);
        List<FieldShape> fields = root.properties().stream()
                .map(entry -> new FieldShape(
                        entry.getKey(),
                        entry.getValue().getNodeType().name(),
                        safeTopLevelValue(entry.getKey(), entry.getValue())
                ))
                .sorted(Comparator.comparing(FieldShape::name))
                .toList();
        List<MessageShape> messages = new ArrayList<>();
        JsonNode messageArray = root.get("messages");
        if (messageArray != null && messageArray.isArray()) {
            for (JsonNode message : messageArray) {
                JsonNode content = message.get("content");
                String contentType = content == null ? "MISSING" : content.getNodeType().name();
                int contentCodePoints = content != null && content.isTextual()
                        ? content.asText().codePointCount(0, content.asText().length())
                        : -1;
                messages.add(new MessageShape(
                        message.path("role").asText("missing"),
                        contentType,
                        contentCodePoints,
                        content == null || content.isNull() || (content.isTextual() && content.asText().isEmpty())
                ));
            }
        }
        List<String> headerNames = request.getHeaders().headerNames().stream().sorted().toList();
        return new SafeRequestSnapshot(fields, List.copyOf(messages), headerNames, requestBody.length);
    }

    private static String safeTopLevelValue(String name, JsonNode value) {
        Set<String> numericFields = Set.of(
                "temperature", "top_p", "max_tokens", "frequency_penalty", "presence_penalty"
        );
        if (name.equals("model") || name.equals("reasoning_effort") || name.equals("tool_choice")) {
            return value.isTextual() ? value.asText() : value.getNodeType().name();
        }
        if (name.equals("stream")) {
            return value.isBoolean() ? Boolean.toString(value.booleanValue()) : value.getNodeType().name();
        }
        if (numericFields.contains(name)) {
            return value.isNumber() ? value.toString() : value.getNodeType().name();
        }
        if (name.equals("messages") || name.equals("stop") || name.equals("tools")) {
            return value.isArray() ? "count=" + value.size() : value.getNodeType().name();
        }
        if (name.equals("thinking") || name.equals("response_format")) {
            return value.isObject() ? "fields=" + value.propertyNames().stream().sorted().toList()
                    : value.getNodeType().name();
        }
        return "not-recorded";
    }

    private static RetryTemplate neverRetry() {
        RetryPolicy policy = RetryPolicy.builder()
                .maxRetries(0)
                .includes(TransientAiException.class, ResourceAccessException.class)
                .delay(Duration.ZERO)
                .build();
        return new RetryTemplate(policy);
    }

    private static Stream<Arguments> resourceFailures() {
        return Stream.of(
                Arguments.of(
                        new ResourceAccessException("sensitive", new UnknownHostException("sensitive")),
                        DeepSeekFailureClassifier.Category.DNS,
                        UnknownHostException.class),
                Arguments.of(
                        new ResourceAccessException("sensitive", new SSLHandshakeException("sensitive")),
                        DeepSeekFailureClassifier.Category.TLS,
                        SSLHandshakeException.class),
                Arguments.of(
                        new ResourceAccessException("sensitive", new ConnectException("sensitive")),
                        DeepSeekFailureClassifier.Category.CONNECTION,
                        ConnectException.class),
                Arguments.of(
                        new ResourceAccessException("sensitive", new SocketTimeoutException("sensitive")),
                        DeepSeekFailureClassifier.Category.TIMEOUT,
                        SocketTimeoutException.class),
                Arguments.of(
                        new ResourceAccessException("sensitive"),
                        DeepSeekFailureClassifier.Category.RESOURCE_ACCESS,
                        ResourceAccessException.class),
                Arguments.of(
                        new HttpMessageConversionException("sensitive"),
                        DeepSeekFailureClassifier.Category.RESPONSE_CONVERSION,
                        HttpMessageConversionException.class),
                Arguments.of(
                        new IllegalStateException("sensitive"),
                        DeepSeekFailureClassifier.Category.UNKNOWN,
                        IllegalStateException.class)
        );
    }

    private static String successResponse() {
        return """
                {
                  "id": "test-completion",
                  "choices": [
                    {
                      "finish_reason": "stop",
                      "index": 0,
                      "message": {
                        "content": "建议先确认需求。[来源1]",
                        "role": "assistant"
                      },
                      "logprobs": null
                    }
                  ],
                  "created": 1,
                  "model": "deepseek-v4-flash",
                  "system_fingerprint": "test",
                  "object": "chat.completion",
                  "usage": {
                    "completion_tokens": 5,
                    "prompt_tokens": 5,
                    "total_tokens": 10
                  }
                }
                """;
    }

    private static byte[] oversizedErrorResponse() {
        String response = """
                {"error":{"type":"invalid_request_error","code":"model_not_found","message":"%s"},
                 "padding":"%s"}
                """.formatted(RESPONSE_MARKER, "x".repeat(65 * 1024));
        return response.getBytes(StandardCharsets.UTF_8);
    }

    private static void assertOversizedObserverLog(CapturedLogs observerLogs) {
        assertThat(observerLogs.events()).hasSize(1);
        ILoggingEvent event = observerLogs.events().getFirst();
        assertThat(event.getFormattedMessage())
                .contains("event=deepseek_http_failed")
                .contains("httpStatus=400")
                .contains("category=BAD_REQUEST")
                .contains("errorType=none")
                .contains("errorCode=none")
                .doesNotContain(TEST_API_KEY, RESPONSE_MARKER, PROMPT_MARKER, CONTEXT_MARKER);
        assertThat(event.getThrowableProxy()).isNull();
    }

    private record ClientHarness(DeepSeekRagAnswerGenerator generator, MockRestServiceServer server) {
    }

    private record FieldShape(String name, String type, String safeValue) {
    }

    private record MessageShape(String role, String contentType, int contentCodePoints, boolean empty) {
    }

    private record SafeRequestSnapshot(
            List<FieldShape> fields,
            List<MessageShape> messages,
            List<String> headerNames,
            int bodyByteLength
    ) {
    }

    private record CapturedLogs(Logger logger, Level originalLevel, ListAppender<ILoggingEvent> appender)
            implements AutoCloseable {

        List<ILoggingEvent> events() {
            return List.copyOf(appender.list);
        }

        @Override
        public void close() {
            logger.detachAppender(appender);
            logger.setLevel(originalLevel);
            appender.stop();
        }
    }
}
