package sales_agent.dto;

public record KnowledgeSourceResponse(
        int sourceNumber,
        Long documentId,
        Long chunkId,
        int chunkIndex,
        String title,
        double score,
        String retrievalType,
        String excerpt
) {
}
