package sales_agent.ai;

import java.time.LocalDateTime;

public record FollowUpAnalysisData(
        String channel,
        String content,
        String result,
        LocalDateTime nextFollowUpAt,
        LocalDateTime createdAt
) {
}
