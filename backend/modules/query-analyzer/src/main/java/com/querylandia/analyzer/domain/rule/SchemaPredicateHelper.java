package com.querylandia.analyzer.domain.rule;

import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.IndexInfoDto;
import com.querylandia.contracts.IndexMethod;
import com.querylandia.contracts.TableSchemaDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared pure helper for schema-aware E-R-S index inference without coupling rules to fixed tables.
 */
final class SchemaPredicateHelper {

    private static final int MAX_KEY_COLS = 3;
    private static final int MAX_INCLUDE_COLS = 4;
    private static final Set<String> SQL_KEYWORDS = Set.of(
            "select",
            "from",
            "where",
            "and",
            "or",
            "not",
            "null",
            "true",
            "false",
            "is",
            "in",
            "like",
            "between",
            "case",
            "when",
            "then",
            "else",
            "end",
            "as",
            "asc",
            "desc",
            "limit",
            "offset",
            "fetch",
            "order",
            "group",
            "having",
            "join",
            "on",
            "inner",
            "left",
            "right",
            "extract",
            "year",
            "month",
            "day",
            "date_trunc");

    private static final Pattern EQ_COL =
            Pattern.compile("\\b(?:[a-z_][a-z0-9_]*\\.)?([a-z_][a-z0-9_]*)\\s*=", Pattern.CASE_INSENSITIVE);
    private static final Pattern RANGE_COL = Pattern.compile(
            "\\b(?:[a-z_][a-z0-9_]*\\.)?([a-z_][a-z0-9_]*)\\s*(?:>=|<=|>|<|BETWEEN\\b)", Pattern.CASE_INSENSITIVE);
    private static final Pattern ORDER_BY_BLOCK = Pattern.compile(
            "\\bORDER\\s+BY\\s+([\\s\\S]+?)(?:\\bLIMIT\\b|\\bOFFSET\\b|\\bFETCH\\b|;|$)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SELECT_PROJ = Pattern.compile(
            "^\\s*(?:WITH[\\s\\S]+?\\)\\s*)?SELECT\\s+(?:DISTINCT\\s+)?([\\s\\S]+?)\\bFROM\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BTREE_KEYS =
            Pattern.compile("USING\\s+btree\\s*\\(([^)]+)\\)", Pattern.CASE_INSENSITIVE);

    private SchemaPredicateHelper() {}

    static Set<String> columnsForTable(String tableName, List<TableSchemaDto> schema) {
        if (tableName == null || tableName.isBlank() || schema == null || schema.isEmpty()) {
            return Set.of();
        }
        Set<String> cols = new LinkedHashSet<>();
        for (TableSchemaDto table : schema) {
            if (tableName.equalsIgnoreCase(table.tableName()) && table.columns() != null) {
                table.columns().forEach(c -> {
                    if (c.name() != null && !c.name().isBlank()) {
                        cols.add(c.name().toLowerCase(Locale.ROOT));
                    }
                });
            }
        }
        return Set.copyOf(cols);
    }

    static CreateIndexRequest inferGenericIndex(String sql, ExplainNode node, List<TableSchemaDto> schema) {
        if (node == null || node.relationName() == null || node.relationName().isBlank()) {
            return null;
        }
        String table = node.relationName().trim();
        Set<String> tableCols = columnsForTable(table, schema);
        String filter = node.filter() == null ? "" : node.filter();
        String wherePart = extractWhereClause(sql);

        Map<String, String> orderedKeys = new LinkedHashMap<>();

        // 1. Equality predicates (E) — inspect node filter first, then WHERE
        collectColumns(filter, EQ_COL, tableCols, false, orderedKeys);
        if (!tableCols.isEmpty()) {
            collectColumns(wherePart, EQ_COL, tableCols, false, orderedKeys);
        }

        // 2. Range predicates (R)
        collectColumns(filter, RANGE_COL, tableCols, false, orderedKeys);
        if (!tableCols.isEmpty()) {
            collectColumns(wherePart, RANGE_COL, tableCols, false, orderedKeys);
        }

        // 3. ORDER BY direction alignment (S) when table schema confirms column ownership (or single-table filter)
        if (sql != null && !sql.isBlank()) {
            Matcher om = ORDER_BY_BLOCK.matcher(sql);
            if (om.find()) {
                for (String token : om.group(1).split(",")) {
                    if (orderedKeys.size() >= MAX_KEY_COLS) {
                        break;
                    }
                    String trimmed = token.trim().toLowerCase(Locale.ROOT);
                    if (trimmed.isEmpty()) {
                        continue;
                    }
                    boolean desc = trimmed.matches(".*\\bdesc\\b.*");
                    String rawCol = trimmed.replaceAll("\\b(asc|desc|nulls|first|last)\\b", "")
                            .trim();
                    int dot = rawCol.lastIndexOf('.');
                    if (dot >= 0 && dot + 1 < rawCol.length()) {
                        rawCol = rawCol.substring(dot + 1);
                    }
                    rawCol = rawCol.replace("\"", "").trim();
                    if (!isAllowedColumn(rawCol, tableCols, !tableCols.isEmpty() || !hasJoin(sql))) {
                        continue;
                    }
                    String formatted = desc ? rawCol + ":desc" : rawCol;
                    // Upgrade existing range key with :desc if needed without duplicating
                    orderedKeys.putIfAbsent(rawCol, formatted);
                    if (desc && rawCol.equals(orderedKeys.get(rawCol))) {
                        orderedKeys.put(rawCol, formatted);
                    }
                }
            }
        }

        if (orderedKeys.isEmpty()) {
            return null;
        }
        return new CreateIndexRequest(
                table, List.copyOf(orderedKeys.values()), List.of(), null, null, IndexMethod.BTREE);
    }

    static String extractLeadingIndexColumn(String tableName, String indexName, List<TableSchemaDto> schema) {
        if (indexName == null || indexName.isBlank() || schema == null || schema.isEmpty()) {
            return null;
        }
        for (TableSchemaDto table : schema) {
            if (tableName != null && !tableName.equalsIgnoreCase(table.tableName())) {
                continue;
            }
            for (IndexInfoDto idx : table.indexes()) {
                if (!indexName.equalsIgnoreCase(idx.indexName()) || idx.definition() == null) {
                    continue;
                }
                Matcher m = BTREE_KEYS.matcher(idx.definition());
                if (m.find()) {
                    String firstPart = m.group(1).split(",")[0].trim().toLowerCase(Locale.ROOT);
                    return firstPart.replace("\"", "").split("\\s+")[0];
                }
            }
        }
        return null;
    }

    static List<String> extractIndexCondColumns(ExplainNode node, Set<String> tableCols) {
        String cond = node.indexCond();
        if ((cond == null || cond.isBlank()) && node.children() != null) {
            cond = node.children().stream()
                    .map(ExplainNode::indexCond)
                    .filter(c -> c != null && !c.isBlank())
                    .findFirst()
                    .orElse("");
        }
        if (cond == null || cond.isBlank()) {
            return List.of();
        }
        Map<String, String> found = new LinkedHashMap<>();
        collectColumns(cond, EQ_COL, tableCols, false, found);
        collectColumns(cond, RANGE_COL, tableCols, false, found);
        return List.copyOf(found.keySet());
    }

    static List<String> extractProjectedColumns(String sql, Set<String> tableCols, List<String> keyCols) {
        if (sql == null || sql.isBlank() || tableCols.isEmpty()) {
            return List.of();
        }
        Matcher m = SELECT_PROJ.matcher(sql);
        if (!m.find()) {
            return List.of();
        }
        String projection = m.group(1).trim();
        if (projection.contains("*")) {
            return List.of();
        }
        Set<String> keySet = new LinkedHashSet<>();
        for (String k : keyCols) {
            keySet.add(k.split(":")[0].toLowerCase(Locale.ROOT));
        }
        List<String> extras = new ArrayList<>();
        for (String item : projection.split(",")) {
            if (extras.size() >= MAX_INCLUDE_COLS) {
                break;
            }
            String token = item.trim().toLowerCase(Locale.ROOT);
            // Strip "AS alias"
            token = token.replaceAll("\\s+as\\s+[a-z_][a-z0-9_]*$", "").trim();
            // Skip aggregate/function expressions for INCLUDE safety
            if (token.contains("(") || token.contains(" ")) {
                continue;
            }
            int dot = token.lastIndexOf('.');
            if (dot >= 0 && dot + 1 < token.length()) {
                token = token.substring(dot + 1);
            }
            token = token.replace("\"", "").trim();
            if (tableCols.contains(token) && !keySet.contains(token) && !extras.contains(token)) {
                extras.add(token);
            }
        }
        return List.copyOf(extras);
    }

    private static void collectColumns(
            String text, Pattern pattern, Set<String> tableCols, boolean includeUnverified, Map<String, String> out) {
        if (text == null || text.isBlank() || out.size() >= MAX_KEY_COLS) {
            return;
        }
        Matcher m = pattern.matcher(text);
        while (m.find() && out.size() < MAX_KEY_COLS) {
            String col = m.group(1).toLowerCase(Locale.ROOT);
            if (isAllowedColumn(col, tableCols, includeUnverified || tableCols.isEmpty())) {
                out.putIfAbsent(col, col);
            }
        }
    }

    private static boolean isAllowedColumn(String col, Set<String> tableCols, boolean allowWhenSchemaEmpty) {
        if (col == null || col.isBlank() || SQL_KEYWORDS.contains(col)) {
            return false;
        }
        if (!tableCols.isEmpty()) {
            return tableCols.contains(col);
        }
        return allowWhenSchemaEmpty && col.matches("^[a-z_][a-z0-9_]*$");
    }

    private static String extractWhereClause(String sql) {
        if (sql == null) {
            return "";
        }
        String lower = sql.toLowerCase(Locale.ROOT);
        int idx = lower.indexOf("where");
        if (idx < 0) {
            return "";
        }
        String tail = sql.substring(idx + 5);
        String tailLower = tail.toLowerCase(Locale.ROOT);
        int cut = tail.length();
        for (String stopper : List.of("group by", "having", "order by", "limit", "offset", "fetch")) {
            int pos = tailLower.indexOf(stopper);
            if (pos >= 0 && pos < cut) {
                cut = pos;
            }
        }
        return tail.substring(0, cut);
    }

    private static boolean hasJoin(String sql) {
        return sql != null && sql.toLowerCase(Locale.ROOT).contains(" join ");
    }
}
