package sales_agent.dto;

import java.time.LocalDateTime;

public record KnowledgeDocumentResponse(
        Long id,
        String title,
        String content,
        long chunkCount,
        String indexStatus,
        long indexVersion,
        String embeddingModel,
        LocalDateTime indexedAt,
        String indexError,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
