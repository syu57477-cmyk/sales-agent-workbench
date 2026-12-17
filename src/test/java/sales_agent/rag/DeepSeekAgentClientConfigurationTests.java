package sales_agent.rag;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatProperties;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekConnectionProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.PropertySource;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import sales_agent.agent.ToolCallContentNormalizingChatModel;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Locale;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

class DeepSeekAgentClientConfigurationTests {

    @Test
    void createsDedicatedAgentChatClientWithoutNetworkOrEnvLocal() {
        new ApplicationContextRunner()
                .withUserConfiguration(DeepSeekAgentClientConfiguration.class)
                .withPropertyValues(
                        "spring.profiles.active=test",
                        "spring.ai.model.chat=deepseek",
                        "deepseek.rag.connect-timeout=2s",
                        "deepseek.rag.read-timeout=3s"
                )
                .withBean(DeepSeekConnectionProperties.class, () -> {
                    DeepSeekConnectionProperties properties = new DeepSeekConnectionProperties();
                    properties.setBaseUrl("https://deepseek-agent.invalid");
                    properties.setApiKey("FAKE_DAY9_BEAN_API_KEY");
                    return properties;
                })
                .withBean(DeepSeekChatProperties.class, () -> {
                    DeepSeekChatProperties properties = new DeepSeekChatProperties();
                    properties.setModel("deepseek-v4-flash");
                    properties.setCompletionsPath("/chat/completions");
                    properties.setBetaPrefixPath("/beta");
                    return properties;
                })
                .withBean(RetryTemplate.class, DeepSeekAgentClientConfigurationTests::neverRetry)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(
                            DeepSeekAgentClientConfiguration.CHAT_CLIENT_BEAN_NAME,
                            ChatClient.class
                    )).isNotNull();
                    assertThat(context.getEnvironment().getActiveProfiles()).contains("test");
                    assertThat(StreamSupport.stream(
                                    context.getEnvironment().getPropertySources().spliterator(), false)
                            .map(PropertySource::getName)
                            .map(name -> name.toLowerCase(Locale.ROOT)))
                            .noneMatch(name -> name.contains(".env.local"));
                    assertThat(context).hasSingleBean(ChatClient.class);
                    assertThat(ToolCallContentNormalizingChatModel.class).isFinal();
                });
    }

    private static RetryTemplate neverRetry() {
        return new RetryTemplate(RetryPolicy.builder()
                .maxRetries(0)
                .delay(Duration.ZERO)
                .build());
    }
}
