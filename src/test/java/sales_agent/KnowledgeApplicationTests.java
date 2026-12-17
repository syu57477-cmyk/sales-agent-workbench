package sales_agent;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class KnowledgeApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void createsDocumentAndReturnsDetailAndPageSummary() throws Exception {
        String content = "销售知识".repeat(225);
        String response = mockMvc.perform(post("/api/knowledge/documents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(documentJson("  企业销售手册  ", content)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("企业销售手册"))
                .andExpect(jsonPath("$.content").value(content))
                .andExpect(jsonPath("$.chunkCount").value(2))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.updatedAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(response, "$.id")).longValue();

        mockMvc.perform(get("/api/knowledge/documents/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.content").value(content))
                .andExpect(jsonPath("$.chunkCount").value(2));

        mockMvc.perform(get("/api/knowledge/documents").param("page", "0").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].title").value("企业销售手册"))
                .andExpect(jsonPath("$.items[0].content").doesNotExist())
                .andExpect(jsonPath("$.items[0].chunkCount").value(2))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void updatesDocumentRebuildsChunksAndDeletesDocument() throws Exception {
        long id = createDocument("待更新知识", "旧内容".repeat(450));

        mockMvc.perform(put("/api/knowledge/documents/{id}", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(documentJson("  更新后的标题  ", "  精简后的内容  ")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.title").value("更新后的标题"))
                .andExpect(jsonPath("$.content").value("精简后的内容"))
                .andExpect(jsonPath("$.chunkCount").value(1));

        mockMvc.perform(delete("/api/knowledge/documents/{id}", id))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/knowledge/documents/{id}", id))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/knowledge/documents/{id}", id))
                .andExpect(status().isNotFound());
    }

    @Test
    void searchesChineseAndReturnsStableResponseShape() throws Exception {
        long id = createDocument("跟进方法", "客户跟进时应先确认预算，再安排产品演示。");

        mockMvc.perform(get("/api/knowledge/search").param("query", " 跟进 ").param("limit", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.query").value("跟进"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].documentId").value(id))
                .andExpect(jsonPath("$.items[0].documentTitle").value("跟进方法"))
                .andExpect(jsonPath("$.items[0].chunkId").isNumber())
                .andExpect(jsonPath("$.items[0].chunkIndex").value(0))
                .andExpect(jsonPath("$.items[0].content").value("客户跟进时应先确认预算，再安排产品演示。"));
    }

    @Test
    void rejectsInvalidDocumentsPaginationAndSearch() throws Exception {
        mockMvc.perform(post("/api/knowledge/documents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(documentJson(" ", "有效内容")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/knowledge/documents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(documentJson("有效标题", " ")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/knowledge/documents").param("page", "-1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/knowledge/documents").param("size", "101"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/knowledge/search").param("query", " "))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/knowledge/search").param("query", "知识").param("limit", "0"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/knowledge/search").param("query", "知识").param("limit", "21"))
                .andExpect(status().isBadRequest());
    }

    private long createDocument(String title, String content) throws Exception {
        String response = mockMvc.perform(post("/api/knowledge/documents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(documentJson(title, content)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(response, "$.id")).longValue();
    }

    private String documentJson(String title, String content) {
        return """
                {"title":"%s","content":"%s"}
                """.formatted(title, content);
    }
}
