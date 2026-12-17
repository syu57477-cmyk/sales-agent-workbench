package sales_agent.dto;

public record KnowledgeSearchItemResponse(
        Long documentId,
        String documentTitle,
        Long chunkId,
        int chunkIndex,
        String content
) {
}
