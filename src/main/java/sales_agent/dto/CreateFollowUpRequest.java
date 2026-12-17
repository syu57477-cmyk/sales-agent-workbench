package sales_agent.dto;

import java.time.LocalDateTime;

public record CreateFollowUpRequest(
        String channel,
        String content,
        String result,
        LocalDateTime nextFollowUpAt
) {
}
