package sales_agent;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.ai.AiAnalysisClient;
import sales_agent.ai.AiAnalysisResult;
import sales_agent.ai.AiInvalidResponseException;
import sales_agent.ai.AiServiceUnavailableException;
import sales_agent.ai.AiUsage;
import sales_agent.dto.CustomerAnalysisResponse;

import java.net.SocketTimeoutException;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CustomerAnalysisApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AiAnalysisClient aiAnalysisClient;

    @Test
    void returnsStructuredAnalysisJson() throws Exception {
        long customerId = createCustomer("AI Customer");
        when(aiAnalysisClient.analyze(any())).thenReturn(result("HIGH", List.of("Price sensitive")));

        mockMvc.perform(post("/api/customers/{customerId}/ai-analysis", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerSummary").value("Summary"))
                .andExpect(jsonPath("$.intentionAssessment").value("HIGH"))
                .andExpect(jsonPath("$.recommendedAction").value("Action"))
                .andExpect(jsonPath("$.suggestedMessage").value("Message"))
                .andExpect(jsonPath("$.riskFlags[0]").value("Price sensitive"));
    }

    @Test
    void analyzesCustomerWithoutFollowUpsAndAllowsEmptyRiskFlags() throws Exception {
        long customerId = createCustomer("No Follow Ups");
        when(aiAnalysisClient.analyze(any())).thenReturn(result("MEDIUM", List.of()));

        mockMvc.perform(post("/api/customers/{customerId}/ai-analysis", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intentionAssessment").value("MEDIUM"))
                .andExpect(jsonPath("$.riskFlags.length()").value(0));
    }

    @Test
    void returnsNotFoundForMissingCustomer() throws Exception {
        mockMvc.perform(post("/api/customers/{customerId}/ai-analysis", Long.MAX_VALUE))
                .andExpect(status().isNotFound());
    }

    @Test
    void mapsAiServiceFailureToServiceUnavailable() throws Exception {
        long customerId = createCustomer("Unavailable AI");
        when(aiAnalysisClient.analyze(any()))
                .thenThrow(new AiServiceUnavailableException("upstream detail"));

        mockMvc.perform(post("/api/customers/{customerId}/ai-analysis", customerId))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().string(not(containsString("upstream detail"))));
    }

    @Test
    void mapsAiTimeoutToServiceUnavailable() throws Exception {
        long customerId = createCustomer("Timeout AI");
        when(aiAnalysisClient.analyze(any())).thenThrow(
                new AiServiceUnavailableException("timeout detail", new SocketTimeoutException())
        );

        mockMvc.perform(post("/api/customers/{customerId}/ai-analysis", customerId))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void mapsInvalidModelResponseToBadGatewayWithoutLeakingDetails() throws Exception {
        long customerId = createCustomer("Invalid AI");
        when(aiAnalysisClient.analyze(any()))
                .thenThrow(new AiInvalidResponseException("raw model response"));

        mockMvc.perform(post("/api/customers/{customerId}/ai-analysis", customerId))
                .andExpect(status().isBadGateway())
                .andExpect(content().string(not(containsString("raw model response"))));
    }

    private long createCustomer(String name) throws Exception {
        String location = mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","email":null,"phone":null,"intentionLevel":"HIGH"}
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) com.jayway.jsonpath.JsonPath.read(location, "$.id")).longValue();
    }

    private AiAnalysisResult result(String level, List<String> flags) {
        return new AiAnalysisResult(
                new CustomerAnalysisResponse("Summary", level, "Action", "Message", flags),
                new AiUsage(10, 20, 30)
        );
    }
}
