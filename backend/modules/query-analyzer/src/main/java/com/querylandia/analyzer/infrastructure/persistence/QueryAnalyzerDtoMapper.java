package com.querylandia.analyzer.infrastructure.persistence;

import com.querylandia.analyzer.domain.model.ExplainAnalysis;
import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.analyzer.domain.model.ExplainSummary;
import com.querylandia.contracts.BTreeVisualizationDto;
import com.querylandia.contracts.ExplainPlanNodeDto;
import com.querylandia.contracts.ExplainResponseDto;
import com.querylandia.contracts.ExplainSummaryDto;
import com.querylandia.contracts.QueryResultGridDto;
import org.springframework.stereotype.Component;

@Component
public class QueryAnalyzerDtoMapper {

    public ExplainResponseDto toResponseDto(ExplainAnalysis analysis, BTreeVisualizationDto btreeVisualization) {
        ExplainSummary s = analysis.summary();
        ExplainSummaryDto summaryDto = new ExplainSummaryDto(
                s.planningTimeMs(),
                s.executionTimeMs(),
                s.totalSharedHitBlocks(),
                s.totalSharedReadBlocks(),
                s.totalSharedBlocks(),
                s.totalRowsRemovedByFilter(),
                s.totalHeapFetches(),
                s.rootNodeType(),
                s.hasSeqScan(),
                s.hasSort(),
                s.hasIndexOnlyScan());

        QueryResultGridDto gridDto = new QueryResultGridDto(
                analysis.grid().columns(),
                analysis.grid().rows(),
                analysis.grid().returnedRows(),
                analysis.grid().truncated());

        return new ExplainResponseDto(
                analysis.sql(),
                summaryDto,
                toNodeDto(analysis.planTree()),
                analysis.rawPlanJson(),
                gridDto,
                analysis.diagnostics(),
                btreeVisualization);
    }

    public ExplainPlanNodeDto toNodeDto(ExplainNode n) {
        return new ExplainPlanNodeDto(
                n.id(),
                n.nodeType(),
                n.relationName(),
                n.indexName(),
                n.alias(),
                n.startupCost(),
                n.totalCost(),
                n.planRows(),
                n.actualRows(),
                n.actualLoops(),
                n.actualTotalTimeMs(),
                n.exclusiveTimeMs(),
                n.sharedHitBlocks(),
                n.sharedReadBlocks(),
                n.exclusiveSharedBlocks(),
                n.heapFetches(),
                n.rowsRemovedByFilter(),
                n.indexCond(),
                n.filter(),
                n.joinFilter(),
                n.sortKey(),
                n.sortSpaceType(),
                n.badges(),
                n.children().stream().map(this::toNodeDto).toList());
    }
}
