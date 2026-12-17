package sales_agent.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.dto.CreateKnowledgeDocumentRequest;
import sales_agent.dto.UpdateKnowledgeDocumentRequest;
import sales_agent.entity.KnowledgeChunkEntity;
import sales_agent.entity.KnowledgeDocumentEntity;
import sales_agent.mapper.KnowledgeChunkMapper;
import sales_agent.mapper.KnowledgeDocumentMapper;
import sales_agent.rag.KnowledgeIndexStatus;
import sales_agent.rag.KnowledgeRagProperties;

import java.util.List;
import java.util.Optional;

@Service
public class KnowledgeDocumentPersistenceService {

    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeTextChunker chunker;
    private final KnowledgeRagProperties properties;

    public KnowledgeDocumentPersistenceService(
            KnowledgeDocumentMapper documentMapper,
            KnowledgeChunkMapper chunkMapper,
            KnowledgeTextChunker chunker,
            KnowledgeRagProperties properties
    ) {
        this.documentMapper = documentMapper;
        this.chunkMapper = chunkMapper;
        this.chunker = chunker;
        this.properties = properties;
    }

    @Transactional
    public Long create(CreateKnowledgeDocumentRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("document must not be null");
        }
        String title = normalizeTitle(request.title());
        KnowledgeTextChunker.ChunkedText chunkedText = chunker.chunk(request.content());
        KnowledgeDocumentEntity document = new KnowledgeDocumentEntity();
        document.setTitle(title);
        document.setContent(chunkedText.content());
        document.setIndexStatus(KnowledgeIndexStatus.PENDING.name());
        document.setIndexVersion(1);
        document.setEmbeddingModel(properties.getEmbeddingModel());
        documentMapper.insert(document);
        insertChunks(document.getId(), chunkedText.chunks());
        return document.getId();
    }

    @Transactional
    public Optional<Long> update(Long id, UpdateKnowledgeDocumentRequest request) {
        Optional<KnowledgeDocumentEntity> existing = documentMapper.findById(id);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        if (request == null) {
            throw new IllegalArgumentException("document must not be null");
        }
        String title = normalizeTitle(request.title());
        KnowledgeTextChunker.ChunkedText chunkedText = chunker.chunk(request.content());
        KnowledgeDocumentEntity document = new KnowledgeDocumentEntity();
        document.setId(id);
        document.setTitle(title);
        document.setContent(chunkedText.content());
        document.setIndexStatus(KnowledgeIndexStatus.PENDING.name());
        document.setIndexVersion(existing.get().getIndexVersion() + 1);
        document.setEmbeddingModel(properties.getEmbeddingModel());
        documentMapper.update(document);
        chunkMapper.deleteByDocumentId(id);
        insertChunks(id, chunkedText.chunks());
        return Optional.of(id);
    }

    @Transactional
    public boolean delete(Long id) {
        return documentMapper.deleteById(id) > 0;
    }

    private void insertChunks(Long documentId, List<KnowledgeTextChunker.TextChunk> chunks) {
        for (KnowledgeTextChunker.TextChunk textChunk : chunks) {
            KnowledgeChunkEntity chunk = new KnowledgeChunkEntity();
            chunk.setDocumentId(documentId);
            chunk.setChunkIndex(textChunk.chunkIndex());
            chunk.setContent(textChunk.content());
            chunkMapper.insert(chunk);
        }
    }

    private String normalizeTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("title must not be blank");
        }
        String normalized = title.strip();
        if (normalized.codePointCount(0, normalized.length()) > 255) {
            throw new IllegalArgumentException("title must not exceed 255 Unicode characters");
        }
        return normalized;
    }
}
