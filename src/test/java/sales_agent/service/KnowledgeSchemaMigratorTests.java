package sales_agent.service;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class KnowledgeSchemaMigratorTests {

    private DataSource dataSource;
    private JdbcTemplate jdbcTemplate;
    private KnowledgeSchemaMigrator migrator;

    @BeforeEach
    void setUp() {
        JdbcDataSource h2 = new JdbcDataSource();
        h2.setURL("jdbc:h2:mem:knowledge_migration_" + UUID.randomUUID()
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE");
        h2.setUser("sa");
        dataSource = h2;
        jdbcTemplate = new JdbcTemplate(dataSource);
        createDay7Schema();
        migrator = new KnowledgeSchemaMigrator(dataSource, jdbcTemplate);
    }

    @Test
    void upgradesDay7SchemaWithoutLosingDocumentsOrChunks() throws Exception {
        long documentId = insertExistingDocumentAndChunk();

        migrator.run(new DefaultApplicationArguments());

        assertThat(columnNullability()).containsAllEntriesOf(Map.of(
                "index_status", false,
                "index_version", false,
                "embedding_model", true,
                "indexed_at", true,
                "index_error", true
        ));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT index_status FROM knowledge_documents WHERE id = ?",
                String.class,
                documentId
        )).isEqualTo("PENDING");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT index_version FROM knowledge_documents WHERE id = ?",
                Long.class,
                documentId
        )).isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT embedding_model FROM knowledge_documents WHERE id = ?",
                String.class,
                documentId
        )).isNull();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM knowledge_documents WHERE id = ? AND title = ? AND content = ?",
                Long.class,
                documentId,
                "Existing title",
                "Existing document content"
        )).isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM knowledge_chunks WHERE document_id = ? AND content = ?",
                Long.class,
                documentId,
                "Existing chunk content"
        )).isEqualTo(1L);
    }

    @Test
    void repeatedMigrationIsIdempotentAndKeepsCurrentDefaults() throws Exception {
        long documentId = insertExistingDocumentAndChunk();

        migrator.run(new DefaultApplicationArguments());
        assertThatCode(() -> migrator.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
        jdbcTemplate.update(
                "INSERT INTO knowledge_documents (title, content) VALUES (?, ?)",
                "New title",
                "New document content"
        );

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM knowledge_documents",
                Long.class
        )).isEqualTo(2L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM knowledge_chunks WHERE document_id = ?",
                Long.class,
                documentId
        )).isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM knowledge_documents WHERE index_status = 'PENDING' AND index_version = 1",
                Long.class
        )).isEqualTo(2L);
    }

    private long insertExistingDocumentAndChunk() {
        jdbcTemplate.update(
                "INSERT INTO knowledge_documents (title, content) VALUES (?, ?)",
                "Existing title",
                "Existing document content"
        );
        Long documentId = jdbcTemplate.queryForObject(
                "SELECT id FROM knowledge_documents WHERE title = ?",
                Long.class,
                "Existing title"
        );
        jdbcTemplate.update(
                "INSERT INTO knowledge_chunks (document_id, chunk_index, content) VALUES (?, ?, ?)",
                documentId,
                0,
                "Existing chunk content"
        );
        return documentId;
    }

    private Map<String, Boolean> columnNullability() throws Exception {
        Map<String, Boolean> columns = new HashMap<>();
        try (Connection connection = dataSource.getConnection();
             ResultSet resultSet = connection.getMetaData().getColumns(
                     connection.getCatalog(), connection.getSchema(), null, null)) {
            while (resultSet.next()) {
                if ("knowledge_documents".equalsIgnoreCase(resultSet.getString("TABLE_NAME"))) {
                    columns.put(
                            resultSet.getString("COLUMN_NAME").toLowerCase(),
                            resultSet.getInt("NULLABLE") != java.sql.DatabaseMetaData.columnNoNulls
                    );
                }
            }
        }
        return columns;
    }

    private void createDay7Schema() {
        jdbcTemplate.execute("""
                CREATE TABLE knowledge_documents (
                    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                    title VARCHAR(255) NOT NULL,
                    content LONGTEXT NOT NULL,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE knowledge_chunks (
                    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
                    document_id BIGINT NOT NULL,
                    chunk_index INT NOT NULL,
                    content LONGTEXT NOT NULL,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    CONSTRAINT uk_knowledge_chunks_document_index UNIQUE (document_id, chunk_index),
                    CONSTRAINT fk_knowledge_chunks_document
                        FOREIGN KEY (document_id) REFERENCES knowledge_documents(id) ON DELETE CASCADE
                )
                """);
    }
}
