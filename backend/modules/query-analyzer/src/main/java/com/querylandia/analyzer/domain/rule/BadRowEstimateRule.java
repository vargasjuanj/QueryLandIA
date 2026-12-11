package com.querylandia.analyzer.domain.rule;

import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.contracts.DiagnosticFindingDto;
import java.util.List;

public class BadRowEstimateRule implements DiagnosticRuleStrategy {

    @Override
    public List<DiagnosticFindingDto> evaluate(RuleEvaluationContext context) {
        ExplainNode worstNode = null;
        double worstFactor = 0.0;
        for (ExplainNode node : context.allNodes()) {
            if (node.actualRows() <= 0 || node.planRows() <= 0) {
                continue;
            }
            if (Math.abs(node.actualRows() - node.planRows()) < 50) {
                continue;
            }
            double factor =
                    Math.max((node.actualRows() * 1.0) / node.planRows(), (node.planRows() * 1.0) / node.actualRows());
            if (factor >= 10.0 && factor > worstFactor) {
                worstFactor = factor;
                worstNode = node;
            }
        }
        if (worstNode == null) {
            return List.of();
        }
        String target = worstNode.relationName() != null ? " en '" + worstNode.relationName() + "'" : "";
        return List.of(new DiagnosticFindingDto(
                "PG-R07",
                "MEDIUM",
                "Estimación de filas desviada" + target + " (" + Math.round(worstFactor) + "x)",
                worstNode.nodeType() + " estimó " + worstNode.planRows() + " filas pero procesó "
                        + worstNode.actualRows() + ".",
                "Diferencias >= 10x entre filas estimadas y reales suelen indicar estadísticas desactualizadas o correlación entre columnas.",
                "Ejecutar ANALYZE sobre la tabla para actualizar las estadísticas del optimizador.",
                null,
                null));
    }
}
