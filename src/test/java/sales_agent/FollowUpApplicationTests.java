package sales_agent;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class FollowUpApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void createsFollowUpAndNormalizesFields() throws Exception {
        long customerId = createCustomer("Follow Up Customer");

        mockMvc.perform(post("/api/customers/{customerId}/follow-ups", customerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channel":" wechat ",
                                  "content":"  Interested in enterprise pricing  ",
                                  "result":"   ",
                                  "nextFollowUpAt":"2030-08-20T10:00:00"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.customerId").value(customerId))
                .andExpect(jsonPath("$.channel").value("WECHAT"))
                .andExpect(jsonPath("$.content").value("Interested in enterprise pricing"))
                .andExpect(jsonPath("$.result").doesNotExist())
                .andExpect(jsonPath("$.nextFollowUpAt").value("2030-08-20T10:00:00"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
    }

    @Test
    void returnsNotFoundWhenCreatingForMissingCustomer() throws Exception {
        mockMvc.perform(post("/api/customers/{customerId}/follow-ups", Long.MAX_VALUE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validFollowUpJson("PHONE", "Call")))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsBlankAndInvalidChannel() throws Exception {
        long customerId = createCustomer("Channel Validation");
        mockMvc.perform(post("/api/customers/{customerId}/follow-ups", customerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validFollowUpJson(" ", "Call")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/customers/{customerId}/follow-ups", customerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validFollowUpJson("SMS", "Message")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsBlankAndOversizedContent() throws Exception {
        long customerId = createCustomer("Content Validation");
        mockMvc.perform(post("/api/customers/{customerId}/follow-ups", customerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validFollowUpJson("PHONE", " ")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/customers/{customerId}/follow-ups", customerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validFollowUpJson("PHONE", "x".repeat(2001))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsOversizedResult() throws Exception {
        long customerId = createCustomer("Result Validation");
        String body = """
                {"channel":"EMAIL","content":"Sent proposal","result":"%s","nextFollowUpAt":null}
                """.formatted("x".repeat(1001));
        mockMvc.perform(post("/api/customers/{customerId}/follow-ups", customerId)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsHistoryNewestFirstWithSecondPageAndMetadata() throws Exception {
        long customerId = createCustomer("Paged History");
        long firstId = createFollowUp(customerId, "PHONE", "First");
        long secondId = createFollowUp(customerId, "EMAIL", "Second");
        long thirdId = createFollowUp(customerId, "MEETING", "Third");

        mockMvc.perform(get("/api/customers/{customerId}/follow-ups", customerId)
                        .param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(thirdId))
                .andExpect(jsonPath("$.items[1].id").value(secondId))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(get("/api/customers/{customerId}/follow-ups", customerId)
                        .param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(firstId));
    }

    @Test
    void rejectsInvalidFollowUpPagination() throws Exception {
        long customerId = createCustomer("Pagination Validation");
        mockMvc.perform(get("/api/customers/{customerId}/follow-ups", customerId).param("page", "-1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/customers/{customerId}/follow-ups", customerId).param("size", "0"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/customers/{customerId}/follow-ups", customerId).param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsNotFoundWhenQueryingMissingCustomerHistory() throws Exception {
        mockMvc.perform(get("/api/customers/{customerId}/follow-ups", Long.MAX_VALUE))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsEmptyPageForCustomerWithoutFollowUps() throws Exception {
        long customerId = createCustomer("No History");
        mockMvc.perform(get("/api/customers/{customerId}/follow-ups", customerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    private long createCustomer(String name) throws Exception {
        String response = mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"%s","email":null,"phone":null,"intentionLevel":"HIGH"}
                                """.formatted(name)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private long createFollowUp(long customerId, String channel, String content) throws Exception {
        String response = mockMvc.perform(post("/api/customers/{customerId}/follow-ups", customerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validFollowUpJson(channel, content)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private String validFollowUpJson(String channel, String content) {
        return """
                {"channel":"%s","content":"%s","result":null,"nextFollowUpAt":null}
                """.formatted(channel, content);
    }
}
