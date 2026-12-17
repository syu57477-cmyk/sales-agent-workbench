package sales_agent.ai;

import sales_agent.dto.CustomerAnalysisResponse;

public record AiAnalysisResult(CustomerAnalysisResponse response, AiUsage usage) {
}
