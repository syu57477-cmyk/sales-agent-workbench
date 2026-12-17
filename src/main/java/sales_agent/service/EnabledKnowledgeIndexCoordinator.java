package sales_agent.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "knowledge.rag.enabled", havingValue = "true", matchIfMissing = true)
public class EnabledKnowledgeIndexCoordinator implements KnowledgeIndexCoordinator {

    private final KnowledgeIndexService indexService;

    public EnabledKnowledgeIndexCoordinator(KnowledgeIndexService indexService) {
        this.indexService = indexService;
    }

    @Override
    public void indexAfterWrite(Long documentId) {
        indexService.index(documentId, false);
    }

    @Override
    public void reindex(Long documentId) {
        indexService.prepareAndIndex(documentId);
    }

    @Override
    public void deleteAfterCommit(Long documentId) {
        indexService.deleteVectorsBestEffort(documentId);
    }
}
