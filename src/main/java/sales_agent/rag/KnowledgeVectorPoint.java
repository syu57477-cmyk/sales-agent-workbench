package sales_agent.rag;

public record KnowledgeVectorPoint(
        Long documentId,
        Long chunkId,
        int chunkIndex,
        long indexVersion,
        String embeddingModel,
        float[] vector
) {
}
