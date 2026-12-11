package com.querylandia.analyzer.infrastructure.persistence;

import com.querylandia.analyzer.application.port.out.DatabaseExplainPort;
import com.querylandia.analyzer.domain.exception.SqlExecutionException;
import com.querylandia.analyzer.domain.model.ExplainAnalysis;
import com.querylandia.analyzer.domain.model.QueryGrid;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/**
 * Executes EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) and bounded sample rows inside a READ ONLY transaction
 * that always rolls back on completion.
 */
@Component
public class PostgresExplainAdapter implements DatabaseExplainPort {

    private static final int MAX_SAMPLE_ROWS = 100;

    private final DataSource fallbackRoDataSource;
    private final ExplainJsonParser explainJsonParser;
    private final ActiveReadOnlyConnectionRegistry connectionRegistry;

    public PostgresExplainAdapter(
            @Qualifier("roDataSource") DataSource roDataSource, ExplainJsonParser explainJsonParser) {
        this.fallbackRoDataSource = roDataSource;
        this.explainJsonParser = explainJsonParser;
        this.connectionRegistry = null;
    }

    @Autowired
    public PostgresExplainAdapter(
            @Qualifier("roDataSource") DataSource roDataSource,
            ExplainJsonParser explainJsonParser,
            ActiveReadOnlyConnectionRegistry connectionRegistry) {
        this.fallbackRoDataSource = roDataSource;
        this.explainJsonParser = explainJsonParser;
        this.connectionRegistry = connectionRegistry;
    }

    @Override
    public ExplainAnalysis executeExplainAndSample(String validatedSql) {
        DataSource activeDs = connectionRegistry != null ? connectionRegistry.activeDataSource() : fallbackRoDataSource;
        String activeSchema = connectionRegistry != null ? connectionRegistry.activeSchema() : "ql_sandbox";
        try (Connection conn = activeDs.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            conn.setReadOnly(true);
            try {
                try (Statement st = conn.createStatement()) {
                    st.execute("SET TRANSACTION READ ONLY");
                    st.execute("SET LOCAL statement_timeout = '5000ms'");
                    String safeSchema = activeSchema.replaceAll("[^a-zA-Z0-9_]", "");
                    if (!safeSchema.isBlank()) {
                        st.execute("SET LOCAL search_path TO \"" + safeSchema + "\", public");
                    }
                }

                String rawPlanJson = fetchExplainJson(conn, validatedSql);
                ExplainJsonParser.ParsedExplain parsed = explainJsonParser.parse(rawPlanJson);
                QueryGrid grid = fetchSampleRows(conn, validatedSql);

                return new ExplainAnalysis(
                        validatedSql, parsed.summary(), parsed.planTree(), rawPlanJson, grid, List.of());
            } finally {
                try {
                    conn.rollback();
                } catch (Exception ignored) {
                    // Best-effort cleanup of read-only transaction
                }
                try {
                    conn.setAutoCommit(originalAutoCommit);
                } catch (Exception ignored) {
                    // Pool will reset connection if needed
                }
            }
        } catch (SqlExecutionException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new SqlExecutionException("Error ejecutando EXPLAIN en PostgreSQL: " + ex.getMessage(), ex);
        }
    }

    private String fetchExplainJson(Connection conn, String validatedSql) throws Exception {
        String explainSql = "EXPLAIN (ANALYZE, BUFFERS, COSTS, TIMING, FORMAT JSON) " + validatedSql;
        try (PreparedStatement ps = conn.prepareStatement(explainSql);
                ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) {
                throw new SqlExecutionException("PostgreSQL no devolvió filas para EXPLAIN JSON.");
            }
            return rs.getString(1);
        }
    }

    private QueryGrid fetchSampleRows(Connection conn, String validatedSql) throws Exception {
        String wrappedSql = "SELECT * FROM (" + validatedSql + ") AS ql_sample LIMIT " + (MAX_SAMPLE_ROWS + 1);
        try (PreparedStatement ps = conn.prepareStatement(wrappedSql);
                ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            int colCount = meta.getColumnCount();
            List<String> columns = new ArrayList<>(colCount);
            for (int c = 1; c <= colCount; c++) {
                columns.add(meta.getColumnLabel(c));
            }

            List<Map<String, Object>> rows = new ArrayList<>();
            boolean truncated = false;
            while (rs.next()) {
                if (rows.size() >= MAX_SAMPLE_ROWS) {
                    truncated = true;
                    break;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                for (int c = 1; c <= colCount; c++) {
                    Object val = rs.getObject(c);
                    row.put(columns.get(c - 1), val == null ? null : normalizeValue(val));
                }
                rows.add(row);
            }
            return new QueryGrid(List.copyOf(columns), List.copyOf(rows), rows.size(), truncated);
        }
    }

    private static Object normalizeValue(Object val) {
        if (val instanceof Number || val instanceof Boolean || val instanceof String) {
            return val;
        }
        return val.toString();
    }
}
