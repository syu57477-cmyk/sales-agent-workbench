package sales_agent.agent;

import java.time.LocalDateTime;

public record CustomerQueryCustomer(
        Long customerId,
        String name,
        String intentionLevel,
        LocalDateTime lastFollowUpAt,
        String lastFollowUpSummary
) {
}
