package sales_agent.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Component
@Order(0)
public class KnowledgeSchemaMigrator implements ApplicationRunner {

    private static final String TABLE = "knowledge_documents";
    private static final Map<String, String> COLUMNS = columns();

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    public KnowledgeSchemaMigrator(DataSource dataSource, JdbcTemplate jdbcTemplate) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) throws SQLException {
        Set<String> existing = existingColumns();
        for (Map.Entry<String, String> column : COLUMNS.entrySet()) {
            if (!existing.contains(column.getKey())) {
                jdbcTemplate.execute("ALTER TABLE " + TABLE + " ADD COLUMN " + column.getValue());
            }
        }
        jdbcTemplate.update("UPDATE knowledge_documents SET index_status = 'PENDING' WHERE index_status IS NULL");
        jdbcTemplate.update("UPDATE knowledge_documents SET index_version = 1 WHERE index_version IS NULL");
    }

    private Set<String> existingColumns() throws SQLException {
        Set<String> columns = new TreeSet<>();
        try (Connection connection = dataSource.getConnection()) {
            collectColumns(connection, connection.getCatalog(), connection.getSchema(), columns);
            if (columns.isEmpty()) {
                collectColumns(connection, null, null, columns);
            }
        }
        return columns;
    }

    private void collectColumns(Connection connection, String catalog, String schema, Set<String> columns)
            throws SQLException {
        try (ResultSet resultSet = connection.getMetaData().getColumns(catalog, schema, null, null)) {
            while (resultSet.next()) {
                if (TABLE.equalsIgnoreCase(resultSet.getString("TABLE_NAME"))) {
                    columns.add(resultSet.getString("COLUMN_NAME").toLowerCase(Locale.ROOT));
                }
            }
        }
    }

    private static Map<String, String> columns() {
        Map<String, String> columns = new LinkedHashMap<>();
        columns.put("index_status", "index_status VARCHAR(20) NOT NULL DEFAULT 'PENDING'");
        columns.put("index_version", "index_version BIGINT NOT NULL DEFAULT 1");
        columns.put("embedding_model", "embedding_model VARCHAR(255)");
        columns.put("indexed_at", "indexed_at TIMESTAMP NULL");
        columns.put("index_error", "index_error VARCHAR(500)");
        return Map.copyOf(columns);
    }
}
