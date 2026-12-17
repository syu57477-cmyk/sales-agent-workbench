package sales_agent.rag;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "knowledge.rag.enabled", havingValue = "false")
public class DisabledKnowledgeVectorIndex implements KnowledgeVectorIndex {

    @Override
    public void initialize() {
    }

    @Override
    public void replaceDocument(Long documentId, List<KnowledgeVectorPoint> points) {
        throw unavailable();
    }

    @Override
    public void deleteDocument(Long documentId) {
        throw unavailable();
    }

    @Override
    public List<VectorSearchHit> search(float[] queryVector, int limit, double minimumScore) {
        throw unavailable();
    }

    private ExternalServiceUnavailableException unavailable() {
        return new ExternalServiceUnavailableException("Knowledge vector index is disabled");
    }
}
