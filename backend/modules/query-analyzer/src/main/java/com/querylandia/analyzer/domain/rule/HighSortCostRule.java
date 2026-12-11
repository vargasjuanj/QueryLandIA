package com.querylandia.analyzer.domain.rule;

import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.contracts.DiagnosticFindingDto;
import java.util.ArrayList;
import java.util.List;

/**
 * PG-R06: Detects explicit Sort operators and Disk Spills caused by unaligned ORDER BY indexes.
 */
public class HighSortCostRule implements DiagnosticRuleStrategy {

    @Override
    public List<DiagnosticFindingDto> evaluate(RuleEvaluationContext context) {
        List<DiagnosticFindingDto> findings = new ArrayList<>();
        for (ExplainNode node : context.allNodes()) {
            if (!"Sort".equals(node.nodeType())) {
                continue;
            }
            boolean diskSpill = "Disk".equalsIgnoreCase(node.sortSpaceType());
            if (diskSpill || node.actualRows() >= 2 || node.exclusiveTimeMs() >= 0.2) {
                findings.add(new DiagnosticFindingDto(
                        "PG-R06",
                        diskSpill ? "HIGH" : "MEDIUM",
                        diskSpill ? "Ordenamiento desbordando a Disco (Disk Spill)" : "Operador Sort explícito en plan",
                        "Sort ("
                                + String.join(", ", node.sortKey())
                                + ") sobre "
                                + node.actualRows()
                                + " filas ("
                                + node.exclusiveTimeMs()
                                + " ms).",
                        "El orden de salida requerido por ORDER BY no coincide con el orden físico de lectura del índice.",
                        "Alinear el índice compuesto poniendo las columnas de igualdad primero y las columnas del ORDER BY a continuación con su misma dirección (ASC/DESC).",
                        null,
                        null));
            }
        }
        return findings;
    }
}
