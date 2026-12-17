package sales_agent.dto;

import java.util.List;

public record KnowledgeSemanticSearchResponse(
        String query,
        List<KnowledgeSemanticSearchItemResponse> items
) {
}
