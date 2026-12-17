package sales_agent.rag;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.web.util.HtmlUtils;
import sales_agent.service.KnowledgeRagService;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Pattern;

@Configuration(proxyBeanMethods = false)
@Profile("demo")
class DemoRagConfiguration {
    private static final Pattern SOURCE = Pattern.compile("<source [^>]+>\\n(.*?)\\n</source>", Pattern.DOTALL);

    @Bean
    RawEmbeddingClient demoEmbeddingClient(KnowledgeRagProperties properties) {
        return texts -> texts.stream()
                .map(text -> embed(text, properties.getEmbeddingDimension()))
                .toList();
    }

    @Bean
    KnowledgeVectorIndex demoVectorIndex() {
        return new InMemoryVectorIndex();
    }

    @Bean
    @Primary
    RagAnswerGenerator demoAnswerGenerator() {
        return (question, context, sourceCount) -> {
            var sources = SOURCE.matcher(context);
            if (!sources.find()) {
                return KnowledgeRagService.INSUFFICIENT_KNOWLEDGE;
            }
            return HtmlUtils.htmlUnescape(sources.group(1)).strip() + " [来源1]";
        };
    }

    private static float[] embed(String text, int dimension) {
        if (text.startsWith(KnowledgeEmbeddingService.QUERY_INSTRUCTION)) {
            text = text.substring(KnowledgeEmbeddingService.QUERY_INSTRUCTION.length());
        }
        int[] characters = text.toLowerCase(Locale.ROOT).codePoints().filter(Character::isLetterOrDigit).toArray();
        float[] vector = new float[dimension];
        if (characters.length < 2) {
            vector[0] = 1;
            return vector;
        }
        for (int index = 1; index < characters.length; index++) {
            int pairHash = characters[index - 1] * 65_599 + characters[index];
            int bin = 1 + Math.floorMod(pairHash, dimension - 1);
            vector[bin] += pairHash < 0 ? -1 : 1;
        }
        return vector;
    }

    private static class InMemoryVectorIndex implements KnowledgeVectorIndex {
        private final ConcurrentMap<Long, List<KnowledgeVectorPoint>> documents = new ConcurrentHashMap<>();

        @Override
        public void initialize() {
            // Storage exists as soon as the application context creates the index.
        }

        @Override
        public void replaceDocument(Long documentId, List<KnowledgeVectorPoint> points) {
            List<KnowledgeVectorPoint> replacement = List.copyOf(points);
            documents.compute(documentId, (id, current) -> current == null || current.isEmpty()
                    || replacement.isEmpty()
                    || replacement.getFirst().indexVersion() >= current.getFirst().indexVersion()
                    ? replacement : current);
        }

        @Override
        public void deleteDocument(Long documentId) {
            documents.remove(documentId);
        }

        @Override
        public List<VectorSearchHit> search(float[] queryVector, int limit, double minimumScore) {
            return documents.values().stream().flatMap(List::stream)
                    .map(point -> new VectorSearchHit(point.documentId(), point.chunkId(), point.chunkIndex(),
                            point.indexVersion(), point.embeddingModel(), cosine(queryVector, point.vector())))
                    .filter(hit -> hit.score() >= minimumScore)
                    .sorted(Comparator.comparingDouble(VectorSearchHit::score).reversed()
                            .thenComparing(VectorSearchHit::chunkId))
                    .limit(limit)
                    .toList();
        }

        private static double cosine(float[] query, float[] candidate) {
            double dot = 0;
            double querySquared = 0;
            double candidateSquared = 0;
            for (int index = 0; index < query.length; index++) {
                dot += query[index] * candidate[index];
                querySquared += query[index] * query[index];
                candidateSquared += candidate[index] * candidate[index];
            }
            return dot / Math.sqrt(querySquared * candidateSquared);
        }
    }
}
