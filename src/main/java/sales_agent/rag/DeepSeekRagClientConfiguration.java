package sales_agent.rag;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.deepseek.DeepSeekChatModel;
import org.springframework.ai.deepseek.api.DeepSeekApi;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatProperties;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekConnectionProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "deepseek", matchIfMissing = true)
class DeepSeekRagClientConfiguration {

    static final String CHAT_CLIENT_BEAN_NAME = "deepSeekRagChatClient";

    @Bean(name = CHAT_CLIENT_BEAN_NAME)
    ChatClient deepSeekRagChatClient(
            DeepSeekConnectionProperties connectionProperties,
            DeepSeekChatProperties chatProperties,
            RetryTemplate retryTemplate,
            ObjectMapper objectMapper,
            @Value("${deepseek.rag.proxy-host:}") String proxyHost,
            @Value("${deepseek.rag.proxy-port:0}") int proxyPort,
            @Value("${deepseek.rag.connect-timeout:10s}") String connectTimeoutValue,
            @Value("${deepseek.rag.read-timeout:60s}") String readTimeoutValue
    ) {
        String baseUrl = firstText(chatProperties.getBaseUrl(), connectionProperties.getBaseUrl());
        String apiKey = firstText(chatProperties.getApiKey(), connectionProperties.getApiKey());
        Assert.hasText(baseUrl, "DeepSeek base URL must be set");
        Assert.hasText(apiKey, "DeepSeek API key must be set");
        Assert.isTrue(!isUnresolvedPlaceholder(apiKey), "DeepSeek API key must resolve");

        Duration connectTimeout = parseTimeout(
                connectTimeoutValue, "DeepSeek connect timeout must be a valid duration");
        Duration readTimeout = parseTimeout(
                readTimeoutValue, "DeepSeek read timeout must be a valid duration");
        DeepSeekHttpTransport transport = deepSeekHttpTransport(
                proxyHost, proxyPort, connectTimeout, readTimeout);
        DeepSeekSafeHttpObservationInterceptor.ProxyMode proxyMode = transport.proxyConfigured()
                ? DeepSeekSafeHttpObservationInterceptor.ProxyMode.EXPLICIT
                : DeepSeekSafeHttpObservationInterceptor.detectProxyMode(URI.create(baseUrl));

        DeepSeekSafeHttpObservationInterceptor observer = new DeepSeekSafeHttpObservationInterceptor(
                objectMapper,
                proxyMode
        );
        RestClient.Builder restClientBuilder = RestClient.builder()
                .requestFactory(transport.requestFactory())
                .requestInterceptor(observer);
        DeepSeekApi api = DeepSeekApi.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .completionsPath(chatProperties.getCompletionsPath())
                .betaPrefixPath(chatProperties.getBetaPrefixPath())
                .restClientBuilder(restClientBuilder)
                .webClientBuilder(WebClient.builder())
                .build();
        DeepSeekChatModel model = DeepSeekChatModel.builder()
                .deepSeekApi(api)
                .options(chatProperties.toOptions())
                .retryTemplate(retryTemplate)
                .build();
        return ChatClient.builder(model).build();
    }

    private static String firstText(String preferred, String fallback) {
        return StringUtils.hasText(preferred) ? preferred : fallback;
    }

    static ProxySelector explicitProxySelector(String host, int port) {
        Assert.hasText(host, "DeepSeek proxy host must be set when proxy is configured");
        Assert.isTrue(port >= 1 && port <= 65_535, "DeepSeek proxy port must be between 1 and 65535");
        return ProxySelector.of(InetSocketAddress.createUnresolved(host, port));
    }

    static DeepSeekHttpTransport deepSeekHttpTransport(
            String proxyHost,
            int proxyPort,
            Duration connectTimeout,
            Duration readTimeout
    ) {
        validatePositiveTimeout(connectTimeout, "DeepSeek connect timeout must be positive");
        validatePositiveTimeout(readTimeout, "DeepSeek read timeout must be positive");
        boolean proxyConfigured = StringUtils.hasText(proxyHost) || proxyPort != 0;
        HttpClient.Builder httpClientBuilder = HttpClient.newBuilder().connectTimeout(connectTimeout);
        if (proxyConfigured) {
            httpClientBuilder.proxy(explicitProxySelector(proxyHost, proxyPort));
        }
        HttpClient httpClient = httpClientBuilder.build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        return new DeepSeekHttpTransport(requestFactory, httpClient, proxyConfigured);
    }

    private static void validatePositiveTimeout(Duration timeout, String message) {
        Assert.notNull(timeout, message);
        Assert.isTrue(!timeout.isZero() && !timeout.isNegative(), message);
    }

    private static Duration parseTimeout(String value, String message) {
        try {
            return DurationStyle.detectAndParse(value.strip());
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException(message, exception);
        }
    }

    private static boolean isUnresolvedPlaceholder(String value) {
        return value.startsWith("${") && value.endsWith("}");
    }

    record DeepSeekHttpTransport(
            JdkClientHttpRequestFactory requestFactory,
            HttpClient httpClient,
            boolean proxyConfigured
    ) {
    }
}
