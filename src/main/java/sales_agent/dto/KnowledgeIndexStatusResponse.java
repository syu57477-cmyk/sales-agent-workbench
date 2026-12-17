package sales_agent.dto;

import java.time.LocalDateTime;

public record KnowledgeIndexStatusResponse(
        Long documentId,
        String indexStatus,
        long indexVersion,
        String embeddingModel,
        LocalDateTime indexedAt,
        String indexError
) {
}
