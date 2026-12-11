package com.querylandia.analyzer.application.usecase;

import com.querylandia.analyzer.application.port.out.IndexMetadataPort;
import com.querylandia.analyzer.domain.model.ExplainAnalysis;
import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.analyzer.domain.model.IndexStatsSnapshot;
import com.querylandia.analyzer.domain.service.BTreeSampleBuilder;
import com.querylandia.contracts.BTreeVisualizationDto;
import java.util.ArrayList;
import java.util.List;

public class InspectBTreeUseCase {

    private final AnalyzeQueryUseCase analyzeQueryUseCase;
    private final IndexMetadataPort indexMetadataPort;
    private final BTreeSampleBuilder bTreeSampleBuilder;

    public InspectBTreeUseCase(
            AnalyzeQueryUseCase analyzeQueryUseCase,
            IndexMetadataPort indexMetadataPort,
            BTreeSampleBuilder bTreeSampleBuilder) {
        this.analyzeQueryUseCase = analyzeQueryUseCase;
        this.indexMetadataPort = indexMetadataPort;
        this.bTreeSampleBuilder = bTreeSampleBuilder;
    }

    public BTreeVisualizationDto inspect(String sql, String requestedTable, String preferredIndexName) {
        ExplainAnalysis analysis = analyzeQueryUseCase.analyze(sql);
        return inspectFromAnalysis(analysis, requestedTable, preferredIndexName);
    }

    public BTreeVisualizationDto inspectFromAnalysis(
            ExplainAnalysis analysis, String requestedTable, String preferredIndexName) {
        ExplainNode root = analysis.planTree();
        String targetTable = resolveTargetTable(root, requestedTable);
        String targetIndex = resolveTargetIndex(root, targetTable, preferredIndexName);
        IndexStatsSnapshot snapshot = indexMetadataPort.loadIndexStats(targetTable, targetIndex);
        return bTreeSampleBuilder.build(root, snapshot, analysis.sql());
    }

    private String resolveTargetTable(ExplainNode root, String requestedTable) {
        if (requestedTable != null && !requestedTable.isBlank()) {
            return requestedTable.trim();
        }
        List<ExplainNode> all = new ArrayList<>();
        flatten(root, all);
        for (ExplainNode n : all) {
            if (n.relationName() != null && !n.relationName().isBlank()) {
                return n.relationName();
            }
        }
        return "orders";
    }

    private String resolveTargetIndex(ExplainNode root, String targetTable, String preferredIndexName) {
        if (preferredIndexName != null && !preferredIndexName.isBlank()) {
            return preferredIndexName.trim();
        }
        List<ExplainNode> all = new ArrayList<>();
        flatten(root, all);
        for (ExplainNode n : all) {
            if (targetTable.equalsIgnoreCase(n.relationName())) {
                if (n.indexName() != null && !n.indexName().isBlank()) {
                    return n.indexName();
                }
                for (ExplainNode child : n.children()) {
                    if (child.indexName() != null && !child.indexName().isBlank()) {
                        return child.indexName();
                    }
                }
            }
        }
        return null;
    }

    private static void flatten(ExplainNode node, List<ExplainNode> out) {
        if (node == null) {
            return;
        }
        out.add(node);
        for (ExplainNode child : node.children()) {
            flatten(child, out);
        }
    }
}
