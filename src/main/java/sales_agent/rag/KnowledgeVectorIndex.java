package sales_agent.rag;

import java.util.List;

public interface KnowledgeVectorIndex {

    void initialize();

    void replaceDocument(Long documentId, List<KnowledgeVectorPoint> points);

    void deleteDocument(Long documentId);

    List<VectorSearchHit> search(float[] queryVector, int limit, double minimumScore);
}
