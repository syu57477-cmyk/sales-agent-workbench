package sales_agent.service;

import org.junit.jupiter.api.Test;
import sales_agent.ai.AiAnalysisClient;
import sales_agent.ai.AiAnalysisResult;
import sales_agent.ai.AiUsage;
import sales_agent.ai.CustomerAnalysisData;
import sales_agent.dto.CustomerAnalysisResponse;
import sales_agent.entity.CustomerEntity;
import sales_agent.entity.FollowUpEntity;
import sales_agent.mapper.CustomerMapper;
import sales_agent.mapper.FollowUpMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CustomerAnalysisServiceTests {

    private final CustomerMapper customerMapper = mock(CustomerMapper.class);
    private final FollowUpMapper followUpMapper = mock(FollowUpMapper.class);
    private final CapturingAiAnalysisClient aiClient = new CapturingAiAnalysisClient();
    private final CustomerAnalysisService service =
            new CustomerAnalysisService(customerMapper, followUpMapper, aiClient);

    @Test
    void analyzesCustomerWithFollowUpsInExistingOrderAndWithoutPrivateContactFields() {
        CustomerEntity customer = customer(7L, "HIGH");
        customer.setName("Private Name");
        customer.setEmail("private@example.com");
        customer.setPhone("13800000000");
        when(customerMapper.findById(7L)).thenReturn(Optional.of(customer));
        when(followUpMapper.findPageByCustomerId(7L, 0, 20)).thenReturn(List.of(
                followUp(2L, "Newest", LocalDateTime.of(2030, 1, 2, 10, 0)),
                followUp(1L, "Older", LocalDateTime.of(2030, 1, 1, 10, 0))
        ));

        CustomerAnalysisResponse response = service.analyze(7L).orElseThrow();

        assertThat(response.intentionAssessment()).isEqualTo("HIGH");
        assertThat(aiClient.lastData.customerId()).isEqualTo(7L);
        assertThat(aiClient.lastData.intentionLevel()).isEqualTo("HIGH");
        assertThat(aiClient.lastData.followUps()).extracting(item -> item.content())
                .containsExactly("Newest", "Older");
        assertThat(aiClient.lastData.toString())
                .doesNotContain("Private Name", "private@example.com", "13800000000");
        verify(followUpMapper).findPageByCustomerId(7L, 0, 20);
    }

    @Test
    void passesAtMostTwentyFollowUpsToAiLayer() {
        when(customerMapper.findById(8L)).thenReturn(Optional.of(customer(8L, "MEDIUM")));
        List<FollowUpEntity> twenty = new ArrayList<>();
        for (long id = 20; id >= 1; id--) {
            twenty.add(followUp(id, "Follow-up " + id, LocalDateTime.of(2030, 1, 1, 0, 0)));
        }
        when(followUpMapper.findPageByCustomerId(8L, 0, 20)).thenReturn(twenty);

        service.analyze(8L).orElseThrow();

        assertThat(aiClient.lastData.followUps()).hasSize(20);
        assertThat(aiClient.lastData.followUps().getFirst().content()).isEqualTo("Follow-up 20");
        assertThat(aiClient.lastData.followUps().getLast().content()).isEqualTo("Follow-up 1");
    }

    @Test
    void analyzesCustomerWithoutFollowUps() {
        when(customerMapper.findById(9L)).thenReturn(Optional.of(customer(9L, "LOW")));
        when(followUpMapper.findPageByCustomerId(9L, 0, 20)).thenReturn(List.of());

        CustomerAnalysisResponse response = service.analyze(9L).orElseThrow();

        assertThat(response.intentionAssessment()).isEqualTo("LOW");
        assertThat(aiClient.lastData.followUps()).isEmpty();
    }

    @Test
    void returnsEmptyWithoutCallingAiWhenCustomerDoesNotExist() {
        when(customerMapper.findById(99L)).thenReturn(Optional.empty());

        assertThat(service.analyze(99L)).isEmpty();

        verifyNoInteractions(followUpMapper);
        assertThat(aiClient.lastData).isNull();
    }

    private CustomerEntity customer(Long id, String intentionLevel) {
        CustomerEntity entity = new CustomerEntity();
        entity.setId(id);
        entity.setIntentionLevel(intentionLevel);
        return entity;
    }

    private FollowUpEntity followUp(Long id, String content, LocalDateTime createdAt) {
        FollowUpEntity entity = new FollowUpEntity();
        entity.setId(id);
        entity.setChannel("PHONE");
        entity.setContent(content);
        entity.setResult("Result");
        entity.setNextFollowUpAt(createdAt.plusDays(1));
        entity.setCreatedAt(createdAt);
        return entity;
    }

    private static class CapturingAiAnalysisClient implements AiAnalysisClient {

        private CustomerAnalysisData lastData;

        @Override
        public AiAnalysisResult analyze(CustomerAnalysisData data) {
            lastData = data;
            CustomerAnalysisResponse response = new CustomerAnalysisResponse(
                    "Summary",
                    data.intentionLevel(),
                    "Action",
                    "Message",
                    List.of()
            );
            return new AiAnalysisResult(response, AiUsage.unknown());
        }
    }
}
