package com.querylandia.analyzer.domain.rule;

import com.querylandia.contracts.DiagnosticFindingDto;
import com.querylandia.contracts.IndexInfoDto;
import com.querylandia.contracts.TableSchemaDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class OverIndexingDmlRule implements DiagnosticRuleStrategy {

    private static final int INDEX_THRESHOLD = 4;
    private static final Pattern INDEX_DEF_PATTERN = Pattern.compile(
            "USING\\s+btree\\s*\\(([^)]+)\\)(?:\\s+INCLUDE\\s*\\([^)]+\\))?(?:\\s+WHERE\\s+(.+))?$",
            Pattern.CASE_INSENSITIVE);

    @Override
    public List<DiagnosticFindingDto> evaluate(RuleEvaluationContext context) {
        List<DiagnosticFindingDto> findings = new ArrayList<>();
        if (context.schema() == null) {
            return findings;
        }
        String lowerSql = context.sql() == null ? "" : context.sql().toLowerCase(Locale.ROOT);
        java.util.Set<String> scannedTables = context.allNodes().stream()
                .map(n -> n.relationName())
                .filter(r -> r != null && !r.isBlank())
                .map(r -> r.toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());

        List<TableSchemaDto> scopedTables = context.schema().stream()
                .filter(t -> {
                    String tbl = t.tableName().toLowerCase(Locale.ROOT);
                    return lowerSql.isBlank()
                            || scannedTables.contains(tbl)
                            || Pattern.compile("\\b" + Pattern.quote(tbl) + "\\b")
                                    .matcher(lowerSql)
                                    .find();
                })
                .toList();
        if (scopedTables.isEmpty()) {
            scopedTables = context.schema();
        }

        for (TableSchemaDto table : scopedTables) {
            List<ParsedIndex> parsed = table.indexes().stream()
                    .map(OverIndexingDmlRule::parseBtreeIndex)
                    .filter(p -> p != null)
                    .toList();

            boolean foundRedundancy = false;
            for (int i = 0; i < parsed.size() && !foundRedundancy; i++) {
                ParsedIndex smaller = parsed.get(i);
                for (int j = 0; j < parsed.size(); j++) {
                    if (i == j) continue;
                    ParsedIndex larger = parsed.get(j);
                    if (isRedundantPrefix(smaller, larger)) {
                        foundRedundancy = true;
                        findings.add(new DiagnosticFindingDto(
                                "PG-R08",
                                "MEDIUM",
                                "Índice redundante por prefijo en '" + table.tableName() + "'",
                                smaller.name() + " (" + String.join(", ", smaller.keys()) + ") queda cubierto por "
                                        + larger.name() + " (" + String.join(", ", larger.keys()) + ").",
                                "Mantener un índice que es prefijo izquierdo exacto de otro B-Tree (sin diferencia de predicado WHERE) duplica costo DML y espacio en memoria sin aportar nueva selectividad.",
                                "Considerar eliminar " + smaller.name()
                                        + " si es experimental o consolidar con INCLUDE.",
                                null,
                                null));
                        break;
                    }
                }
            }

            if (table.indexes().size() >= INDEX_THRESHOLD) {
                findings.add(new DiagnosticFindingDto(
                        "PG-R08",
                        "LOW",
                        "Alerta de sobre-indexación DML en '" + table.tableName() + "'",
                        "La tabla posee " + table.indexes().size() + " índices activos.",
                        "Cada índice adicional acelera consultas específicas pero exige actualizar otro B-Tree en cada INSERT/UPDATE/DELETE y puede bloquear optimizaciones HOT.",
                        "Eliminar índices experimentales redundantes cuando termines la medición.",
                        null,
                        null));
            }
        }
        return findings;
    }

    private static boolean isRedundantPrefix(ParsedIndex candidate, ParsedIndex broader) {
        if (!candidate.whereClause().equalsIgnoreCase(broader.whereClause())) {
            return false;
        }
        if (candidate.keys().isEmpty()
                || candidate.keys().size() > broader.keys().size()) {
            return false;
        }
        for (int idx = 0; idx < candidate.keys().size(); idx++) {
            if (!candidate.keys().get(idx).equalsIgnoreCase(broader.keys().get(idx))) {
                return false;
            }
        }
        return true;
    }

    private static ParsedIndex parseBtreeIndex(IndexInfoDto info) {
        if (info.definition() == null || info.definition().isBlank()) {
            return null;
        }
        Matcher m = INDEX_DEF_PATTERN.matcher(info.definition().trim());
        if (!m.find()) {
            return null;
        }
        String rawCols = m.group(1);
        List<String> keys = new ArrayList<>();
        for (String part : rawCols.split(",")) {
            String normalized = part.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (!normalized.isBlank()) {
                keys.add(normalized);
            }
        }
        String whereClause = m.group(2) == null ? "" : m.group(2).trim();
        return new ParsedIndex(info.indexName(), keys, whereClause);
    }

    private record ParsedIndex(String name, List<String> keys, String whereClause) {}
}
