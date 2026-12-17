package sales_agent.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import sales_agent.dto.KnowledgeAskRequest;
import sales_agent.dto.KnowledgeSemanticSearchItemResponse;
import sales_agent.dto.KnowledgeSemanticSearchResponse;
import sales_agent.rag.ExternalServiceUnavailableException;
import sales_agent.rag.KnowledgeRagProperties;
import sales_agent.rag.RagAnswerGenerator;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KnowledgeRagServiceTests {

    private KnowledgeSemanticSearchService semanticSearchService;
    private RagAnswerGenerator answerGenerator;
    private KnowledgeRagService service;

    @BeforeEach
    void setUp() {
        semanticSearchService = mock(KnowledgeSemanticSearchService.class);
        answerGenerator = mock(RagAnswerGenerator.class);
        KnowledgeRagProperties properties = new KnowledgeRagProperties();
        service = new KnowledgeRagService(semanticSearchService,
                new KnowledgeContextAssembler(properties), answerGenerator);
    }

    @Test
    void returnsFixedInsufficientAnswerWithoutCallingDeepSeekWhenRetrievalIsEmpty() {
        when(semanticSearchService.search("未知问题", 5))
                .thenReturn(new KnowledgeSemanticSearchResponse("未知问题", List.of()));

        var response = service.ask(new KnowledgeAskRequest("  未知问题  ", null));

        assertThat(response.answer()).isEqualTo(KnowledgeRagService.INSUFFICIENT_KNOWLEDGE);
        assertThat(response.sources()).isEmpty();
        verify(answerGenerator, never()).generate(anyString(), anyString(), anyInt());
    }

    @Test
    void passesRetrievedContextToGeneratorAndReturnsApplicationSources() {
        var item = new KnowledgeSemanticSearchItemResponse(1L, 11L, 0, "报价手册",
                "企业版报价需要确认席位数。", 0.91, "Qwen/Qwen3-Embedding-0.6B");
        when(semanticSearchService.search("怎么报价？", 3))
                .thenReturn(new KnowledgeSemanticSearchResponse("怎么报价？", List.of(item)));
        when(answerGenerator.generate(anyString(), anyString(), anyInt())).thenReturn("先确认席位数。[来源1]");

        var response = service.ask(new KnowledgeAskRequest("怎么报价？", 3));

        assertThat(response.answer()).isEqualTo("先确认席位数。[来源1]");
        assertThat(response.sources()).singleElement().satisfies(source -> {
            assertThat(source.documentId()).isEqualTo(1L);
            assertThat(source.chunkId()).isEqualTo(11L);
            assertThat(source.retrievalType()).isEqualTo("SEMANTIC");
        });
        verify(answerGenerator).generate(anyString(), anyString(), org.mockito.ArgumentMatchers.eq(1));
    }

    @Test
    void defaultsTopKToFive() {
        when(semanticSearchService.search("question", 5))
                .thenReturn(new KnowledgeSemanticSearchResponse("question", List.of()));

        service.ask(new KnowledgeAskRequest("question", null));

        verify(semanticSearchService).search("question", 5);
    }

    @Test
    void rejectsNullBlankAndOversizedQuestions() {
        assertThatThrownBy(() -> service.ask(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.ask(new KnowledgeAskRequest(" ", 5)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.ask(new KnowledgeAskRequest("😀".repeat(2_001), 5)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsTopKOutsideOneToTen() {
        assertThatThrownBy(() -> service.ask(new KnowledgeAskRequest("question", 0)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.ask(new KnowledgeAskRequest("question", 11)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void propagatesRetrievalDependencyFailureAsUnavailable() {
        when(semanticSearchService.search("question", 5))
                .thenThrow(new ExternalServiceUnavailableException("dependency failed"));

        assertThatThrownBy(() -> service.ask(new KnowledgeAskRequest("question", 5)))
                .isInstanceOf(ExternalServiceUnavailableException.class);
    }

    @Test
    void propagatesGeneratorDependencyFailureAsUnavailable() {
        var item = new KnowledgeSemanticSearchItemResponse(1L, 11L, 0, "title", "content", 0.9, "model");
        when(semanticSearchService.search("question", 5))
                .thenReturn(new KnowledgeSemanticSearchResponse("question", List.of(item)));
        when(answerGenerator.generate(anyString(), anyString(), anyInt()))
                .thenThrow(new ExternalServiceUnavailableException("generation failed"));

        assertThatThrownBy(() -> service.ask(new KnowledgeAskRequest("question", 5)))
                .isInstanceOf(ExternalServiceUnavailableException.class);
    }
}
