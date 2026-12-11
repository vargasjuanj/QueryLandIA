package com.querylandia.analyzer.infrastructure.persistence;

import com.querylandia.analyzer.application.port.out.SchemaMetadataPort;
import com.querylandia.analyzer.domain.exception.SqlExecutionException;
import com.querylandia.contracts.ColumnSchemaDto;
import com.querylandia.contracts.IndexInfoDto;
import com.querylandia.contracts.TableSchemaDto;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

@Component
public class PostgresSchemaAdapter implements SchemaMetadataPort {

    private final DataSource fallbackRoDataSource;
    private final ActiveReadOnlyConnectionRegistry connectionRegistry;

    public PostgresSchemaAdapter(@Qualifier("roDataSource") DataSource roDataSource) {
        this.fallbackRoDataSource = roDataSource;
        this.connectionRegistry = null;
    }

    @Autowired
    public PostgresSchemaAdapter(
            @Qualifier("roDataSource") DataSource roDataSource, ActiveReadOnlyConnectionRegistry connectionRegistry) {
        this.fallbackRoDataSource = roDataSource;
        this.connectionRegistry = connectionRegistry;
    }

    private DataSource activeDs() {
        return connectionRegistry != null ? connectionRegistry.activeDataSource() : fallbackRoDataSource;
    }

    private String activeSchema() {
        return connectionRegistry != null ? connectionRegistry.activeSchema() : "ql_sandbox";
    }

    @Override
    public List<TableSchemaDto> loadSandboxSchema() {
        String schema = activeSchema();
        try (Connection conn = activeDs().getConnection()) {
            Map<String, TableStats> tableStats = fetchTableStats(conn, schema);
            Map<String, List<ColumnSchemaDto>> colsByTable = fetchColumns(conn, schema);
            Map<String, List<IndexInfoDto>> idxByTable = fetchIndexes(conn, schema);

            List<TableSchemaDto> result = new ArrayList<>();
            for (String table : tableStats.keySet()) {
                TableStats st = tableStats.get(table);
                result.add(new TableSchemaDto(
                        schema,
                        table,
                        st.relTuples(),
                        st.relPages(),
                        List.copyOf(colsByTable.getOrDefault(table, List.of())),
                        List.copyOf(idxByTable.getOrDefault(table, List.of())),
                        st.tableSizeBytes()));
            }
            return List.copyOf(result);
        } catch (Exception ex) {
            throw new SqlExecutionException("Error leyendo catálogo " + schema + ": " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean isPostgresReachable() {
        try (Connection conn = activeDs().getConnection();
                PreparedStatement ps = conn.prepareStatement("SELECT 1");
                ResultSet rs = ps.executeQuery()) {
            return rs.next();
        } catch (Exception ex) {
            return false;
        }
    }

    private Map<String, TableStats> fetchTableStats(Connection conn, String schema) throws Exception {
        String sql = """
                SELECT c.relname,
                       GREATEST(0, c.reltuples::bigint) AS est_rows,
                       c.relpages,
                       pg_relation_size(c.oid) AS table_size_bytes
                FROM pg_class c
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = ? AND c.relkind IN ('r', 'p')
                ORDER BY c.relname""";
        Map<String, TableStats> map = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    map.put(
                            rs.getString("relname"),
                            new TableStats(
                                    rs.getLong("est_rows"), rs.getLong("relpages"), rs.getLong("table_size_bytes")));
                }
            }
        }
        return map;
    }

    private Map<String, List<ColumnSchemaDto>> fetchColumns(Connection conn, String schema) throws Exception {
        String sql = """
                SELECT table_name, column_name, data_type, is_nullable
                FROM information_schema.columns
                WHERE table_schema = ?
                ORDER BY table_name, ordinal_position""";
        Map<String, List<ColumnSchemaDto>> map = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    map.computeIfAbsent(rs.getString("table_name"), k -> new ArrayList<>())
                            .add(new ColumnSchemaDto(
                                    rs.getString("column_name"),
                                    rs.getString("data_type"),
                                    "YES".equalsIgnoreCase(rs.getString("is_nullable"))));
                }
            }
        }
        return map;
    }

    private Map<String, List<IndexInfoDto>> fetchIndexes(Connection conn, String schema) throws Exception {
        String sql = """
                SELECT schemaname,
                       tablename,
                       indexname,
                       indexdef,
                       COALESCE(pg_relation_size((quote_ident(schemaname) || '.' || quote_ident(indexname))::regclass), 0) AS size_bytes
                FROM pg_indexes
                WHERE schemaname = ?
                ORDER BY tablename, indexname""";
        Map<String, List<IndexInfoDto>> map = new LinkedHashMap<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String name = rs.getString("indexname");
                    map.computeIfAbsent(rs.getString("tablename"), k -> new ArrayList<>())
                            .add(new IndexInfoDto(
                                    name,
                                    rs.getString("tablename"),
                                    rs.getString("indexdef"),
                                    name != null && name.startsWith("idx_ql_exp_"),
                                    rs.getLong("size_bytes")));
                }
            }
        }
        return map;
    }

    private record TableStats(long relTuples, long relPages, long tableSizeBytes) {}
}
