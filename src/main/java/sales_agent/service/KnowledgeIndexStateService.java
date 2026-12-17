package sales_agent.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.mapper.KnowledgeDocumentMapper;

@Service
public class KnowledgeIndexStateService {

    private final KnowledgeDocumentMapper documentMapper;

    public KnowledgeIndexStateService(KnowledgeDocumentMapper documentMapper) {
        this.documentMapper = documentMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markPending(Long documentId, String embeddingModel) {
        return documentMapper.markPending(documentId, embeddingModel) > 0;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markReady(Long documentId, long indexVersion, String embeddingModel) {
        documentMapper.markReady(documentId, indexVersion, embeddingModel);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(Long documentId, long indexVersion, String embeddingModel, String indexError) {
        documentMapper.markFailed(documentId, indexVersion, embeddingModel, indexError);
    }
}
