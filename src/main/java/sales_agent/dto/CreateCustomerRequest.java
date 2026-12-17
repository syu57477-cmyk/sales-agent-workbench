package sales_agent.dto;

public record CreateCustomerRequest(
        String name,
        String email,
        String phone,
        String intentionLevel
) {
}
