package sales_agent;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import sales_agent.agent.AgentInvalidResponseException;
import sales_agent.agent.AgentServiceUnavailableException;
import sales_agent.agent.CustomerAgentService;
import sales_agent.dto.AgentChatRequest;
import sales_agent.dto.AgentChatResponse;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AgentChatApplicationTests {

    private static final String SENSITIVE_MARKER = "FAKE_DAY9_CONTROLLER_SENSITIVE_MARKER";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomerAgentService customerAgentService;

    @Test
    void exposesIndependentAgentEndpointWithSafeToolMetadata() throws Exception {
        when(customerAgentService.chat(any())).thenReturn(
                new AgentChatResponse("Safe answer", true, "get_customer_by_name"));

        mockMvc.perform(post("/api/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Find a customer\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Safe answer"))
                .andExpect(jsonPath("$.toolUsed").value(true))
                .andExpect(jsonPath("$.toolName").value("get_customer_by_name"));
    }

    @Test
    void mapsInvalidInputToBadRequestWithoutInternalDetail() throws Exception {
        when(customerAgentService.chat(new AgentChatRequest("")))
                .thenThrow(new IllegalArgumentException(SENSITIVE_MARKER));

        mockMvc.perform(post("/api/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(not(containsString(SENSITIVE_MARKER))));
    }

    @Test
    void mapsDependencyFailureToServiceUnavailableWithoutLeakingDetails() throws Exception {
        when(customerAgentService.chat(any()))
                .thenThrow(new AgentServiceUnavailableException(SENSITIVE_MARKER));

        mockMvc.perform(post("/api/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Find a customer\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(not(containsString(SENSITIVE_MARKER))));
    }

    @Test
    void mapsInvalidModelResponseToBadGatewayWithoutLeakingDetails() throws Exception {
        when(customerAgentService.chat(any()))
                .thenThrow(new AgentInvalidResponseException(SENSITIVE_MARKER));

        mockMvc.perform(post("/api/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Find a customer\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(content().string(not(containsString(SENSITIVE_MARKER))));
    }
}
