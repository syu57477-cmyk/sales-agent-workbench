package sales_agent.rag;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.deepseek.DeepSeekChatModel;
import org.springframework.ai.deepseek.api.DeepSeekApi;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatProperties;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekConnectionProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;
import sales_agent.agent.ToolCallContentNormalizingChatModel;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "deepseek", matchIfMissing = true)
class DeepSeekAgentClientConfiguration {

    static final String CHAT_CLIENT_BEAN_NAME = "deepSeekAgentChatClient";

    @Bean(name = CHAT_CLIENT_BEAN_NAME)
    ChatClient deepSeekAgentChatClient(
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
        DeepSeekRagClientConfiguration.DeepSeekHttpTransport transport =
                DeepSeekRagClientConfiguration.deepSeekHttpTransport(
                        proxyHost, proxyPort, connectTimeout, readTimeout);
        DeepSeekSafeHttpObservationInterceptor.ProxyMode proxyMode = transport.proxyConfigured()
                ? DeepSeekSafeHttpObservationInterceptor.ProxyMode.EXPLICIT
                : DeepSeekSafeHttpObservationInterceptor.detectProxyMode(URI.create(baseUrl));

        RestClient.Builder restClientBuilder = RestClient.builder()
                .requestFactory(transport.requestFactory())
                .requestInterceptor(new DeepSeekSafeHttpObservationInterceptor(objectMapper, proxyMode));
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
        return ChatClient.builder(new ToolCallContentNormalizingChatModel(model)).build();
    }

    private static String firstText(String preferred, String fallback) {
        return StringUtils.hasText(preferred) ? preferred : fallback;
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
}
