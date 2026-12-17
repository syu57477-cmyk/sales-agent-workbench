package sales_agent.dto;

import java.time.LocalDateTime;

public record FollowUpTaskResponse(
        Long id, Long customerId, String title, String assignee, LocalDateTime dueAt,
        Long sourceFollowUpId, LocalDateTime createdAt, LocalDateTime completedAt, Long completionFollowUpId
) {
}
