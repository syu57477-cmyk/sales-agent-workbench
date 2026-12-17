package sales_agent;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.mapper.KnowledgeChunkMapper;
import sales_agent.mapper.KnowledgeDocumentMapper;
import sales_agent.rag.ExternalServiceUnavailableException;
import sales_agent.rag.KnowledgeEmbeddingService;
import sales_agent.rag.KnowledgeVectorIndex;
import sales_agent.rag.RagAnswerGenerator;
import sales_agent.rag.RagInvalidResponseException;
import sales_agent.rag.VectorSearchHit;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class KnowledgeRagApplicationTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private KnowledgeDocumentMapper documentMapper;
    @Autowired private KnowledgeChunkMapper chunkMapper;

    @MockitoBean private KnowledgeEmbeddingService embeddingService;
    @MockitoBean private KnowledgeVectorIndex vectorIndex;
    @MockitoBean private RagAnswerGenerator answerGenerator;

    @BeforeEach
    void dependencyUnavailableByDefault() {
        doThrow(new ExternalServiceUnavailableException("test dependency disabled"))
                .when(embeddingService).embedQuery(anyString());
    }

    @Test
    void semanticSearchSuccessReturnsStableHttpShape() throws Exception {
        IndexedDocument indexed = createReadyDocument();
        doReturn(vector()).when(embeddingService).embedQuery(anyString());
        when(vectorIndex.search(org.mockito.ArgumentMatchers.any(float[].class), anyInt(),
                org.mockito.ArgumentMatchers.anyDouble()))
                .thenReturn(List.of(new VectorSearchHit(indexed.documentId(), indexed.chunkId(), 0, 1,
                        "Qwen/Qwen3-Embedding-0.6B", 0.91)));

        mockMvc.perform(get("/api/knowledge/semantic-search").param("query", " 企业报价 ").param("limit", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("企业报价"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].documentId").value(indexed.documentId()))
                .andExpect(jsonPath("$.items[0].chunkId").value(indexed.chunkId()))
                .andExpect(jsonPath("$.items[0].score").value(0.91))
                .andExpect(jsonPath("$.items[0].embeddingModel").value("Qwen/Qwen3-Embedding-0.6B"));
    }

    @Test
    void ragSuccessReturnsAnswerAndApplicationOwnedSources() throws Exception {
        IndexedDocument indexed = createReadyDocument();
        doReturn(vector()).when(embeddingService).embedQuery(anyString());
        when(vectorIndex.search(org.mockito.ArgumentMatchers.any(float[].class), anyInt(),
                org.mockito.ArgumentMatchers.anyDouble()))
                .thenReturn(List.of(new VectorSearchHit(indexed.documentId(), indexed.chunkId(), 0, 1,
                        "Qwen/Qwen3-Embedding-0.6B", 0.91)));
        when(answerGenerator.generate(anyString(), anyString(), anyInt())).thenReturn("先确认席位数。[来源1]");

        mockMvc.perform(post("/api/knowledge/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"如何报价？\",\"topK\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("先确认席位数。[来源1]"))
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].sourceNumber").value(1))
                .andExpect(jsonPath("$.sources[0].documentId").value(indexed.documentId()))
                .andExpect(jsonPath("$.sources[0].chunkId").value(indexed.chunkId()))
                .andExpect(jsonPath("$.sources[0].retrievalType").value("SEMANTIC"));
    }

    @Test
    void invalidDeepSeekAnswerReturnsSafe502() throws Exception {
        IndexedDocument indexed = createReadyDocument();
        doReturn(vector()).when(embeddingService).embedQuery(anyString());
        when(vectorIndex.search(org.mockito.ArgumentMatchers.any(float[].class), anyInt(),
                org.mockito.ArgumentMatchers.anyDouble()))
                .thenReturn(List.of(new VectorSearchHit(indexed.documentId(), indexed.chunkId(), 0, 1,
                        "Qwen/Qwen3-Embedding-0.6B", 0.91)));
        when(answerGenerator.generate(anyString(), anyString(), anyInt()))
                .thenThrow(new RagInvalidResponseException("raw upstream response must stay private"));

        mockMvc.perform(post("/api/knowledge/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"如何报价？\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").value("Knowledge answer service returned an invalid response"));
    }

    @Test
    void semanticSearchDependencyUnavailableReturnsSafe503() throws Exception {
        mockMvc.perform(get("/api/knowledge/semantic-search").param("query", "企业版价格"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("Knowledge AI dependency is unavailable"));
    }

    @Test
    void ragDependencyUnavailableReturnsSafe503() throws Exception {
        mockMvc.perform(post("/api/knowledge/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"企业版价格是多少？\",\"topK\":5}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("Knowledge AI dependency is unavailable"));
    }

    @Test
    void invalidSemanticAndRagParametersReturn400() throws Exception {
        mockMvc.perform(get("/api/knowledge/semantic-search").param("query", " "))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/knowledge/semantic-search").param("query", "q").param("limit", "21"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/knowledge/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\" \",\"topK\":5}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/knowledge/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"q\",\"topK\":11}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reindexMissingDocumentReturns404() throws Exception {
        mockMvc.perform(post("/api/knowledge/documents/{id}/reindex", 9_999_999L))
                .andExpect(status().isNotFound());
    }

    @Test
    void reindexExistingDocumentReturns503WhenTestProviderIsDisabled() throws Exception {
        String created = mockMvc.perform(post("/api/knowledge/documents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"待重建\",\"content\":\"内容\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.indexStatus").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(created, "$.id")).longValue();

        mockMvc.perform(post("/api/knowledge/documents/{id}/reindex", id))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("Knowledge AI dependency is unavailable"));
    }

    private IndexedDocument createReadyDocument() throws Exception {
        String created = mockMvc.perform(post("/api/knowledge/documents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"企业报价手册\",\"content\":\"报价前需要确认席位数。\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long documentId = ((Number) JsonPath.read(created, "$.id")).longValue();
        long chunkId = chunkMapper.findByDocumentId(documentId).getFirst().getId();
        documentMapper.markReady(documentId, 1, "Qwen/Qwen3-Embedding-0.6B");
        return new IndexedDocument(documentId, chunkId);
    }

    private float[] vector() {
        float[] vector = new float[1024];
        vector[0] = 1;
        return vector;
    }

    private record IndexedDocument(long documentId, long chunkId) { }
}
