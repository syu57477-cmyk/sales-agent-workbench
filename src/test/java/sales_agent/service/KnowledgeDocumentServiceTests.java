package sales_agent.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.dto.CreateKnowledgeDocumentRequest;
import sales_agent.dto.KnowledgeDocumentResponse;
import sales_agent.dto.UpdateKnowledgeDocumentRequest;
import sales_agent.mapper.KnowledgeChunkMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class KnowledgeDocumentServiceTests {

    @Autowired
    private KnowledgeDocumentService documentService;

    @Autowired
    private KnowledgeSearchService searchService;

    @Autowired
    private KnowledgeChunkMapper chunkMapper;

    @Test
    void createsDocumentAndPersistsGeneratedChunks() {
        KnowledgeDocumentResponse document = create("  Sales Guide  ", "x".repeat(1_500));

        assertThat(document.id()).isPositive();
        assertThat(document.title()).isEqualTo("Sales Guide");
        assertThat(document.content()).hasSize(1_500);
        assertThat(document.chunkCount()).isEqualTo(2);
        assertThat(document.createdAt()).isNotNull();
        assertThat(document.updatedAt()).isNotNull();
        assertThat(chunkMapper.findByDocumentId(document.id()))
                .extracting(chunk -> chunk.getChunkIndex())
                .containsExactly(0, 1);
    }

    @Test
    void findsDocumentByIdAndPagesInStableIdOrderWithoutSummaryContent() {
        KnowledgeDocumentResponse first = create("First", "First content");
        KnowledgeDocumentResponse second = create("Second", "Second content");
        KnowledgeDocumentResponse third = create("Third", "Third content");

        assertThat(documentService.findById(second.id())).contains(second);
        var page = documentService.findPage(1, 2);
        assertThat(page.items()).extracting(item -> item.id()).containsExactly(third.id());
        assertThat(page.totalElements()).isEqualTo(3);
        assertThat(page.totalPages()).isEqualTo(2);
        assertThat(first.id()).isLessThan(second.id());
    }

    @Test
    void updateReplacesAllOldChunksAndKeepsIdentity() {
        KnowledgeDocumentResponse original = create("Original", "a".repeat(1_500));
        var oldChunkIds = chunkMapper.findByDocumentId(original.id()).stream().map(chunk -> chunk.getId()).toList();

        KnowledgeDocumentResponse updated = documentService.update(original.id(),
                new UpdateKnowledgeDocumentRequest(" Updated ", "new content")).orElseThrow();

        assertThat(updated.id()).isEqualTo(original.id());
        assertThat(updated.createdAt()).isEqualTo(original.createdAt());
        assertThat(updated.title()).isEqualTo("Updated");
        assertThat(updated.chunkCount()).isEqualTo(1);
        assertThat(chunkMapper.findByDocumentId(original.id()))
                .allSatisfy(chunk -> {
                    assertThat(chunk.getContent()).isEqualTo("new content");
                    assertThat(chunk.getId()).isNotIn(oldChunkIds);
                });
    }

    @Test
    void deleteCascadesChunksAndMissingDocumentsStayMissing() {
        KnowledgeDocumentResponse document = create("Delete", "a".repeat(1_500));
        assertThat(chunkMapper.countByDocumentId(document.id())).isEqualTo(2);

        assertThat(documentService.delete(document.id())).isTrue();

        assertThat(documentService.findById(document.id())).isEmpty();
        assertThat(chunkMapper.countByDocumentId(document.id())).isZero();
        assertThat(documentService.delete(document.id())).isFalse();
        assertThat(documentService.update(document.id(),
                new UpdateKnowledgeDocumentRequest("Missing", "content"))).isEmpty();
    }

    @Test
    void literalSearchSupportsChineseAndCaseInsensitiveEnglish() {
        KnowledgeDocumentResponse chinese = create("客户跟进规范", "预算确认与回访安排");
        KnowledgeDocumentResponse english = create("Enterprise Playbook", "DELIVERY Schedule and quotation");

        assertThat(searchService.search("跟进", 5).items())
                .extracting(item -> item.documentId()).containsExactly(chinese.id());
        assertThat(searchService.search("delivery", 5).items())
                .extracting(item -> item.documentId()).containsExactly(english.id());
    }

    @Test
    void literalSearchTreatsPercentAndUnderscoreAsOrdinaryCharacters() {
        KnowledgeDocumentResponse percent = create("Percent", "Discount is 10% only");
        KnowledgeDocumentResponse underscore = create("Underscore", "Code A_B is literal");
        create("Other", "Discount is 100 and Code AXB");

        assertThat(searchService.search("%", 20).items())
                .extracting(item -> item.documentId()).containsExactly(percent.id());
        assertThat(searchService.search("_", 20).items())
                .extracting(item -> item.documentId()).containsExactly(underscore.id());
    }

    @Test
    void searchReturnsEmptyAndRejectsInvalidParameters() {
        create("Document", "Some content");
        assertThat(searchService.search("absent", 5).items()).isEmpty();
        assertThatThrownBy(() -> searchService.search("  ", 5))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> searchService.search("query", 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> searchService.search("query", 21))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private KnowledgeDocumentResponse create(String title, String content) {
        return documentService.create(new CreateKnowledgeDocumentRequest(title, content));
    }
}
