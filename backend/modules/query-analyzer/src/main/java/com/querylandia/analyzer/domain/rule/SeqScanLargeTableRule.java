package com.querylandia.analyzer.domain.rule;

import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.DiagnosticFindingDto;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * PG-R02: Detects full sequential scans on non-trivial tables and proposes a generic E-R-S index candidate.
 */
public class SeqScanLargeTableRule implements DiagnosticRuleStrategy {

    private static final Pattern EXTRACT_CALL =
            Pattern.compile("WHERE[\\s\\S]*\\b(EXTRACT|DATE_TRUNC)\\s*\\(", Pattern.CASE_INSENSITIVE);

    @Override
    public List<DiagnosticFindingDto> evaluate(RuleEvaluationContext context) {
        if (context.sql() != null && EXTRACT_CALL.matcher(context.sql()).find()) {
            // Non-SARGable date function is already flagged by PG-R01; suggest fixing SQL before indexing.
            return List.of();
        }
        List<DiagnosticFindingDto> findings = new ArrayList<>();
        for (ExplainNode node : context.allNodes()) {
            if (!"Seq Scan".equals(node.nodeType())) {
                continue;
            }
            if (node.totalBlocks() < 50 && node.rowsRemovedByFilter() < 500) {
                continue;
            }

            CreateIndexRequest suggested =
                    SchemaPredicateHelper.inferGenericIndex(context.sql(), node, context.schema());
            findings.add(new DiagnosticFindingDto(
                    "PG-R02",
                    "HIGH",
                    "Full Seq Scan en tabla '" + node.relationName() + "'",
                    "Seq Scan leyó "
                            + node.totalBlocks()
                            + " bloques y descartó "
                            + node.rowsRemovedByFilter()
                            + " filas en Filter.",
                    "PostgreSQL barrió todas las páginas del Heap porque ningún índice utilizable cubrió los predicados líderes del WHERE.",
                    "Crear un índice B-Tree alineado con columnas de igualdad primero y rango/ORDER BY después.",
                    suggested,
                    null));
        }
        return findings;
    }
}
