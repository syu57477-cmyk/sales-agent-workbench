package sales_agent.entity;

import java.time.LocalDateTime;

public record FollowUpTask(
        Long id,
        Long customerId,
        String title,
        String assignee,
        LocalDateTime dueAt,
        Long sourceFollowUpId,
        String requestId,
        LocalDateTime createdAt,
        LocalDateTime completedAt,
        Long completionFollowUpId
) {
}
