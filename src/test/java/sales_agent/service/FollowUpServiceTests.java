package sales_agent.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.dto.CreateCustomerRequest;
import sales_agent.dto.CreateFollowUpRequest;
import sales_agent.dto.CustomerResponse;
import sales_agent.dto.FollowUpPageResponse;
import sales_agent.dto.FollowUpResponse;
import sales_agent.mapper.FollowUpMapper;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class FollowUpServiceTests {

    @Autowired
    private FollowUpService followUpService;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private FollowUpMapper followUpMapper;

    @Test
    void createsAndReadsFollowUpThroughMyBatis() {
        CustomerResponse customer = createCustomer("Service Follow Up");
        LocalDateTime nextAt = LocalDateTime.of(2030, 8, 20, 10, 0);

        FollowUpResponse response = followUpService.create(customer.id(),
                        new CreateFollowUpRequest(" email ", "  Sent proposal  ", " Delivered ", nextAt))
                .orElseThrow();

        assertThat(response.id()).isPositive();
        assertThat(response.customerId()).isEqualTo(customer.id());
        assertThat(response.channel()).isEqualTo("EMAIL");
        assertThat(response.content()).isEqualTo("Sent proposal");
        assertThat(response.result()).isEqualTo("Delivered");
        assertThat(response.nextFollowUpAt()).isEqualTo(nextAt);
        assertThat(response.createdAt()).isNotNull();
    }

    @Test
    void validatesFieldsInService() {
        CustomerResponse customer = createCustomer("Service Validation");
        assertThatThrownBy(() -> followUpService.create(customer.id(),
                new CreateFollowUpRequest("SMS", "Content", null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> followUpService.create(customer.id(),
                new CreateFollowUpRequest("PHONE", "x".repeat(2001), null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> followUpService.create(customer.id(),
                new CreateFollowUpRequest("PHONE", "Content", "x".repeat(1001), null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void pagesInStableNewestFirstOrder() {
        CustomerResponse customer = createCustomer("Service Paging");
        FollowUpResponse first = createFollowUp(customer.id(), "First");
        FollowUpResponse second = createFollowUp(customer.id(), "Second");
        FollowUpResponse third = createFollowUp(customer.id(), "Third");

        FollowUpPageResponse firstPage = followUpService.findPageByCustomerId(customer.id(), 0, 2).orElseThrow();
        FollowUpPageResponse secondPage = followUpService.findPageByCustomerId(customer.id(), 1, 2).orElseThrow();

        assertThat(firstPage.items()).containsExactly(third, second);
        assertThat(firstPage.totalElements()).isEqualTo(3);
        assertThat(firstPage.totalPages()).isEqualTo(2);
        assertThat(secondPage.items()).containsExactly(first);
    }

    @Test
    void returnsEmptyForMissingCustomer() {
        assertThat(followUpService.create(Long.MAX_VALUE,
                new CreateFollowUpRequest("PHONE", "Call", null, null))).isEmpty();
        assertThat(followUpService.findPageByCustomerId(Long.MAX_VALUE, 0, 20)).isEmpty();
    }

    @Test
    void deletingCustomerCascadesToFollowUps() {
        CustomerResponse customer = createCustomer("Cascade Customer");
        createFollowUp(customer.id(), "Before delete");
        assertThat(followUpMapper.countByCustomerId(customer.id())).isEqualTo(1);

        assertThat(customerService.delete(customer.id())).isTrue();

        assertThat(followUpMapper.countByCustomerId(customer.id())).isZero();
    }

    private CustomerResponse createCustomer(String name) {
        return customerService.create(new CreateCustomerRequest(name, null, null, "HIGH"));
    }

    private FollowUpResponse createFollowUp(Long customerId, String content) {
        return followUpService.create(customerId,
                new CreateFollowUpRequest("PHONE", content, null, null)).orElseThrow();
    }
}
