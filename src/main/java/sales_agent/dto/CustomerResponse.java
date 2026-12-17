package sales_agent.dto;

public record CustomerResponse(
        Long id,
        String name,
        String email,
        String phone,
        String intentionLevel
) {
}
