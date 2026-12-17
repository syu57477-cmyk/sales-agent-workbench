package sales_agent.rag;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "none")
public class DisabledRagAnswerGenerator implements RagAnswerGenerator {

    @Override
    public String generate(String question, String knowledgeContext, int sourceCount) {
        throw new ExternalServiceUnavailableException(ExternalServiceUnavailableException.Stage.DISABLED, "RAG answer generation is disabled", null);
    }
}
