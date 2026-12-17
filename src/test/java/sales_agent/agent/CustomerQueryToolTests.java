package sales_agent.agent;

import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.dto.CreateCustomerRequest;
import sales_agent.dto.CreateFollowUpRequest;
import sales_agent.dto.CustomerResponse;
import sales_agent.dto.FollowUpResponse;
import sales_agent.mapper.CustomerMapper;
import sales_agent.mapper.FollowUpMapper;
import sales_agent.service.CustomerService;
import sales_agent.service.FollowUpService;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CustomerQueryToolTests {

    @Autowired
    private CustomerQueryTool customerQueryTool;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private FollowUpService followUpService;

    @Autowired
    private CustomerMapper customerMapper;

    @Autowired
    private FollowUpMapper followUpMapper;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void findsUniqueCustomerWithOnlyMinimumMaskedFields() throws Exception {
        CustomerResponse customer = createCustomer("Tool Unique", "HIGH");
        FollowUpResponse followUp = followUpService.create(
                customer.id(),
                new CreateFollowUpRequest(
                        "PHONE",
                        "Contact 13800000000 or private@example.com about the proposal",
                        null,
                        LocalDateTime.of(2030, 1, 2, 10, 0)
                )
        ).orElseThrow();

        CustomerQueryResult result = customerQueryTool.queryCustomer(new CustomerQueryInput(" Tool Unique "));

        assertThat(result.status()).isEqualTo(CustomerQueryResult.Status.FOUND);
        assertThat(result.customers()).singleElement().satisfies(item -> {
            assertThat(item.customerId()).isEqualTo(customer.id());
            assertThat(item.name()).isEqualTo("Tool Unique");
            assertThat(item.intentionLevel()).isEqualTo("HIGH");
            assertThat(item.lastFollowUpAt()).isEqualTo(followUp.createdAt());
            assertThat(item.lastFollowUpSummary())
                    .contains("[PHONE]", "[EMAIL]")
                    .doesNotContain("13800000000", "private@example.com");
        });
        String json = objectMapper.writeValueAsString(result);
        assertThat(json).doesNotContain("\"email\"", "\"phone\"");
    }

    @Test
    void returnsNotFoundWithoutInventingCustomerData() {
        CustomerQueryResult result = customerQueryTool.queryCustomer(new CustomerQueryInput("Missing Tool Customer"));

        assertThat(result.status()).isEqualTo(CustomerQueryResult.Status.NOT_FOUND);
        assertThat(result.customers()).isEmpty();
    }

    @Test
    void reportsAllDuplicateNameMatchesInStableCustomerOrder() {
        CustomerResponse first = createCustomer("Duplicate Tool", "HIGH");
        CustomerResponse second = createCustomer("duplicate tool", "LOW");

        CustomerQueryResult result = customerQueryTool.queryCustomer(new CustomerQueryInput("DUPLICATE TOOL"));

        assertThat(result.status()).isEqualTo(CustomerQueryResult.Status.AMBIGUOUS);
        assertThat(result.customers())
                .extracting(CustomerQueryCustomer::customerId)
                .containsExactly(first.id(), second.id());
    }

    @Test
    void rejectsNullBlankAndOversizedNamesWithoutQueryingData() {
        long before = customerMapper.countAll();

        assertThat(customerQueryTool.queryCustomer(null).status())
                .isEqualTo(CustomerQueryResult.Status.INVALID_ARGUMENT);
        assertThat(customerQueryTool.queryCustomer(new CustomerQueryInput("  ")).status())
                .isEqualTo(CustomerQueryResult.Status.INVALID_ARGUMENT);
        assertThat(customerQueryTool.queryCustomer(new CustomerQueryInput("客".repeat(101))).status())
                .isEqualTo(CustomerQueryResult.Status.INVALID_ARGUMENT);
        assertThat(customerMapper.countAll()).isEqualTo(before);
    }

    @Test
    void returnsNullRecentFieldsWhenCustomerHasNoFollowUps() {
        CustomerResponse customer = createCustomer("No Tool Follow Up", "MEDIUM");

        CustomerQueryCustomer result = customerQueryTool
                .queryCustomer(new CustomerQueryInput(customer.name()))
                .customers()
                .getFirst();

        assertThat(result.lastFollowUpAt()).isNull();
        assertThat(result.lastFollowUpSummary()).isNull();
    }

    @Test
    void toolDefinitionHasExplicitNameDescriptionAndCustomerNameSchema() throws Exception {
        ToolCallback[] callbacks = MethodToolCallbackProvider.builder()
                .toolObjects(customerQueryTool)
                .build()
                .getToolCallbacks();

        assertThat(callbacks).hasSize(1);
        ToolCallback callback = callbacks[0];
        assertThat(callback.getToolDefinition().name()).isEqualTo(CustomerQueryTool.TOOL_NAME);
        assertThat(callback.getToolDefinition().description())
                .contains("current customer data")
                .contains("never creates, updates, or deletes");
        var schema = objectMapper.readTree(callback.getToolDefinition().inputSchema());
        assertThat(schema.get("required").get(0).asText()).isEqualTo("input");
        var inputSchema = schema.get("properties").get("input");
        assertThat(inputSchema.get("required").get(0).asText()).isEqualTo("customerName");
        assertThat(inputSchema.get("properties").get("customerName").get("description").asText())
                .isEqualTo("Exact customer name to look up");
    }

    @Test
    void queryingToolDoesNotChangeCustomerOrFollowUpCounts() {
        CustomerResponse customer = createCustomer("Read Only Tool", "LOW");
        followUpService.create(customer.id(),
                new CreateFollowUpRequest("EMAIL", "Read-only fixture", "No change", null)).orElseThrow();
        long customersBefore = customerMapper.countAll();
        long followUpsBefore = followUpMapper.countByCustomerId(customer.id());

        CustomerQueryResult result = customerQueryTool.queryCustomer(new CustomerQueryInput(customer.name()));

        assertThat(result.status()).isEqualTo(CustomerQueryResult.Status.FOUND);
        assertThat(customerMapper.countAll()).isEqualTo(customersBefore);
        assertThat(followUpMapper.countByCustomerId(customer.id())).isEqualTo(followUpsBefore);
    }

    @Test
    void wrapsDatabaseFailureWithoutReturningPartialCustomerData() {
        CustomerService failingCustomerService = mock(CustomerService.class);
        FollowUpService unusedFollowUpService = mock(FollowUpService.class);
        RuntimeException databaseFailure = new RuntimeException("sensitive database detail");
        when(failingCustomerService.findByName("Database Failure")).thenThrow(databaseFailure);
        CustomerQueryService service = new CustomerQueryService(failingCustomerService, unusedFollowUpService);

        assertThatThrownBy(() -> service.query(new CustomerQueryInput("Database Failure")))
                .isInstanceOf(CustomerQueryUnavailableException.class)
                .hasCause(databaseFailure);
    }

    private CustomerResponse createCustomer(String name, String intentionLevel) {
        return customerService.create(new CreateCustomerRequest(name, null, null, intentionLevel));
    }
}
