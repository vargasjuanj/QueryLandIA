package com.querylandia.analyzer.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.querylandia.analyzer.infrastructure.persistence.ExplainJsonParser.ParsedExplain;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ExplainJsonParserTest {

    private final ExplainJsonParser parser =
            new ExplainJsonParser(JsonMapper.builder().build());

    @Test
    void parsesSortOverSeqScanAndComputesExclusiveMetricsAndBadges() {
        String json = """
                [
                  {
                    "Plan": {
                      "Node Type": "Sort",
                      "Startup Cost": 1245.50,
                      "Total Cost": 1310.75,
                      "Plan Rows": 1000,
                      "Actual Rows": 500,
                      "Actual Loops": 1,
                      "Actual Total Time": 22.40,
                      "Shared Hit Blocks": 650,
                      "Shared Read Blocks": 12,
                      "Sort Key": ["created_at DESC"],
                      "Sort Space Type": "Disk",
                      "Plans": [
                        {
                          "Node Type": "Seq Scan",
                          "Relation Name": "orders",
                          "Alias": "orders",
                          "Startup Cost": 0.00,
                          "Total Cost": 1150.00,
                          "Plan Rows": 50,
                          "Actual Rows": 500,
                          "Actual Loops": 1,
                          "Actual Total Time": 18.10,
                          "Shared Hit Blocks": 640,
                          "Shared Read Blocks": 10,
                          "Filter": "(customer_id = 421)",
                          "Rows Removed by Filter": 49500
                        }
                      ]
                    },
                    "Planning Time": 0.35,
                    "Execution Time": 23.12
                  }
                ]""";

        ParsedExplain result = parser.parse(json);

        assertThat(result.summary().executionTimeMs()).isEqualTo(23.12);
        assertThat(result.summary().totalSharedBlocks()).isEqualTo(662L);
        assertThat(result.summary().totalRowsRemovedByFilter()).isEqualTo(49_500L);
        assertThat(result.summary().hasSeqScan()).isTrue();
        assertThat(result.summary().hasSort()).isTrue();

        assertThat(result.planTree().exclusiveTimeMs()).isEqualTo(4.30);
        assertThat(result.planTree().exclusiveSharedBlocks()).isEqualTo(12L);
        assertThat(result.planTree().badges()).contains("Disk Spill");

        var scan = result.planTree().children().getFirst();
        assertThat(scan.exclusiveSharedBlocks()).isEqualTo(650L);
        assertThat(scan.badges()).contains("Most I/O", "Slowest", "Filter Waste", "Bad Estimate");
    }

    @Test
    void marksIndexOnlyCleanBadgeWhenHeapFetchesAreZero() {
        String json = """
                [
                  {
                    "Plan": {
                      "Node Type": "Index Only Scan",
                      "Relation Name": "orders",
                      "Index Name": "idx_ql_exp_cover",
                      "Startup Cost": 0.29,
                      "Total Cost": 4.45,
                      "Plan Rows": 25,
                      "Actual Rows": 24,
                      "Actual Loops": 1,
                      "Actual Total Time": 0.14,
                      "Shared Hit Blocks": 4,
                      "Shared Read Blocks": 0,
                      "Heap Fetches": 0,
                      "Index Cond": "(customer_id = 421)"
                    },
                    "Planning Time": 0.21,
                    "Execution Time": 0.28
                  }
                ]""";

        ParsedExplain result = parser.parse(json);
        assertThat(result.summary().hasIndexOnlyScan()).isTrue();
        assertThat(result.summary().totalHeapFetches()).isZero();
        assertThat(result.planTree().indexCond()).isEqualTo("(customer_id = 421)");
        assertThat(result.planTree().badges()).contains("Index-Only Clean", "Most I/O");
    }
}
