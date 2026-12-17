package sales_agent.ai;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "none")
public class DisabledAiAnalysisClient implements AiAnalysisClient {

    @Override
    public AiAnalysisResult analyze(CustomerAnalysisData data) {
        throw new AiServiceUnavailableException("AI model is disabled");
    }
}
