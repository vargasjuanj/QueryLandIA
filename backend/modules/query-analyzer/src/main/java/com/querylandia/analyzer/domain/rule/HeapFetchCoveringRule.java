package com.querylandia.analyzer.domain.rule;

import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.DiagnosticFindingDto;
import com.querylandia.contracts.IndexMethod;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * PG-R04: Detects Heap jumps eligible for INCLUDE covering indexes and Visibility Map heap fetches.
 */
public class HeapFetchCoveringRule implements DiagnosticRuleStrategy {

    @Override
    public List<DiagnosticFindingDto> evaluate(RuleEvaluationContext context) {
        List<DiagnosticFindingDto> findings = new ArrayList<>();
        String sql = context.sql() == null ? "" : context.sql();
        String lowerSql = sql.toLowerCase(Locale.ROOT);

        for (ExplainNode node : context.allNodes()) {
            boolean isHeapJumpingScan =
                    "Index Scan".equals(node.nodeType()) || "Bitmap Heap Scan".equals(node.nodeType());
            if (isHeapJumpingScan
                    && node.totalBlocks() >= 8
                    && node.relationName() != null
                    && !lowerSql.contains("select *")) {
                Set<String> tableCols = SchemaPredicateHelper.columnsForTable(node.relationName(), context.schema());
                List<String> keyCols = SchemaPredicateHelper.extractIndexCondColumns(node, tableCols);
                List<String> extraCols = SchemaPredicateHelper.extractProjectedColumns(sql, tableCols, keyCols);
                if (!keyCols.isEmpty() && !extraCols.isEmpty()) {
                    findings.add(new DiagnosticFindingDto(
                            "PG-R04",
                            "HIGH",
                            node.nodeType() + " en '" + node.relationName()
                                    + "' salta al Heap (candidato a Index Only Scan)",
                            node.nodeType()
                                    + " consumió "
                                    + node.totalBlocks()
                                    + " bloques accediendo al Heap para proyectar columnas extra ("
                                    + String.join(", ", extraCols)
                                    + ").",
                            "Las columnas del SELECT que no están en la clave obligan a PostgreSQL a ir de las hojas del índice a la tabla (Heap) por cada fila.",
                            "Evaluar un índice cubriente con INCLUDE (" + String.join(", ", extraCols)
                                    + ") para habilitar Index Only Scan.",
                            new CreateIndexRequest(
                                    node.relationName(), keyCols, extraCols, null, null, IndexMethod.BTREE),
                            null));
                } else if (node.totalBlocks() >= 20) {
                    findings.add(new DiagnosticFindingDto(
                            "PG-R04",
                            "MEDIUM",
                            node.nodeType() + " en '" + node.relationName() + "' salta al Heap",
                            node.nodeType()
                                    + " leyó "
                                    + node.totalBlocks()
                                    + " bloques para recuperar columnas fuera del índice.",
                            "Cuando el índice no incluye las columnas del SELECT, el motor debe visitar el Heap por cada fila.",
                            "Si repetís esta consulta, evaluá un índice con INCLUDE (...) para cubrir las columnas que pide el SELECT.",
                            null,
                            null));
                }
            }

            if ("Index Only Scan".equals(node.nodeType()) && node.heapFetches() > 0) {
                findings.add(new DiagnosticFindingDto(
                        "PG-R04",
                        "LOW",
                        "Index Only Scan realizó " + node.heapFetches() + " Heap Fetches",
                        "Heap Fetches = " + node.heapFetches() + " (páginas no marcadas all-visible).",
                        "Cuando el Visibility Map está sucio tras cargas/updates, PostgreSQL consulta el Heap para verificar visibilidad MVCC.",
                        "Ejecutar VACUUM ANALYZE sobre la tabla para limpiar el Visibility Map.",
                        null,
                        null));
            }
        }
        return findings;
    }
}
