package sales_agent.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class KnowledgeTextChunker {

    static final int MAX_CONTENT_CODE_POINTS = 100_000;
    static final int CHUNK_CODE_POINTS = 800;
    static final int CHUNK_STEP_CODE_POINTS = 700;

    public ChunkedText chunk(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new IllegalArgumentException("content must not be blank");
        }
        String content = rawContent.strip();
        int[] codePoints = content.codePoints().toArray();
        if (codePoints.length > MAX_CONTENT_CODE_POINTS) {
            throw new IllegalArgumentException("content must not exceed 100000 Unicode characters");
        }

        List<TextChunk> chunks = new ArrayList<>();
        for (int start = 0; start < codePoints.length; start += CHUNK_STEP_CODE_POINTS) {
            int length = Math.min(CHUNK_CODE_POINTS, codePoints.length - start);
            String chunkContent = new String(codePoints, start, length);
            if (!chunkContent.isBlank()) {
                chunks.add(new TextChunk(chunks.size(), chunkContent));
            }
            if (start + length >= codePoints.length) {
                break;
            }
        }
        return new ChunkedText(content, List.copyOf(chunks));
    }

    public record ChunkedText(String content, List<TextChunk> chunks) {
    }

    public record TextChunk(int chunkIndex, String content) {
    }
}
