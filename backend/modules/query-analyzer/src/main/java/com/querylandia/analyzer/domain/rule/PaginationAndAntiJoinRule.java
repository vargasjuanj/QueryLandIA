package com.querylandia.analyzer.domain.rule;

import com.querylandia.contracts.DiagnosticFindingDto;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PG-R05 / PG-R06: Universally detects deep OFFSET pagination, COUNT(*)=0 anti-joins, and ROW_NUMBER() window sorts.
 */
public class PaginationAndAntiJoinRule implements DiagnosticRuleStrategy {

    private static final Pattern DEEP_OFFSET = Pattern.compile("\\bOFFSET\\s+(\\d+)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern COUNT_ZERO_SUBQUERY = Pattern.compile(
            "\\(\\s*SELECT\\s+COUNT\\s*\\(\\s*\\*\\s*\\)\\s+FROM\\s+[^)]+\\)\\s*=\\s*0",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ROW_NUMBER_WINDOW =
            Pattern.compile("\\bROW_NUMBER\\s*\\(\\s*\\)\\s*OVER\\b", Pattern.CASE_INSENSITIVE);

    @Override
    public List<DiagnosticFindingDto> evaluate(RuleEvaluationContext context) {
        String sql = context.sql();
        if (sql == null || sql.isBlank()) {
            return List.of();
        }
        List<DiagnosticFindingDto> findings = new ArrayList<>();

        Matcher offsetMatcher = DEEP_OFFSET.matcher(sql);
        if (offsetMatcher.find()) {
            long offset = Long.parseLong(offsetMatcher.group(1));
            if (offset >= 100) {
                findings.add(new DiagnosticFindingDto(
                        "PG-R05",
                        "HIGH",
                        "Paginación OFFSET profunda (" + offset + " filas descartadas)",
                        "El motor recorre y descarta "
                                + offset
                                + " registros leyendo "
                                + context.analysis().summary().totalSharedBlocks()
                                + " bloques antes de entregar 1 página.",
                        "OFFSET escala linealmente según la profundidad de página. La paginación Keyset busca directo desde el último cursor visto.",
                        "Reemplazar OFFSET grande por filtro Keyset usando la última tupla ordenada (WHERE (col_orden, pk) < (último_valor, último_pk)) con un índice en ese orden.",
                        null,
                        null));
            }
        }

        if (COUNT_ZERO_SUBQUERY.matcher(sql).find()) {
            findings.add(new DiagnosticFindingDto(
                    "PG-R05",
                    "HIGH",
                    "Anti-Join con subconsulta COUNT(*)=0 evita cortocircuito",
                    "COUNT(*) cuenta todas las coincidencias internas; NOT EXISTS se detiene en el primer registro y es inmune a la trampa NULL de NOT IN.",
                    "Reemplazar subconsultas COUNT(*)=0 o NOT IN por NOT EXISTS permite cortar el escaneo apenas aparece la primera fila relacionada.",
                    "Reemplazar (SELECT COUNT(*) ...) = 0 por AND NOT EXISTS (SELECT 1 FROM ... WHERE ...) apoyado en un índice sobre la clave de unión.",
                    null,
                    null));
        }

        if (ROW_NUMBER_WINDOW.matcher(sql).find()
                && context.analysis().summary().hasSort()) {
            findings.add(new DiagnosticFindingDto(
                    "PG-R06",
                    "MEDIUM",
                    "WindowAgg con Sort previo para ROW_NUMBER()",
                    "El motor ordena en memoria/disco antes de numerar cada partición de la ventana.",
                    "Alinear un índice compuesto con (PARTITION BY ..., ORDER BY ...) permite alimentar WindowAgg en orden sin Sort pesado.",
                    "Evaluar un índice compuesto alineado con las columnas de PARTITION BY primero y ORDER BY después.",
                    null,
                    null));
        }

        return findings;
    }
}
