package sales_agent.dto;

import java.time.LocalDateTime;

public record KnowledgeDocumentSummaryResponse(
        Long id,
        String title,
        long chunkCount,
        String indexStatus,
        long indexVersion,
        String embeddingModel,
        LocalDateTime indexedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
