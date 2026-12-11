package com.querylandia.analyzer.domain.rule;

import com.querylandia.analyzer.domain.model.ExplainAnalysis;
import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.contracts.TableSchemaDto;
import java.util.ArrayList;
import java.util.List;

public record RuleEvaluationContext(String sql, ExplainAnalysis analysis, List<TableSchemaDto> schema) {

    public List<ExplainNode> allNodes() {
        List<ExplainNode> nodes = new ArrayList<>();
        collect(analysis.planTree(), nodes);
        return List.copyOf(nodes);
    }

    private static void collect(ExplainNode node, List<ExplainNode> acc) {
        if (node == null) {
            return;
        }
        acc.add(node);
        for (ExplainNode child : node.children()) {
            collect(child, acc);
        }
    }
}
