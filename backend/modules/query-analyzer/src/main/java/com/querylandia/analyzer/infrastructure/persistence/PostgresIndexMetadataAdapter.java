package com.querylandia.analyzer.infrastructure.persistence;

import com.querylandia.analyzer.application.port.out.IndexMetadataPort;
import com.querylandia.analyzer.domain.model.IndexStatsSnapshot;
import com.querylandia.analyzer.domain.model.PhysicalBTreeSnapshot;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads physical B+Tree pages via pageinspect SECURITY DEFINER when available, falling back cleanly to pg_indexes/pg_stats.
 */
@Component
public class PostgresIndexMetadataAdapter implements IndexMetadataPort {

    private static final Pattern PARENS_LIST = Pattern.compile("\\(([^()]+)\\)");
    private static final Pattern INCLUDE_LIST = Pattern.compile("INCLUDE\\s*\\(([^()]+)\\)", Pattern.CASE_INSENSITIVE);
    private static final Pattern WHERE_PREDICATE = Pattern.compile("\\bWHERE\\s+(.+)$", Pattern.CASE_INSENSITIVE);

    private final DataSource fallbackRoDataSource;
    private final ActiveReadOnlyConnectionRegistry connectionRegistry;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public PostgresIndexMetadataAdapter(@Qualifier("roDataSource") DataSource roDataSource) {
        this.fallbackRoDataSource = roDataSource;
        this.connectionRegistry = null;
    }

    @Autowired
    public PostgresIndexMetadataAdapter(
            @Qualifier("roDataSource") DataSource roDataSource, ActiveReadOnlyConnectionRegistry connectionRegistry) {
        this.fallbackRoDataSource = roDataSource;
        this.connectionRegistry = connectionRegistry;
    }

    @Override
    public IndexStatsSnapshot loadIndexStats(String tableName, String preferredIndexName) {
        DataSource activeDs = connectionRegistry != null ? connectionRegistry.activeDataSource() : fallbackRoDataSource;
        String activeSchema = connectionRegistry != null ? connectionRegistry.activeSchema() : "ql_sandbox";
        String requestedTable = (tableName == null || tableName.isBlank())
                ? null
                : tableName.trim().toLowerCase(Locale.ROOT);
        try (Connection conn = activeDs.getConnection()) {
            String safeTable = requestedTable != null ? requestedTable : fetchFirstTable(conn, activeSchema);
            if (safeTable == null) {
                return emptySnapshot("", preferredIndexName);
            }

            TableStats tableStats = fetchTableStats(conn, activeSchema, safeTable);
            List<IndexDefRow> indexes = fetchIndexes(conn, activeSchema, safeTable);
            List<String> availableNames =
                    indexes.stream().map(IndexDefRow::name).toList();

            IndexDefRow selected = selectIndex(indexes, preferredIndexName);
            List<String> keyCols = selected == null ? List.of() : parseKeyColumns(selected.def());
            List<String> includeCols = selected == null ? List.of() : parseIncludeColumns(selected.def());
            String partialPred = selected == null ? null : parseWherePredicate(selected.def());

            String leadCol = keyCols.isEmpty() ? fetchFirstColumn(conn, activeSchema, safeTable) : keyCols.getFirst();
            ColumnStats colStats = leadCol == null
                    ? new ColumnStats(0.0, 0.0, List.of())
                    : fetchColumnStats(conn, activeSchema, safeTable, leadCol);
            PhysicalBTreeSnapshot physical =
                    selected != null ? fetchPhysicalSnapshot(conn, activeSchema, selected.name()) : null;

            return new IndexStatsSnapshot(
                    safeTable,
                    selected != null ? selected.name() : null,
                    keyCols,
                    includeCols,
                    partialPred,
                    tableStats.heapPages(),
                    tableStats.estimatedRows(),
                    colStats.correlation(),
                    colStats.nDistinct(),
                    colStats.samples(),
                    availableNames,
                    physical);
        } catch (Exception ex) {
            return emptySnapshot(requestedTable == null ? "" : requestedTable, preferredIndexName);
        }
    }

    private PhysicalBTreeSnapshot fetchPhysicalSnapshot(Connection conn, String schema, String indexName) {
        String sql = "SELECT btree_inspect.read_btree_pages(?, ?)::text";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, indexName);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                String rawJson = rs.getString(1);
                if (rawJson == null || rawJson.isBlank()) {
                    return null;
                }
                return parsePhysicalJson(rawJson);
            }
        } catch (Exception ignored) {
            // External DBs or restricted environments without pageinspect degrade gracefully to pg_stats
            return null;
        }
    }

    private PhysicalBTreeSnapshot parsePhysicalJson(String rawJson) {
        JsonNode rootNode = jsonMapper.readTree(rawJson);
        if (rootNode == null || rootNode.isNull()) {
            return null;
        }
        String source = rootNode.path("source").asString("PAGEINSPECT");
        int rootBlock = rootNode.path("rootBlock").asInt(0);
        int treeHeight = Math.max(1, rootNode.path("treeHeight").asInt(1));
        int totalPages = rootNode.path("totalIndexPages").asInt(0);
        PhysicalBTreeSnapshot.PhysicalPage root = parsePage(rootNode.path("root"));
        List<PhysicalBTreeSnapshot.PhysicalPage> branches = parsePageList(rootNode.path("branches"));
        List<PhysicalBTreeSnapshot.PhysicalPage> leaves = parsePageList(rootNode.path("leaves"));
        return new PhysicalBTreeSnapshot(source, rootBlock, treeHeight, totalPages, root, branches, leaves);
    }

    private static List<PhysicalBTreeSnapshot.PhysicalPage> parsePageList(JsonNode arr) {
        if (arr == null || !arr.isArray()) {
            return List.of();
        }
        List<PhysicalBTreeSnapshot.PhysicalPage> pages = new ArrayList<>();
        for (JsonNode n : arr) {
            PhysicalBTreeSnapshot.PhysicalPage page = parsePage(n);
            if (page != null) {
                pages.add(page);
            }
        }
        return List.copyOf(pages);
    }

    private static PhysicalBTreeSnapshot.PhysicalPage parsePage(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull() || !n.isObject()) {
            return null;
        }
        List<String> keys = new ArrayList<>();
        JsonNode keysNode = n.path("keys");
        if (keysNode.isArray()) {
            for (JsonNode k : keysNode) {
                String v = k.asString("").trim();
                if (!v.isEmpty()) {
                    keys.add(v);
                }
            }
        }
        String sampleTid =
                n.path("sampleTid").isNull() ? null : n.path("sampleTid").asString(null);
        return new PhysicalBTreeSnapshot.PhysicalPage(
                n.path("blockNumber").asInt(0),
                n.path("level").asInt(0),
                n.path("liveItems").asInt(0),
                n.path("deadItems").asInt(0),
                n.path("freeSize").asInt(0),
                n.path("nextBlock").asInt(0),
                sampleTid,
                keys);
    }

    private IndexDefRow selectIndex(List<IndexDefRow> indexes, String preferredIndexName) {
        if (indexes.isEmpty()) {
            return null;
        }
        if (preferredIndexName != null && !preferredIndexName.isBlank()) {
            for (IndexDefRow row : indexes) {
                if (row.name().equalsIgnoreCase(preferredIndexName.trim())) {
                    return row;
                }
            }
        }
        for (IndexDefRow row : indexes) {
            if (row.name().startsWith("idx_ql_exp_")) {
                return row;
            }
        }
        return indexes.getFirst();
    }

    private TableStats fetchTableStats(Connection conn, String schema, String tableName) throws Exception {
        String sql = """
                SELECT GREATEST(0, c.reltuples::bigint) AS est_rows, c.relpages
                FROM pg_class c
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = ? AND c.relname = ? AND c.relkind IN ('r', 'p')""";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new TableStats(rs.getLong("est_rows"), rs.getLong("relpages"));
                }
            }
        }
        return new TableStats(0L, 0L);
    }

    private List<IndexDefRow> fetchIndexes(Connection conn, String schema, String tableName) throws Exception {
        String sql = """
                SELECT indexname, indexdef
                FROM pg_indexes
                WHERE schemaname = ? AND tablename = ?
                ORDER BY CASE WHEN indexname LIKE 'idx_ql_exp_%' THEN 0 ELSE 1 END, indexname""";
        List<IndexDefRow> rows = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new IndexDefRow(rs.getString("indexname"), rs.getString("indexdef")));
                }
            }
        }
        return rows;
    }

    private ColumnStats fetchColumnStats(Connection conn, String schema, String tableName, String colName)
            throws Exception {
        String sql = """
                SELECT correlation, n_distinct, histogram_bounds::text AS hist, most_common_vals::text AS mcv
                FROM pg_stats
                WHERE schemaname = ? AND tablename = ? AND attname = ?""";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, tableName);
            ps.setString(3, colName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    double corr = rs.getDouble("correlation");
                    double nDist = rs.getDouble("n_distinct");
                    List<String> hist = parsePgArrayText(rs.getString("hist"));
                    List<String> mcv = parsePgArrayText(rs.getString("mcv"));
                    List<String> chosen = !hist.isEmpty() ? hist : mcv;
                    return new ColumnStats(corr, nDist, chosen);
                }
            }
        }
        return new ColumnStats(0.0, 0.0, List.of());
    }

    private String fetchFirstTable(Connection conn, String schema) throws Exception {
        String sql = """
                SELECT c.relname
                FROM pg_class c
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = ? AND c.relkind IN ('r', 'p')
                ORDER BY c.reltuples DESC, c.relname
                LIMIT 1""";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("relname");
                }
            }
        }
        return null;
    }

    private String fetchFirstColumn(Connection conn, String schema, String tableName) throws Exception {
        String sql = """
                SELECT column_name
                FROM information_schema.columns
                WHERE table_schema = ? AND table_name = ?
                ORDER BY ordinal_position
                LIMIT 1""";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("column_name");
                }
            }
        }
        return null;
    }

    private static IndexStatsSnapshot emptySnapshot(String tableName, String preferredIndexName) {
        return new IndexStatsSnapshot(
                tableName,
                preferredIndexName,
                List.of(),
                List.of(),
                null,
                0L,
                0L,
                0.0,
                0.0,
                List.of(),
                List.of(),
                null);
    }

    static List<String> parseKeyColumns(String indexDef) {
        if (indexDef == null) {
            return List.of();
        }
        String withoutInclude = INCLUDE_LIST.matcher(indexDef).replaceAll("");
        Matcher m = PARENS_LIST.matcher(withoutInclude);
        if (!m.find()) {
            return List.of();
        }
        return splitColumnList(m.group(1));
    }

    static List<String> parseIncludeColumns(String indexDef) {
        if (indexDef == null) {
            return List.of();
        }
        Matcher m = INCLUDE_LIST.matcher(indexDef);
        if (!m.find()) {
            return List.of();
        }
        return splitColumnList(m.group(1));
    }

    static String parseWherePredicate(String indexDef) {
        if (indexDef == null) {
            return null;
        }
        Matcher m = WHERE_PREDICATE.matcher(indexDef);
        return m.find() ? m.group(1).trim() : null;
    }

    private static List<String> splitColumnList(String raw) {
        String[] parts = raw.split(",");
        List<String> cols = new ArrayList<>();
        for (String part : parts) {
            String token = part.trim().split("\\s+")[0].replace("\"", "");
            if (!token.isBlank()) {
                cols.add(token);
            }
        }
        return List.copyOf(cols);
    }

    static List<String> parsePgArrayText(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        String s = raw.trim();
        if (s.startsWith("{") && s.endsWith("}")) {
            s = s.substring(1, s.length() - 1);
        }
        if (s.isBlank()) {
            return List.of();
        }
        List<String> items = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' && (i == 0 || s.charAt(i - 1) != '\\')) {
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                items.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            items.add(current.toString().trim());
        }
        return List.copyOf(items);
    }

    private record TableStats(long estimatedRows, long heapPages) {}

    private record IndexDefRow(String name, String def) {}

    private record ColumnStats(double correlation, double nDistinct, List<String> samples) {}
}
