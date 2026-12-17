package sales_agent.dto;

import java.util.List;

public record CustomerAnalysisResponse(
        String customerSummary,
        String intentionAssessment,
        String recommendedAction,
        String suggestedMessage,
        List<String> riskFlags
) {
}
