package sales_agent.rag;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "knowledge.rag.enabled", havingValue = "false")
public class DisabledRawEmbeddingClient implements RawEmbeddingClient {

    @Override
    public List<float[]> embed(List<String> texts) {
        throw new ExternalServiceUnavailableException(ExternalServiceUnavailableException.Stage.DISABLED, "Knowledge embedding is disabled", null);
    }
}
