package sales_agent.service;

import org.springframework.stereotype.Service;
import sales_agent.dto.KnowledgeAskRequest;
import sales_agent.dto.KnowledgeAskResponse;
import sales_agent.dto.KnowledgeSemanticSearchResponse;
import sales_agent.rag.RagAnswerGenerator;

import java.util.List;

@Service
public class KnowledgeRagService {

    public static final String INSUFFICIENT_KNOWLEDGE = "知识库中没有足够信息回答这个问题。";
    private static final int MAX_QUESTION_CODE_POINTS = 2_000;

    private final KnowledgeSemanticSearchService semanticSearchService;
    private final KnowledgeContextAssembler contextAssembler;
    private final RagAnswerGenerator answerGenerator;

    public KnowledgeRagService(
            KnowledgeSemanticSearchService semanticSearchService,
            KnowledgeContextAssembler contextAssembler,
            RagAnswerGenerator answerGenerator
    ) {
        this.semanticSearchService = semanticSearchService;
        this.contextAssembler = contextAssembler;
        this.answerGenerator = answerGenerator;
    }

    public KnowledgeAskResponse ask(KnowledgeAskRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        String question = normalizeQuestion(request.question());
        int topK = request.topK() == null ? 5 : request.topK();
        if (topK < 1 || topK > 10) {
            throw new IllegalArgumentException("topK must be between 1 and 10");
        }
        KnowledgeSemanticSearchResponse retrieval = semanticSearchService.search(question, topK);
        if (retrieval.items().isEmpty()) {
            return new KnowledgeAskResponse(INSUFFICIENT_KNOWLEDGE, List.of());
        }
        KnowledgeContextAssembler.AssembledContext assembled = contextAssembler.assemble(retrieval.items());
        if (assembled.sources().isEmpty()) {
            return new KnowledgeAskResponse(INSUFFICIENT_KNOWLEDGE, List.of());
        }
        String answer = answerGenerator.generate(question, assembled.context(), assembled.sources().size());
        return new KnowledgeAskResponse(answer, INSUFFICIENT_KNOWLEDGE.equals(answer) ? List.of() : assembled.sources());
    }

    private String normalizeQuestion(String question) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("question must not be blank");
        }
        String normalized = question.strip();
        if (normalized.codePointCount(0, normalized.length()) > MAX_QUESTION_CODE_POINTS) {
            throw new IllegalArgumentException("question must not exceed 2000 Unicode characters");
        }
        return normalized;
    }
}
