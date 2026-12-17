package sales_agent.dto;

import java.util.List;

public record FollowUpPageResponse(
        List<FollowUpResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
