package sales_agent.dto;

public record UpdateCustomerRequest(
        String name,
        String email,
        String phone,
        String intentionLevel
) {
}
