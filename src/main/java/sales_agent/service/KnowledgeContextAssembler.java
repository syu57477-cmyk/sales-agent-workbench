package sales_agent.service;

import org.springframework.stereotype.Component;
import sales_agent.dto.KnowledgeSemanticSearchItemResponse;
import sales_agent.dto.KnowledgeSourceResponse;
import sales_agent.rag.DeepSeekRagAnswerGenerator;
import sales_agent.rag.KnowledgeRagProperties;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class KnowledgeContextAssembler {

    private static final int MAX_OVERLAP_TO_REMOVE = 200;
    private static final int EXCERPT_CODE_POINTS = 200;

    private final KnowledgeRagProperties properties;

    public KnowledgeContextAssembler(KnowledgeRagProperties properties) {
        this.properties = properties;
    }

    public AssembledContext assemble(List<KnowledgeSemanticSearchItemResponse> items) {
        int limit = properties.getMaxContextCodePoints();
        StringBuilder context = new StringBuilder("<knowledge_context>\n");
        List<KnowledgeSourceResponse> sources = new ArrayList<>();
        Map<Long, String> previousByDocument = new HashMap<>();
        for (KnowledgeSemanticSearchItemResponse item : items) {
            String content = removeOverlap(previousByDocument.get(item.documentId()), item.content());
            int sourceNumber = sources.size() + 1;
            String prefix = "<source number=\"" + sourceNumber + "\" document_id=\"" + item.documentId()
                    + "\" chunk_id=\"" + item.chunkId() + "\">\n";
            String suffix = "\n</source>\n";
            int remaining = limit - codePoints(context) - codePoints(prefix) - codePoints(suffix)
                    - codePoints("</knowledge_context>");
            if (remaining <= 0) {
                break;
            }
            String escaped = fitEscapedContent(content, remaining);
            if (escaped.isBlank()) {
                continue;
            }
            context.append(prefix).append(escaped).append(suffix);
            sources.add(new KnowledgeSourceResponse(sourceNumber, item.documentId(), item.chunkId(),
                    item.chunkIndex(), item.title(), item.score(), "SEMANTIC",
                    substringByCodePoints(item.content(), EXCERPT_CODE_POINTS)));
            previousByDocument.put(item.documentId(), item.content());
        }
        context.append("</knowledge_context>");
        return new AssembledContext(context.toString(), List.copyOf(sources));
    }

    private String removeOverlap(String previous, String current) {
        if (previous == null) {
            return current;
        }
        int maximum = Math.min(MAX_OVERLAP_TO_REMOVE,
                Math.min(codePoints(previous), codePoints(current)));
        for (int size = maximum; size > 0; size--) {
            String suffix = substringByCodePointRange(previous, codePoints(previous) - size, codePoints(previous));
            String prefix = substringByCodePointRange(current, 0, size);
            if (suffix.equals(prefix)) {
                return substringByCodePointRange(current, size, codePoints(current));
            }
        }
        return current;
    }

    private String fitEscapedContent(String content, int maximumCodePoints) {
        int length = Math.min(codePoints(content), maximumCodePoints);
        while (length > 0) {
            String candidate = DeepSeekRagAnswerGenerator.escapeXml(substringByCodePoints(content, length));
            if (codePoints(candidate) <= maximumCodePoints) {
                return candidate;
            }
            length--;
        }
        return "";
    }

    private String substringByCodePoints(String value, int maximum) {
        return substringByCodePointRange(value, 0, Math.min(codePoints(value), maximum));
    }

    private String substringByCodePointRange(String value, int start, int end) {
        int startOffset = value.offsetByCodePoints(0, start);
        int endOffset = value.offsetByCodePoints(0, end);
        return value.substring(startOffset, endOffset);
    }

    private int codePoints(CharSequence value) {
        return Character.codePointCount(value, 0, value.length());
    }

    public record AssembledContext(String context, List<KnowledgeSourceResponse> sources) {
    }
}
