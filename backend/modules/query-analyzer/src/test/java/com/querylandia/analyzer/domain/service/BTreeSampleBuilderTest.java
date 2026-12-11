package com.querylandia.analyzer.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.analyzer.domain.model.IndexStatsSnapshot;
import com.querylandia.analyzer.domain.model.PhysicalBTreeSnapshot;
import com.querylandia.contracts.BTreeEdgeDto;
import com.querylandia.contracts.BTreeNodeDto;
import com.querylandia.contracts.BTreeVisualizationDto;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BTreeSampleBuilderTest {

    private final BTreeSampleBuilder builder = new BTreeSampleBuilder();

    @Test
    @DisplayName("E1: Clasifica Index Only Scan y construye B+Tree de respaldo con pg_stats")
    void classifiesIndexOnlyScanAndBuildsFallbackTreeWithHorizontalLeaves() {
        ExplainNode plan = node("Index Only Scan", "orders", "idx_ql_exp_cov", "(customer_id = 42)", null);
        IndexStatsSnapshot stats = new IndexStatsSnapshot(
                "orders",
                "idx_ql_exp_cov",
                List.of("customer_id", "created_at"),
                List.of("total_amount"),
                null,
                640L,
                50_000L,
                0.015,
                2000.0,
                List.of("10", "150", "320", "510", "700", "890", "1050", "1230", "1450", "1620", "1810", "1995"),
                List.of("idx_ql_exp_cov", "idx_orders_created_at"));

        BTreeVisualizationDto dto = builder.build(
                plan, stats, "SELECT created_at, total_amount FROM ql_sandbox.orders WHERE customer_id = 42");

        assertThat(dto.accessMode()).isEqualTo("INDEX_ONLY_SCAN");
        assertThat(dto.inspectionSource()).isEqualTo("PG_STATS");
        assertThat(dto.rootBlock()).isNull();
        assertThat(dto.includedColumns()).containsExactly("total_amount");
        assertThat(dto.treeHeight()).isBetween(2, 4);
        assertThat(dto.nodes()).hasSize(10);
        assertThat(dto.nodes().stream().filter(BTreeNodeDto::highlighted).count())
                .isGreaterThanOrEqualTo(3);

        long horizontalEdges =
                dto.edges().stream().filter(BTreeEdgeDto::horizontal).count();
        assertThat(horizontalEdges).isEqualTo(5);
        assertThat(dto.nodes().getLast().keys()).containsExactly("1810", "1995");
    }

    @Test
    @DisplayName("E2: Distingue Index Scan por igualdad vs rango y resalta enlaces horizontales")
    void classifiesIndexScanEqAndIndexScanRangeAndHighlightsSiblingEdgesOnRange() {
        IndexStatsSnapshot stats = new IndexStatsSnapshot(
                "orders",
                "idx_orders_created_at",
                List.of("created_at"),
                List.of(),
                null,
                640L,
                50_000L,
                0.01,
                50_000.0,
                List.of(),
                List.of("idx_orders_created_at"));

        ExplainNode eqNode = node("Index Scan", "orders", "idx_orders_created_at", "(created_at = '2025-12-01')", null);
        BTreeVisualizationDto eqDto =
                builder.build(eqNode, stats, "SELECT * FROM ql_sandbox.orders WHERE created_at = '2025-12-01'");
        assertThat(eqDto.accessMode()).isEqualTo("INDEX_SCAN_EQ");
        assertThat(eqDto.nodes().getFirst().keys()).hasSize(2);

        ExplainNode rangeNode = node(
                "Index Scan",
                "orders",
                "idx_orders_created_at",
                "((created_at >= '2025-12-01') AND (created_at < '2026-01-01'))",
                null);
        BTreeVisualizationDto rangeDto = builder.build(
                rangeNode,
                stats,
                "SELECT * FROM ql_sandbox.orders WHERE created_at >= '2025-12-01' AND created_at < '2026-01-01'");
        assertThat(rangeDto.accessMode()).isEqualTo("INDEX_SCAN_RANGE");
        assertThat(rangeDto.edges().stream()
                        .filter(e -> e.horizontal() && e.highlighted())
                        .count())
                .isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("E3: Clasifica índice ignorado (no-SARGable) y tabla sin índice sin camino activo")
    void classifiesIndexBypassedAndNoIndexWithoutHighlightingTraversalPath() {
        ExplainNode seqScan = node("Seq Scan", "orders", null, null, "(EXTRACT(month FROM created_at) = 12)");

        IndexStatsSnapshot bypassedStats = new IndexStatsSnapshot(
                "orders",
                "idx_orders_created_at",
                List.of("created_at"),
                List.of(),
                null,
                640L,
                50_000L,
                0.01,
                50_000.0,
                List.of("2023-01", "2024-01", "2025-12"),
                List.of("idx_orders_created_at"));

        BTreeVisualizationDto bypassedDto = builder.build(
                seqScan, bypassedStats, "SELECT * FROM ql_sandbox.orders WHERE EXTRACT(MONTH FROM created_at) = 12");
        assertThat(bypassedDto.accessMode()).isEqualTo("INDEX_BYPASSED");
        assertThat(bypassedDto.reason()).contains("no-SARGable");
        assertThat(bypassedDto.nodes()).noneMatch(BTreeNodeDto::highlighted);

        IndexStatsSnapshot noIndexStats = new IndexStatsSnapshot(
                "customers", null, List.of(), List.of(), null, 15L, 2_000L, 1.0, 2_000.0, List.of(), List.of());
        ExplainNode custSeq = node("Seq Scan", "customers", null, null, "(tier = 'VIP')");
        BTreeVisualizationDto noIndexDto =
                builder.build(custSeq, noIndexStats, "SELECT * FROM ql_sandbox.customers WHERE tier = 'VIP'");
        assertThat(noIndexDto.accessMode()).isEqualTo("NO_INDEX");
        assertThat(noIndexDto.nodes()).noneMatch(BTreeNodeDto::highlighted);
    }

    @Test
    @DisplayName("E4: Clasifica Bitmap Heap Scan con índice hijo tanto activo como con prefijo invertido")
    void classifiesBitmapHeapWithChildBitmapIndexScanForActiveAndBypassedPrefix() {
        ExplainNode childIdx = node(
                "Bitmap Index Scan",
                null,
                "idx_ql_exp_comp",
                "((customer_id = 421) AND (created_at >= '2025-06-01'))",
                null);
        ExplainNode heapParent = new ExplainNode(
                "n_heap",
                "Bitmap Heap Scan",
                "orders",
                null,
                "orders",
                1.0,
                10.0,
                20,
                20,
                1,
                0.2,
                0.1,
                5,
                0,
                3,
                0,
                0,
                null,
                null,
                null,
                List.of(),
                null,
                List.of(),
                List.of(childIdx));

        IndexStatsSnapshot activeStats = new IndexStatsSnapshot(
                "orders",
                "idx_ql_exp_comp",
                List.of("customer_id", "created_at"),
                List.of(),
                null,
                911L,
                50_000L,
                0.002,
                2000.0,
                List.of(),
                List.of("idx_ql_exp_comp"));

        BTreeVisualizationDto activeDto = builder.build(
                heapParent,
                activeStats,
                "SELECT id FROM ql_sandbox.orders WHERE customer_id = 421 AND created_at >= '2025-06-01'");
        assertThat(activeDto.accessMode()).isEqualTo("INDEX_SCAN_RANGE");
        assertThat(activeDto.nodes().stream().filter(BTreeNodeDto::highlighted).count())
                .isGreaterThanOrEqualTo(3);

        ExplainNode childBypass =
                node("Bitmap Index Scan", null, "idx_orders_region_customer", "(customer_id = 421)", null);
        ExplainNode heapBypass = new ExplainNode(
                "n_heap2",
                "Bitmap Heap Scan",
                "orders",
                null,
                "orders",
                1.0,
                100.0,
                20,
                6,
                1,
                0.4,
                0.1,
                100,
                0,
                27,
                0,
                22,
                null,
                "(created_at >= '2025-06-01')",
                null,
                List.of(),
                null,
                List.of(),
                List.of(childBypass));
        IndexStatsSnapshot bypassedStats = new IndexStatsSnapshot(
                "orders",
                "idx_orders_region_customer",
                List.of("region", "customer_id"),
                List.of(),
                null,
                911L,
                50_000L,
                0.2,
                5.0,
                List.of(),
                List.of("idx_orders_region_customer"));

        BTreeVisualizationDto bypassDto = builder.build(
                heapBypass,
                bypassedStats,
                "SELECT id FROM ql_sandbox.orders WHERE customer_id = 421 AND created_at >= '2025-06-01'");
        assertThat(bypassDto.accessMode()).isEqualTo("INDEX_BYPASSED");
        assertThat(bypassDto.reason()).contains("Prefijo izquierdo perdido");
    }

    @Test
    @DisplayName("E5: Construye B+Tree físico real de 2 niveles desde snapshot pageinspect")
    void buildsRealPhysicalTwoLevelTreeFromPageinspectSnapshot() {
        PhysicalBTreeSnapshot physical = new PhysicalBTreeSnapshot(
                "PAGEINSPECT",
                3,
                2,
                139,
                new PhysicalBTreeSnapshot.PhysicalPage(
                        3, 0, 137, 0, 5416, 0, null, List.of("2023-08-07 11:22:09", "2025-05-20 03:10:12")),
                List.of(),
                List.of(
                        new PhysicalBTreeSnapshot.PhysicalPage(
                                1, 1, 367, 0, 808, 2, "(0,1)", List.of("2023-01-01 01:00:20", "2023-01-08 16:59:57")),
                        new PhysicalBTreeSnapshot.PhysicalPage(
                                29,
                                1,
                                367,
                                0,
                                808,
                                30,
                                "(179,48)",
                                List.of("2023-08-07 11:22:09", "2023-08-14 22:13:28")),
                        new PhysicalBTreeSnapshot.PhysicalPage(
                                138,
                                1,
                                224,
                                0,
                                3668,
                                0,
                                "(905,54)",
                                List.of("2025-12-26 12:47:02", "2025-12-30 23:44:39"))));

        IndexStatsSnapshot stats = new IndexStatsSnapshot(
                "orders",
                "idx_orders_created_at",
                List.of("created_at"),
                List.of(),
                null,
                911L,
                50_000L,
                0.002,
                50_000.0,
                List.of(),
                List.of("idx_orders_created_at"),
                physical);

        ExplainNode rangeNode = node(
                "Index Scan",
                "orders",
                "idx_orders_created_at",
                "((created_at >= '2025-12-01') AND (created_at < '2026-01-01'))",
                null);

        BTreeVisualizationDto dto = builder.build(
                rangeNode,
                stats,
                "SELECT id FROM ql_sandbox.orders WHERE created_at >= '2025-12-01' AND created_at < '2026-01-01'");

        assertThat(dto.inspectionSource()).isEqualTo("PAGEINSPECT");
        assertThat(dto.rootBlock()).isEqualTo(3);
        assertThat(dto.totalIndexPages()).isEqualTo(139);
        assertThat(dto.treeHeight()).isEqualTo(2);
        assertThat(dto.nodes()).hasSize(4); // 1 root + 3 physical leaves
        assertThat(dto.nodes().getFirst().badge()).isEqualTo("Blk #3 · 137 ptrs");
        assertThat(dto.nodes().get(1).badge()).contains("Blk #1 · 367 items · (0,1)");
        assertThat(dto.edges()).anyMatch(e -> "root".equals(e.fromId()) && "l1".equals(e.toId()));
    }

    private static ExplainNode node(
            String nodeType, String relation, String indexName, String indexCond, String filter) {
        return new ExplainNode(
                "n1", nodeType, relation, indexName, relation, 0.0, 100.0, 25, 25, 1, 1.0, 1.0, 4, 0, 4, 0, 0,
                indexCond, filter, null, List.of(), null, List.of(), List.of());
    }
}
