package sales_agent.rag;

public record VectorSearchHit(
        Long documentId,
        Long chunkId,
        int chunkIndex,
        long indexVersion,
        String embeddingModel,
        double score
) {
}
