package sales_agent.dto;

import java.time.LocalDateTime;

public record CreateFollowUpTaskRequest(
        String title, String assignee, LocalDateTime dueAt, Long sourceFollowUpId, String requestId
) {
}
