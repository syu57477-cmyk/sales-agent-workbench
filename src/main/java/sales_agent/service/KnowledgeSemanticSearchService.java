package sales_agent.service;

import org.springframework.stereotype.Service;
import sales_agent.dto.KnowledgeSemanticSearchItemResponse;
import sales_agent.dto.KnowledgeSemanticSearchResponse;
import sales_agent.entity.AuthoritativeKnowledgeChunk;
import sales_agent.mapper.KnowledgeChunkMapper;
import sales_agent.rag.KnowledgeEmbeddingService;
import sales_agent.rag.KnowledgeRagProperties;
import sales_agent.rag.KnowledgeVectorIndex;
import sales_agent.rag.VectorSearchHit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class KnowledgeSemanticSearchService {

    private static final int MAX_QUERY_CODE_POINTS = 2_000;
    private static final int MAX_CANDIDATES = 80;

    private final KnowledgeEmbeddingService embeddingService;
    private final KnowledgeVectorIndex vectorIndex;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeRagProperties properties;

    public KnowledgeSemanticSearchService(
            KnowledgeEmbeddingService embeddingService,
            KnowledgeVectorIndex vectorIndex,
            KnowledgeChunkMapper chunkMapper,
            KnowledgeRagProperties properties
    ) {
        this.embeddingService = embeddingService;
        this.vectorIndex = vectorIndex;
        this.chunkMapper = chunkMapper;
        this.properties = properties;
    }

    public KnowledgeSemanticSearchResponse search(String query, int limit) {
        String normalized = normalizeQuery(query);
        validateLimit(limit);
        float[] queryVector = embeddingService.embedQuery(normalized);
        int candidates = Math.min(MAX_CANDIDATES,
                Math.max(limit, limit * Math.max(1, properties.getCandidateMultiplier())));
        List<VectorSearchHit> hits = vectorIndex.search(queryVector, candidates, properties.getMinimumScore());
        List<KnowledgeSemanticSearchItemResponse> items = authoritativeItems(hits, limit);
        return new KnowledgeSemanticSearchResponse(normalized, items);
    }

    private List<KnowledgeSemanticSearchItemResponse> authoritativeItems(List<VectorSearchHit> hits, int limit) {
        List<VectorSearchHit> ordered = hits.stream()
                .filter(hit -> Double.isFinite(hit.score()) && hit.score() >= properties.getMinimumScore())
                .sorted(Comparator.comparingDouble(VectorSearchHit::score).reversed()
                        .thenComparing(VectorSearchHit::documentId)
                        .thenComparingInt(VectorSearchHit::chunkIndex)
                        .thenComparing(VectorSearchHit::chunkId))
                .toList();
        Set<Long> seenChunkIds = new HashSet<>();
        List<KnowledgeSemanticSearchItemResponse> items = new ArrayList<>();
        for (VectorSearchHit hit : ordered) {
            if (!seenChunkIds.add(hit.chunkId())) {
                continue;
            }
            AuthoritativeKnowledgeChunk chunk = chunkMapper.findAuthoritativeChunk(
                    hit.documentId(), hit.chunkId(), hit.indexVersion(), hit.embeddingModel()).orElse(null);
            if (chunk == null) {
                continue;
            }
            items.add(new KnowledgeSemanticSearchItemResponse(chunk.getDocumentId(), chunk.getChunkId(),
                    chunk.getChunkIndex(), chunk.getTitle(), chunk.getContent(), hit.score(),
                    chunk.getEmbeddingModel()));
            if (items.size() == limit) {
                break;
            }
        }
        return List.copyOf(items);
    }

    private String normalizeQuery(String query) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("query must not be blank");
        }
        String normalized = query.strip();
        if (normalized.codePointCount(0, normalized.length()) > MAX_QUERY_CODE_POINTS) {
            throw new IllegalArgumentException("query must not exceed 2000 Unicode characters");
        }
        return normalized;
    }

    private void validateLimit(int limit) {
        if (limit < 1 || limit > 20) {
            throw new IllegalArgumentException("limit must be between 1 and 20");
        }
    }
}
