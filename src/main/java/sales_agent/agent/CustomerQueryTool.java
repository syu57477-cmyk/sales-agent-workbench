package sales_agent.agent;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

@Component
public class CustomerQueryTool {

    public static final String TOOL_NAME = "get_customer_by_name";
    public static final String TOOL_DESCRIPTION = """
            Read current customer records by exact name. Returns only customer ID, name, intention level,
            latest follow-up time, and a short masked follow-up summary. Use this tool for questions about
            current customer data. It never creates, updates, or deletes data.
            """;

    private final CustomerQueryService customerQueryService;

    public CustomerQueryTool(CustomerQueryService customerQueryService) {
        this.customerQueryService = customerQueryService;
    }

    @Tool(name = TOOL_NAME, description = TOOL_DESCRIPTION)
    public CustomerQueryResult queryCustomer(CustomerQueryInput input) {
        return customerQueryService.query(input);
    }
}
