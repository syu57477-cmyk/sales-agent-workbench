package sales_agent.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import sales_agent.dto.CreateKnowledgeDocumentRequest;
import sales_agent.dto.UpdateKnowledgeDocumentRequest;
import sales_agent.mapper.KnowledgeChunkMapper;
import sales_agent.mapper.KnowledgeDocumentMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class KnowledgeIndexPersistenceTests {

    @Autowired private KnowledgeDocumentPersistenceService persistenceService;
    @Autowired private KnowledgeDocumentMapper documentMapper;
    @Autowired private KnowledgeChunkMapper chunkMapper;

    @Test
    void newDocumentStartsPendingAtVersionOneWithConfiguredModel() {
        long id = persistenceService.create(new CreateKnowledgeDocumentRequest("新文档", "内容"));

        var document = documentMapper.findById(id).orElseThrow();
        assertThat(document.getIndexStatus()).isEqualTo("PENDING");
        assertThat(document.getIndexVersion()).isEqualTo(1);
        assertThat(document.getEmbeddingModel()).isEqualTo("Qwen/Qwen3-Embedding-0.6B");
        assertThat(document.getIndexedAt()).isNull();
        assertThat(document.getIndexError()).isNull();
    }

    @Test
    void updateIncrementsVersionReturnsPendingAndReplacesOldChunks() {
        long id = persistenceService.create(new CreateKnowledgeDocumentRequest("旧标题", "a".repeat(1_500)));
        var oldIds = chunkMapper.findByDocumentId(id).stream().map(chunk -> chunk.getId()).toList();

        persistenceService.update(id, new UpdateKnowledgeDocumentRequest("新标题", "新内容")).orElseThrow();

        var updated = documentMapper.findById(id).orElseThrow();
        assertThat(updated.getIndexVersion()).isEqualTo(2);
        assertThat(updated.getIndexStatus()).isEqualTo("PENDING");
        assertThat(chunkMapper.findByDocumentId(id)).singleElement().satisfies(chunk -> {
            assertThat(chunk.getContent()).isEqualTo("新内容");
            assertThat(chunk.getId()).isNotIn(oldIds);
        });
    }

    @Test
    void onlyReadyCurrentVersionAndModelCanLoadAuthoritativeChunk() {
        long id = persistenceService.create(new CreateKnowledgeDocumentRequest("手册", "权威内容"));
        long chunkId = chunkMapper.findByDocumentId(id).getFirst().getId();

        assertThat(chunkMapper.findAuthoritativeChunk(id, chunkId, 1, "Qwen/Qwen3-Embedding-0.6B")).isEmpty();
        documentMapper.markReady(id, 1, "Qwen/Qwen3-Embedding-0.6B");
        assertThat(chunkMapper.findAuthoritativeChunk(id, chunkId, 1, "Qwen/Qwen3-Embedding-0.6B")).isPresent();
        assertThat(chunkMapper.findAuthoritativeChunk(id, chunkId, 2, "Qwen/Qwen3-Embedding-0.6B")).isEmpty();
        assertThat(chunkMapper.findAuthoritativeChunk(id, chunkId, 1, "another-model")).isEmpty();
    }

    @Test
    void oldChunkCannotBeRetrievedAfterDocumentUpdate() {
        long id = persistenceService.create(new CreateKnowledgeDocumentRequest("手册", "旧内容"));
        long oldChunkId = chunkMapper.findByDocumentId(id).getFirst().getId();

        persistenceService.update(id, new UpdateKnowledgeDocumentRequest("手册", "新内容")).orElseThrow();
        documentMapper.markReady(id, 2, "Qwen/Qwen3-Embedding-0.6B");

        assertThat(chunkMapper.findAuthoritativeChunk(id, oldChunkId, 1, "Qwen/Qwen3-Embedding-0.6B")).isEmpty();
    }

    @Test
    void deleteCascadesMysqlChunksSoOrphanVectorCannotBecomeAuthoritative() {
        long id = persistenceService.create(new CreateKnowledgeDocumentRequest("手册", "内容"));
        long chunkId = chunkMapper.findByDocumentId(id).getFirst().getId();
        documentMapper.markReady(id, 1, "Qwen/Qwen3-Embedding-0.6B");

        assertThat(persistenceService.delete(id)).isTrue();

        assertThat(chunkMapper.countByDocumentId(id)).isZero();
        assertThat(chunkMapper.findAuthoritativeChunk(id, chunkId, 1, "Qwen/Qwen3-Embedding-0.6B")).isEmpty();
    }
}
