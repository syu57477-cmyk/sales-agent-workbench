package sales_agent.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import sales_agent.rag.ExternalServiceUnavailableException;

@Component
@ConditionalOnProperty(name = "knowledge.rag.enabled", havingValue = "false")
public class DisabledKnowledgeIndexCoordinator implements KnowledgeIndexCoordinator {

    @Override
    public void indexAfterWrite(Long documentId) {
    }

    @Override
    public void reindex(Long documentId) {
        throw new ExternalServiceUnavailableException("Knowledge indexing is disabled");
    }

    @Override
    public void deleteAfterCommit(Long documentId) {
    }
}
