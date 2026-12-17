package sales_agent.service;

import org.springframework.stereotype.Service;
import sales_agent.dto.KnowledgeSearchResponse;
import sales_agent.mapper.KnowledgeChunkMapper;

@Service
public class KnowledgeSearchService {

    private final KnowledgeChunkMapper chunkMapper;

    public KnowledgeSearchService(KnowledgeChunkMapper chunkMapper) {
        this.chunkMapper = chunkMapper;
    }

    /**
     * Literal keyword search only. Day 8 will replace or supplement this with embedding-based vector search.
     */
    public KnowledgeSearchResponse search(String query, int limit) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("query must not be blank");
        }
        String normalized = query.strip();
        if (normalized.codePointCount(0, normalized.length()) > 100) {
            throw new IllegalArgumentException("query must not exceed 100 Unicode characters");
        }
        if (limit < 1 || limit > 20) {
            throw new IllegalArgumentException("limit must be between 1 and 20");
        }
        return new KnowledgeSearchResponse(normalized, chunkMapper.searchByLiteralQuery(normalized, limit));
    }
}
