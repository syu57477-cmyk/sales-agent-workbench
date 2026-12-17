package sales_agent.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import sales_agent.entity.KnowledgeDocumentEntity;

import java.util.List;
import java.util.Optional;

@Mapper
public interface KnowledgeDocumentMapper {

    @Insert("""
            INSERT INTO knowledge_documents
                (title, content, index_status, index_version, embedding_model, indexed_at, index_error)
            VALUES
                (#{title}, #{content}, #{indexStatus}, #{indexVersion}, #{embeddingModel}, NULL, NULL)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(KnowledgeDocumentEntity document);

    @Select("""
            SELECT d.id, d.title, d.content, d.index_status, d.index_version,
                   d.embedding_model, d.indexed_at, d.index_error, d.created_at, d.updated_at,
                   (SELECT COUNT(*) FROM knowledge_chunks c WHERE c.document_id = d.id) AS chunk_count
            FROM knowledge_documents d
            WHERE d.id = #{id}
            """)
    Optional<KnowledgeDocumentEntity> findById(Long id);

    @Select("""
            SELECT d.id, d.title, d.index_status, d.index_version,
                   d.embedding_model, d.indexed_at, d.index_error, d.created_at, d.updated_at,
                   (SELECT COUNT(*) FROM knowledge_chunks c WHERE c.document_id = d.id) AS chunk_count
            FROM knowledge_documents d
            ORDER BY d.id
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<KnowledgeDocumentEntity> findPage(@Param("offset") long offset, @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM knowledge_documents")
    long countAll();

    @Update("""
            UPDATE knowledge_documents
            SET title = #{title}, content = #{content},
                index_status = #{indexStatus}, index_version = #{indexVersion},
                embedding_model = #{embeddingModel}, indexed_at = NULL, index_error = NULL,
                updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id}
            """)
    int update(KnowledgeDocumentEntity document);

    @Update("""
            UPDATE knowledge_documents
            SET index_status = 'PENDING', embedding_model = #{embeddingModel},
                indexed_at = NULL, index_error = NULL
            WHERE id = #{id}
            """)
    int markPending(@Param("id") Long id, @Param("embeddingModel") String embeddingModel);

    @Update("""
            UPDATE knowledge_documents
            SET index_status = 'READY', embedding_model = #{embeddingModel},
                indexed_at = CURRENT_TIMESTAMP, index_error = NULL
            WHERE id = #{id} AND index_version = #{indexVersion}
            """)
    int markReady(@Param("id") Long id, @Param("indexVersion") long indexVersion,
                  @Param("embeddingModel") String embeddingModel);

    @Update("""
            UPDATE knowledge_documents
            SET index_status = 'FAILED', embedding_model = #{embeddingModel},
                indexed_at = NULL, index_error = #{indexError}
            WHERE id = #{id} AND index_version = #{indexVersion}
            """)
    int markFailed(@Param("id") Long id, @Param("indexVersion") long indexVersion,
                   @Param("embeddingModel") String embeddingModel, @Param("indexError") String indexError);

    @Delete("DELETE FROM knowledge_documents WHERE id = #{id}")
    int deleteById(Long id);
}
