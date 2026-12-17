package sales_agent.dto;

import java.util.List;

public record KnowledgeDocumentPageResponse(
        List<KnowledgeDocumentSummaryResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
