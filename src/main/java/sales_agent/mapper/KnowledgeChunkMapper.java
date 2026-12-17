package sales_agent.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import sales_agent.dto.KnowledgeSearchItemResponse;
import sales_agent.entity.AuthoritativeKnowledgeChunk;
import sales_agent.entity.KnowledgeChunkEntity;

import java.util.List;

@Mapper
public interface KnowledgeChunkMapper {

    @Insert("""
            INSERT INTO knowledge_chunks (document_id, chunk_index, content)
            VALUES (#{documentId}, #{chunkIndex}, #{content})
            """)
    int insert(KnowledgeChunkEntity chunk);

    @Select("""
            SELECT id, document_id, chunk_index, content, created_at
            FROM knowledge_chunks
            WHERE document_id = #{documentId}
            ORDER BY chunk_index
            """)
    List<KnowledgeChunkEntity> findByDocumentId(Long documentId);

    @Select("SELECT COUNT(*) FROM knowledge_chunks WHERE document_id = #{documentId}")
    long countByDocumentId(Long documentId);

    @Delete("DELETE FROM knowledge_chunks WHERE document_id = #{documentId}")
    int deleteByDocumentId(Long documentId);

    @Select("""
            SELECT d.id AS document_id, d.title AS document_title,
                   c.id AS chunk_id, c.chunk_index, c.content
            FROM knowledge_documents d
            JOIN knowledge_chunks c ON c.document_id = d.id
            WHERE LOCATE(LOWER(#{query}), LOWER(d.title)) > 0
               OR LOCATE(LOWER(#{query}), LOWER(c.content)) > 0
            ORDER BY d.id, c.chunk_index
            LIMIT #{limit}
            """)
    List<KnowledgeSearchItemResponse> searchByLiteralQuery(
            @Param("query") String query,
            @Param("limit") int limit
    );

    @Select("""
            SELECT d.id AS document_id, c.id AS chunk_id, c.chunk_index,
                   d.title, c.content, d.index_version, d.embedding_model
            FROM knowledge_chunks c
            JOIN knowledge_documents d ON d.id = c.document_id
            WHERE c.id = #{chunkId}
              AND d.id = #{documentId}
              AND d.index_status = 'READY'
              AND d.index_version = #{indexVersion}
              AND d.embedding_model = #{embeddingModel}
            """)
    java.util.Optional<AuthoritativeKnowledgeChunk> findAuthoritativeChunk(
            @Param("documentId") Long documentId,
            @Param("chunkId") Long chunkId,
            @Param("indexVersion") long indexVersion,
            @Param("embeddingModel") String embeddingModel
    );
}
