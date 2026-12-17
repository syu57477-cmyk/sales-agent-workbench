package sales_agent.ai;

import java.util.List;

public record CustomerAnalysisData(
        Long customerId,
        String intentionLevel,
        List<FollowUpAnalysisData> followUps
) {
}
