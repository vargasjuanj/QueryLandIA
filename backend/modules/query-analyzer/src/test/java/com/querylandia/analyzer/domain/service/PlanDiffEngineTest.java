package com.querylandia.analyzer.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.querylandia.analyzer.domain.model.ExplainSummary;
import com.querylandia.contracts.ExplainSummaryDto;
import com.querylandia.contracts.PlanComparisonDto;
import org.junit.jupiter.api.Test;

class PlanDiffEngineTest {

    private final PlanDiffEngine engine = new PlanDiffEngine();

    @Test
    void detectsEmpiricalIoImprovement() {
        ExplainSummaryDto baseline =
                new ExplainSummaryDto(0.3, 18.5, 650, 0, 650, 49975, 0, "Seq Scan", true, false, false);
        ExplainSummary candidate = new ExplainSummary(0.2, 0.4, 4, 0, 4, 0, 0, "Index Only Scan", false, false, true);

        PlanComparisonDto diff = engine.compare(baseline, candidate);
        assertThat(diff.verdict()).isEqualTo("IMPROVED");
        assertThat(diff.sharedBlocksDelta()).isEqualTo(-646L);
        assertThat(diff.sharedBlocksReductionPct()).isEqualTo(99.4);
        assertThat(diff.operatorTransition()).isEqualTo("Seq Scan -> Index Only Scan");
    }

    @Test
    void detectsRegressionWhenMoreBlocksRead() {
        ExplainSummaryDto baseline =
                new ExplainSummaryDto(0.2, 2.0, 20, 0, 20, 0, 0, "Index Scan", false, false, false);
        ExplainSummary candidate = new ExplainSummary(0.3, 15.0, 650, 0, 650, 49000, 0, "Seq Scan", true, false, false);

        PlanComparisonDto diff = engine.compare(baseline, candidate);
        assertThat(diff.verdict()).isEqualTo("REGRESSION");
        assertThat(diff.sharedBlocksDelta()).isEqualTo(630L);
    }

    @Test
    void detectsNeutralWhenBlocksUnchanged() {
        ExplainSummaryDto baseline =
                new ExplainSummaryDto(0.2, 2.0, 20, 0, 20, 0, 0, "Index Scan", false, false, false);
        ExplainSummary candidate = new ExplainSummary(0.2, 1.9, 20, 0, 20, 0, 0, "Index Scan", false, false, false);

        assertThat(engine.compare(baseline, candidate).verdict()).isEqualTo("NEUTRAL");
    }
}
