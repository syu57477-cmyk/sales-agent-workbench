package sales_agent.dto;

public record KnowledgeSemanticSearchItemResponse(
        Long documentId,
        Long chunkId,
        int chunkIndex,
        String title,
        String content,
        double score,
        String embeddingModel
) {
}
