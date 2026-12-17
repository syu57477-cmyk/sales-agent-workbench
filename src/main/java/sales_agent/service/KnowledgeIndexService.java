package sales_agent.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import sales_agent.entity.KnowledgeChunkEntity;
import sales_agent.entity.KnowledgeDocumentEntity;
import sales_agent.mapper.KnowledgeChunkMapper;
import sales_agent.mapper.KnowledgeDocumentMapper;
import sales_agent.rag.ExternalServiceUnavailableException;
import sales_agent.rag.KnowledgeEmbeddingService;
import sales_agent.rag.KnowledgeVectorIndex;
import sales_agent.rag.KnowledgeVectorPoint;

import java.util.ArrayList;
import java.util.List;

@Service
@ConditionalOnProperty(name = "knowledge.rag.enabled", havingValue = "true", matchIfMissing = true)
public class KnowledgeIndexService {

    private static final Logger LOGGER = LoggerFactory.getLogger(KnowledgeIndexService.class);

    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeEmbeddingService embeddingService;
    private final KnowledgeVectorIndex vectorIndex;
    private final KnowledgeIndexStateService stateService;

    public KnowledgeIndexService(
            KnowledgeDocumentMapper documentMapper,
            KnowledgeChunkMapper chunkMapper,
            KnowledgeEmbeddingService embeddingService,
            KnowledgeVectorIndex vectorIndex,
            KnowledgeIndexStateService stateService
    ) {
        this.documentMapper = documentMapper;
        this.chunkMapper = chunkMapper;
        this.embeddingService = embeddingService;
        this.vectorIndex = vectorIndex;
        this.stateService = stateService;
    }

    public void prepareAndIndex(Long documentId) {
        if (!stateService.markPending(documentId, embeddingService.modelName())) {
            return;
        }
        index(documentId, true);
    }

    public void index(Long documentId, boolean failFast) {
        KnowledgeDocumentEntity document = documentMapper.findById(documentId).orElse(null);
        if (document == null) {
            return;
        }
        List<KnowledgeChunkEntity> chunks = chunkMapper.findByDocumentId(documentId);
        try {
            List<float[]> vectors = embeddingService.embedDocuments(
                    chunks.stream().map(KnowledgeChunkEntity::getContent).toList());
            List<KnowledgeVectorPoint> points = new ArrayList<>(chunks.size());
            for (int index = 0; index < chunks.size(); index++) {
                KnowledgeChunkEntity chunk = chunks.get(index);
                points.add(new KnowledgeVectorPoint(documentId, chunk.getId(), chunk.getChunkIndex(),
                        document.getIndexVersion(), embeddingService.modelName(), vectors.get(index)));
            }
            vectorIndex.replaceDocument(documentId, points);
            stateService.markReady(documentId, document.getIndexVersion(), embeddingService.modelName());
        } catch (ExternalServiceUnavailableException exception) {
            stateService.markFailed(documentId, document.getIndexVersion(), embeddingService.modelName(),
                    safeError(exception));
            LOGGER.warn("Knowledge indexing failed: documentId={}, indexVersion={}, errorType={}",
                    documentId, document.getIndexVersion(), exception.getClass().getSimpleName());
            if (failFast) {
                throw exception;
            }
        }
    }

    public void deleteVectorsBestEffort(Long documentId) {
        try {
            vectorIndex.deleteDocument(documentId);
        } catch (ExternalServiceUnavailableException exception) {
            LOGGER.warn("Knowledge vector cleanup failed: documentId={}, errorType={}",
                    documentId, exception.getClass().getSimpleName());
        }
    }

    private String safeError(RuntimeException exception) {
        return exception.getClass().getSimpleName() + ": external dependency failure";
    }
}
