package sales_agent.service;

public interface KnowledgeIndexCoordinator {

    void indexAfterWrite(Long documentId);

    void reindex(Long documentId);

    void deleteAfterCommit(Long documentId);
}
