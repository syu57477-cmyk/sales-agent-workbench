package sales_agent.dto;

import java.time.LocalDateTime;

public record FollowUpTaskDraft(
        String title, Long sourceFollowUpId, String sourceSummary, LocalDateTime suggestedDueAt
) {
}
