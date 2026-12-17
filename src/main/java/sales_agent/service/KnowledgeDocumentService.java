package sales_agent.service;

import org.springframework.stereotype.Service;
import sales_agent.dto.CreateKnowledgeDocumentRequest;
import sales_agent.dto.KnowledgeDocumentPageResponse;
import sales_agent.dto.KnowledgeDocumentResponse;
import sales_agent.dto.KnowledgeDocumentSummaryResponse;
import sales_agent.dto.UpdateKnowledgeDocumentRequest;
import sales_agent.entity.KnowledgeDocumentEntity;
import sales_agent.mapper.KnowledgeDocumentMapper;
import sales_agent.dto.KnowledgeIndexStatusResponse;

import java.util.List;
import java.util.Optional;

@Service
public class KnowledgeDocumentService {

    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeDocumentPersistenceService persistenceService;
    private final KnowledgeIndexCoordinator indexCoordinator;

    public KnowledgeDocumentService(
            KnowledgeDocumentMapper documentMapper,
            KnowledgeDocumentPersistenceService persistenceService,
            KnowledgeIndexCoordinator indexCoordinator
    ) {
        this.documentMapper = documentMapper;
        this.persistenceService = persistenceService;
        this.indexCoordinator = indexCoordinator;
    }

    public KnowledgeDocumentResponse create(CreateKnowledgeDocumentRequest request) {
        Long id = persistenceService.create(request);
        indexCoordinator.indexAfterWrite(id);
        return findById(id).orElseThrow();
    }

    public Optional<KnowledgeDocumentResponse> findById(Long id) {
        return documentMapper.findById(id).map(this::toResponse);
    }

    public KnowledgeDocumentPageResponse findPage(int page, int size) {
        validatePage(page, size);
        long totalElements = documentMapper.countAll();
        List<KnowledgeDocumentSummaryResponse> items = documentMapper.findPage((long) page * size, size).stream()
                .map(this::toSummary)
                .toList();
        int totalPages = totalElements == 0 ? 0 : (int) ((totalElements + size - 1) / size);
        return new KnowledgeDocumentPageResponse(items, page, size, totalElements, totalPages);
    }

    public Optional<KnowledgeDocumentResponse> update(Long id, UpdateKnowledgeDocumentRequest request) {
        Optional<Long> updatedId = persistenceService.update(id, request);
        if (updatedId.isEmpty()) {
            return Optional.empty();
        }
        indexCoordinator.indexAfterWrite(id);
        return findById(id);
    }

    public boolean delete(Long id) {
        boolean deleted = persistenceService.delete(id);
        if (deleted) {
            indexCoordinator.deleteAfterCommit(id);
        }
        return deleted;
    }

    public Optional<KnowledgeIndexStatusResponse> reindex(Long id) {
        if (documentMapper.findById(id).isEmpty()) {
            return Optional.empty();
        }
        indexCoordinator.reindex(id);
        return documentMapper.findById(id).map(this::toIndexStatus);
    }

    private void validatePage(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page must be greater than or equal to 0");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("size must be between 1 and 100");
        }
    }

    private KnowledgeDocumentResponse toResponse(KnowledgeDocumentEntity document) {
        return new KnowledgeDocumentResponse(document.getId(), document.getTitle(), document.getContent(),
                document.getChunkCount(), document.getIndexStatus(), document.getIndexVersion(),
                document.getEmbeddingModel(), document.getIndexedAt(), document.getIndexError(),
                document.getCreatedAt(), document.getUpdatedAt());
    }

    private KnowledgeDocumentSummaryResponse toSummary(KnowledgeDocumentEntity document) {
        return new KnowledgeDocumentSummaryResponse(document.getId(), document.getTitle(),
                document.getChunkCount(), document.getIndexStatus(), document.getIndexVersion(),
                document.getEmbeddingModel(), document.getIndexedAt(),
                document.getCreatedAt(), document.getUpdatedAt());
    }

    private KnowledgeIndexStatusResponse toIndexStatus(KnowledgeDocumentEntity document) {
        return new KnowledgeIndexStatusResponse(document.getId(), document.getIndexStatus(),
                document.getIndexVersion(), document.getEmbeddingModel(), document.getIndexedAt(),
                document.getIndexError());
    }
}
