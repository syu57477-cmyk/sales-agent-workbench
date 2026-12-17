package sales_agent.dto;

import java.util.List;

public record KnowledgeAskResponse(String answer, List<KnowledgeSourceResponse> sources) {
}
