package sales_agent.dto;

import java.util.List;

public record KnowledgeSearchResponse(String query, List<KnowledgeSearchItemResponse> items) {
}
