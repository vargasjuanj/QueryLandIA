package com.querylandia.analyzer.domain.rule;

import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.DiagnosticFindingDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * PG-R03: Detects high post-index Filter discard or Bitmap Heap Scans caused by inverted leftmost index prefix.
 */
public class FilterAfterIndexRule implements DiagnosticRuleStrategy {

    @Override
    public List<DiagnosticFindingDto> evaluate(RuleEvaluationContext context) {
        List<DiagnosticFindingDto> findings = new ArrayList<>();
        String lowerSql = context.sql() == null ? "" : context.sql().toLowerCase(Locale.ROOT);
        for (ExplainNode node : context.allNodes()) {
            boolean isIndexBased = "Index Scan".equals(node.nodeType())
                    || "Index Only Scan".equals(node.nodeType())
                    || "Bitmap Heap Scan".equals(node.nodeType());
            if (!isIndexBased) {
                continue;
            }
            long evaluated = node.actualRows() + node.rowsRemovedByFilter();
            double ratio = evaluated > 0 ? (node.rowsRemovedByFilter() * 100.0) / evaluated : 0.0;
            String childIdx = resolveIndexName(node);
            String leadingCol =
                    SchemaPredicateHelper.extractLeadingIndexColumn(node.relationName(), childIdx, context.schema());
            boolean missingLeadingPrefix = "Bitmap Heap Scan".equals(node.nodeType())
                    && leadingCol != null
                    && !Pattern.compile("\\b" + Pattern.quote(leadingCol) + "\\b")
                            .matcher(lowerSql)
                            .find();

            if ((node.rowsRemovedByFilter() > 0 && ratio >= 50.0) || missingLeadingPrefix) {
                CreateIndexRequest suggested =
                        SchemaPredicateHelper.inferGenericIndex(context.sql(), node, context.schema());
                findings.add(new DiagnosticFindingDto(
                        "PG-R03",
                        missingLeadingPrefix ? "HIGH" : "MEDIUM",
                        missingLeadingPrefix
                                ? "Prefijo izquierdo perdido en índice '" + childIdx + "'"
                                : "Descarte alto tras índice en " + node.nodeType(),
                        String.format(
                                Locale.ROOT,
                                "El nodo descartó %d filas (%.1f%%) con Filter: %s.",
                                node.rowsRemovedByFilter(),
                                ratio,
                                node.filter()),
                        missingLeadingPrefix
                                ? "El índice empieza por '" + leadingCol
                                        + "', pero la consulta no filtra por esa columna líder y obliga a recorrer Bitmap Index + Heap."
                                : "El índice redujo parte del árbol mediante Index Cond, pero faltó al menos una columna selectiva dentro de la clave líder.",
                        "Alinear un índice compuesto poniendo igualdades líderes primero y rango/ORDER BY después.",
                        suggested,
                        null));
            }
        }
        return findings;
    }

    private static String resolveIndexName(ExplainNode node) {
        if (node.children() != null) {
            for (ExplainNode child : node.children()) {
                if (child.indexName() != null && !child.indexName().isBlank()) {
                    return child.indexName();
                }
            }
        }
        return node.indexName() == null ? "" : node.indexName();
    }
}
