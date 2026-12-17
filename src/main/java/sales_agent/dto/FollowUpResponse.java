package sales_agent.dto;

import java.time.LocalDateTime;

public record FollowUpResponse(
        Long id,
        Long customerId,
        String channel,
        String content,
        String result,
        LocalDateTime nextFollowUpAt,
        LocalDateTime createdAt
) {
}
