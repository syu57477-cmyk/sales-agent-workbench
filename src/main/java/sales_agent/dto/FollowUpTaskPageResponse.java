package sales_agent.dto;

import java.util.List;

public record FollowUpTaskPageResponse(List<FollowUpTaskResponse> items, int page, int totalPages) {
}
