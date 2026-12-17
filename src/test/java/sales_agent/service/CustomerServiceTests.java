package sales_agent.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.dto.CreateCustomerRequest;
import sales_agent.dto.CustomerResponse;
import sales_agent.dto.CustomerPageResponse;
import sales_agent.dto.UpdateCustomerRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CustomerServiceTests {

    @Autowired
    private CustomerService customerService;

    @Test
    void createsCustomerWithGeneratedIdAndNormalizedFields() {
        CustomerResponse customer = customerService.create(
                new CreateCustomerRequest(" 张三 ", " zhangsan@example.com ", " 13800000000 ", " high ")
        );

        assertThat(customer.id()).isPositive();
        assertThat(customer.name()).isEqualTo("张三");
        assertThat(customer.email()).isEqualTo("zhangsan@example.com");
        assertThat(customer.phone()).isEqualTo("13800000000");
        assertThat(customer.intentionLevel()).isEqualTo("HIGH");
        assertThat(customerService.findById(customer.id())).contains(customer);
    }

    @Test
    void findsAllCustomersWithSameNameIgnoringCase() {
        CustomerResponse first = customerService.create(
                new CreateCustomerRequest("Alice", "alice1@example.com", null, "MEDIUM")
        );
        CustomerResponse second = customerService.create(
                new CreateCustomerRequest("alice", "alice2@example.com", null, "low")
        );
        customerService.create(new CreateCustomerRequest("Bob", "bob@example.com", null, "HIGH"));

        List<CustomerResponse> customers = customerService.findByName(" ALICE ");

        assertThat(customers).containsExactly(first, second);
    }

    @Test
    void rejectsBlankCustomerName() {
        assertThatThrownBy(() -> customerService.create(
                new CreateCustomerRequest("  ", "empty@example.com", null, "HIGH")
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("客户姓名不能为空");
    }

    @Test
    void rejectsBlankIntentionLevel() {
        assertThatThrownBy(() -> customerService.create(
                new CreateCustomerRequest("张三", "zhangsan@example.com", null, "  ")
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("客户意向等级不能为空");
    }

    @Test
    void rejectsInvalidIntentionLevel() {
        assertThatThrownBy(() -> customerService.create(
                new CreateCustomerRequest("张三", "zhangsan@example.com", null, "VERY_HIGH")
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("客户意向等级必须为 HIGH、MEDIUM 或 LOW");
    }

    @Test
    void pagesUpdatesAndDeletesThroughDatabaseOperations() {
        CustomerResponse first = customerService.create(
                new CreateCustomerRequest("First", null, null, "HIGH"));
        CustomerResponse second = customerService.create(
                new CreateCustomerRequest("Second", null, null, "LOW"));

        CustomerPageResponse page = customerService.findPage(1, 1);
        assertThat(page.items()).containsExactly(second);
        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.totalPages()).isEqualTo(2);

        CustomerResponse updated = customerService.update(first.id(),
                        new UpdateCustomerRequest(" Updated ", " ", " 13900000000 ", " medium "))
                .orElseThrow();
        assertThat(updated.name()).isEqualTo("Updated");
        assertThat(updated.email()).isNull();
        assertThat(updated.phone()).isEqualTo("13900000000");
        assertThat(updated.intentionLevel()).isEqualTo("MEDIUM");

        assertThat(customerService.delete(first.id())).isTrue();
        assertThat(customerService.findById(first.id())).isEmpty();
        assertThat(customerService.delete(first.id())).isFalse();
    }
}
