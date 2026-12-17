package sales_agent.agent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.deepseek.DeepSeekChatModel;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.deepseek.api.DeepSeekApi;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;
import sales_agent.dto.AgentChatRequest;
import sales_agent.dto.AgentChatResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(OutputCaptureExtension.class)
class DeepSeekCustomerAgentServiceClientTests {

    private static final String BASE_URL = "https://deepseek-agent.invalid";
    private static final String COMPLETIONS_URL = BASE_URL + "/chat/completions";
    private static final String MODEL = "deepseek-v4-flash";
    private static final String TEST_API_KEY = "FAKE_DAY9_API_KEY_SENSITIVE_MARKER";
    private static final String PROMPT_MARKER = "FAKE_DAY9_PROMPT_SENSITIVE_MARKER";
    private static final String RESPONSE_MARKER = "FAKE_DAY9_RESPONSE_SENSITIVE_MARKER";

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void realDeepSeekChainRegistersOneToolExecutesItAndReturnsFinalAnswer() {
        CustomerQueryService queryService = mock(CustomerQueryService.class);
        when(queryService.query(any())).thenReturn(new CustomerQueryResult(
                CustomerQueryResult.Status.FOUND,
                List.of(new CustomerQueryCustomer(7L, "Mock Customer", "HIGH", null, null))
        ));
        ClientHarness harness = harness(queryService);
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andExpect(request -> assertInitialToolRequest((MockClientHttpRequest) request))
                .andRespond(withSuccess(toolCallResponse(), MediaType.APPLICATION_JSON));
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andExpect(request -> assertToolResultRequest((MockClientHttpRequest) request))
                .andRespond(withSuccess(finalResponse("The current intention level is HIGH."), MediaType.APPLICATION_JSON));

        AgentChatResponse response = harness.service().chat(new AgentChatRequest(PROMPT_MARKER));

        assertThat(response.answer()).isEqualTo("The current intention level is HIGH.");
        assertThat(response.toolUsed()).isTrue();
        assertThat(response.toolName()).isEqualTo(CustomerQueryTool.TOOL_NAME);
        assertThat(response.customers()).containsExactly(new AgentChatResponse.CustomerReference(7L, "Mock Customer"));
        verify(queryService).query(new CustomerQueryInput("Mock Customer"));
        harness.server().verify();
    }

    @Test
    void ordinaryKnowledgeQuestionCompletesInOneRequestWithoutExecutingTool() {
        CustomerQueryService queryService = mock(CustomerQueryService.class);
        ClientHarness harness = harness(queryService);
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andExpect(request -> assertInitialToolRequest((MockClientHttpRequest) request))
                .andRespond(withSuccess(finalResponse("A general sales answer."), MediaType.APPLICATION_JSON));

        AgentChatResponse response = harness.service().chat(new AgentChatRequest("What is consultative selling?"));

        assertThat(response.answer()).isEqualTo("A general sales answer.");
        assertThat(response.toolUsed()).isFalse();
        assertThat(response.toolName()).isNull();
        verify(queryService, never()).query(any());
        harness.server().verify();
    }

    @Test
    void secondToolCallResponseIsRejectedWithoutThirdPhysicalRequest() {
        CustomerQueryService queryService = mock(CustomerQueryService.class);
        when(queryService.query(any())).thenReturn(new CustomerQueryResult(
                CustomerQueryResult.Status.NOT_FOUND, List.of()));
        ClientHarness harness = harness(queryService);
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andRespond(withSuccess(toolCallResponse(), MediaType.APPLICATION_JSON));
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andRespond(withSuccess(toolCallResponse(), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> harness.service().chat(new AgentChatRequest("Find Mock Customer")))
                .isInstanceOf(AgentInvalidResponseException.class);
        harness.server().verify();
    }

    @Test
    void upstreamErrorPreservesCauseAndLogsNoSensitiveMaterial(CapturedOutput output) {
        CustomerQueryService queryService = mock(CustomerQueryService.class);
        ClientHarness harness = harness(queryService);
        harness.server().expect(once(), requestTo(COMPLETIONS_URL))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"" + RESPONSE_MARKER + "\"}}"));

        assertThatThrownBy(() -> harness.service().chat(new AgentChatRequest(PROMPT_MARKER)))
                .isInstanceOf(AgentServiceUnavailableException.class)
                .hasCauseInstanceOf(RuntimeException.class);

        assertThat(output.getAll())
                .doesNotContain(TEST_API_KEY, RESPONSE_MARKER, PROMPT_MARKER, HttpHeaders.AUTHORIZATION);
        harness.server().verify();
    }

    @Test
    void toolCallbackMetadataUsesExpectedNameDescriptionAndSchema() {
        CustomerQueryService queryService = mock(CustomerQueryService.class);
        DeepSeekCustomerAgentService service = harness(queryService).service();

        assertThat(service.customerQueryToolCallback().getToolDefinition().name())
                .isEqualTo(CustomerQueryTool.TOOL_NAME);
        assertThat(service.customerQueryToolCallback().getToolDefinition().description())
                .isEqualTo(CustomerQueryTool.TOOL_DESCRIPTION);
        assertThat(service.customerQueryToolCallback().getToolDefinition().inputSchema())
                .contains("customerName", "Exact customer name to look up");
    }

    private ClientHarness harness(CustomerQueryService queryService) {
        RestClient.Builder restClientBuilder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restClientBuilder).build();
        DeepSeekApi api = DeepSeekApi.builder()
                .baseUrl(BASE_URL)
                .apiKey(TEST_API_KEY)
                .restClientBuilder(restClientBuilder)
                .webClientBuilder(WebClient.builder())
                .build();
        DeepSeekChatModel model = DeepSeekChatModel.builder()
                .deepSeekApi(api)
                .options(DeepSeekChatOptions.builder().model(MODEL).temperature(0.2).maxTokens(1200).build())
                .retryTemplate(neverRetry())
                .build();
        CustomerQueryTool tool = new CustomerQueryTool(queryService);
        DeepSeekCustomerAgentService service = new DeepSeekCustomerAgentService(
                ChatClient.builder(new ToolCallContentNormalizingChatModel(model)).build(),
                tool
        );
        return new ClientHarness(service, server);
    }

    private void assertInitialToolRequest(MockClientHttpRequest request) throws IOException {
        assertThat(request.getMethod()).isEqualTo(HttpMethod.POST);
        assertThat(request.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(request.getHeaders().containsHeader(HttpHeaders.AUTHORIZATION)).isTrue();
        JsonNode body = objectMapper.readTree(request.getBodyAsString());
        assertThat(body.get("model").asText()).isEqualTo(MODEL);
        assertThat(body.get("stream").asBoolean()).isFalse();
        assertThat(body.get("tools").size()).isEqualTo(1);
        assertThat(body.get("tools").get(0).get("function").get("name").asText())
                .isEqualTo(CustomerQueryTool.TOOL_NAME);
        JsonNode parameters = body.get("tools").get(0).get("function").get("parameters");
        assertThat(parameters.get("required").get(0).asText()).isEqualTo("input");
        assertThat(parameters.get("properties").get("input").get("properties").has("customerName")).isTrue();
        assertThat(body.get("messages").size()).isEqualTo(2);
        assertThat(body.get("messages").get(0).get("role").asText()).isEqualTo("system");
        assertThat(body.get("messages").get(1).get("role").asText()).isEqualTo("user");
        assertThat(body.get("messages").get(0).get("content").asText()).isNotBlank();
        assertThat(body.get("messages").get(1).get("content").asText()).isNotBlank();
    }

    private void assertToolResultRequest(MockClientHttpRequest request) throws IOException {
        JsonNode body = objectMapper.readTree(request.getBodyAsString());
        assertThat(body.get("model").asText()).isEqualTo(MODEL);
        assertThat(body.get("messages").size()).isEqualTo(4);
        assertThat(body.get("messages").get(2).get("role").asText()).isEqualTo("assistant");
        assertThat(body.get("messages").get(3).get("role").asText()).isEqualTo("tool");
        String toolResult = body.get("messages").get(3).get("content").asText();
        assertThat(toolResult)
                .contains("FOUND", "Mock Customer", "HIGH")
                .doesNotContain("phone", "email");
    }

    private static RetryTemplate neverRetry() {
        RetryPolicy policy = RetryPolicy.builder()
                .maxRetries(0)
                .includes(TransientAiException.class, ResourceAccessException.class)
                .delay(Duration.ZERO)
                .build();
        return new RetryTemplate(policy);
    }

    private static String toolCallResponse() {
        return """
                {
                  "id":"day9-tool-call",
                  "choices":[{
                    "finish_reason":"tool_calls",
                    "index":0,
                    "message":{
                      "content":null,
                      "role":"assistant",
                      "tool_calls":[{
                        "id":"call-1",
                        "type":"function",
                        "function":{
                          "name":"get_customer_by_name",
                          "arguments":"{\\\"input\\\":{\\\"customerName\\\":\\\"Mock Customer\\\"}}"
                        }
                      }]
                    },
                    "logprobs":null
                  }],
                  "created":1,
                  "model":"deepseek-v4-flash",
                  "object":"chat.completion",
                  "usage":{"completion_tokens":5,"prompt_tokens":5,"total_tokens":10}
                }
                """;
    }

    private static String finalResponse(String answer) {
        return """
                {
                  "id":"day9-final",
                  "choices":[{
                    "finish_reason":"stop",
                    "index":0,
                    "message":{"content":"%s","role":"assistant"},
                    "logprobs":null
                  }],
                  "created":2,
                  "model":"deepseek-v4-flash",
                  "object":"chat.completion",
                  "usage":{"completion_tokens":5,"prompt_tokens":5,"total_tokens":10}
                }
                """.formatted(answer);
    }

    private record ClientHarness(DeepSeekCustomerAgentService service, MockRestServiceServer server) {
    }
}
