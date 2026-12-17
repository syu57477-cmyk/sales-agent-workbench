package sales_agent.dto;

import java.util.List;

public record AgentChatResponse(
        String answer,
        boolean toolUsed,
        String toolName,
        List<CustomerReference> customers
) {
    public AgentChatResponse {
        customers = List.copyOf(customers);
    }

    public AgentChatResponse(String answer, boolean toolUsed, String toolName) {
        this(answer, toolUsed, toolName, List.of());
    }

    public record CustomerReference(Long id, String name) {
    }
}
