package com.querylandia.analyzer.domain.rule;

import static org.assertj.core.api.Assertions.assertThat;

import com.querylandia.analyzer.domain.model.ExplainAnalysis;
import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.analyzer.domain.model.ExplainSummary;
import com.querylandia.analyzer.domain.model.QueryGrid;
import com.querylandia.contracts.ColumnSchemaDto;
import com.querylandia.contracts.DiagnosticFindingDto;
import com.querylandia.contracts.IndexInfoDto;
import com.querylandia.contracts.TableSchemaDto;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DiagnosticRuleEngineTest {

    private final DiagnosticRuleEngine engine = DiagnosticRuleEngine.defaultEngine();

    @Test
    @DisplayName("E1: Detecta expresiones no-SARGables genéricas (EXTRACT y LIKE con %) sin SQL hardcodeado")
    void detectsGenericNonSargableExtractWithoutHardcodedSql() {
        String sql = "SELECT id FROM public.invoices WHERE EXTRACT(YEAR FROM issued_at) = 2025;";
        ExplainNode seq = scanNode("Seq Scan", "invoices", null, 650, 0, 49000, null, "(EXTRACT(...) = 2025)");
        ExplainAnalysis analysis = wrap(sql, seq, true, false, false);

        List<DiagnosticFindingDto> findings = engine.analyzeAll(new RuleEvaluationContext(sql, analysis, List.of()));

        assertThat(findings).anySatisfy(f -> {
            assertThat(f.ruleCode()).isEqualTo("PG-R01");
            assertThat(f.explanation()).contains("semiabierto");
            assertThat(f.suggestedSql()).isNull();
        });
        assertThat(findings).noneMatch(f -> f.ruleCode().equals("PG-R02"));
    }

    @Test
    @DisplayName("E2: Detecta Seq Scan + Sort e infiere índice E-R-S dinámicamente desde el esquema real")
    void infersGenericCompositeIndexWithOrderByDescFromSchema() {
        String sql = """
                SELECT id, state, issued_at, amount
                FROM public.invoices
                WHERE account_id = 421 AND issued_at >= '2025-06-01'
                ORDER BY issued_at DESC;""";
        ExplainNode scan = scanNode(
                "Seq Scan",
                "invoices",
                null,
                650,
                0,
                49975,
                null,
                "((account_id = 421) AND (issued_at >= '2025-06-01'))");
        ExplainNode sort = sortNode(scan, List.of("issued_at DESC"));

        List<TableSchemaDto> schema = List.of(new TableSchemaDto(
                "public",
                "invoices",
                50000,
                650,
                List.of(
                        new ColumnSchemaDto("id", "bigint", false),
                        new ColumnSchemaDto("account_id", "integer", false),
                        new ColumnSchemaDto("state", "varchar", false),
                        new ColumnSchemaDto("issued_at", "timestamp", false),
                        new ColumnSchemaDto("amount", "numeric", false)),
                List.of()));

        List<DiagnosticFindingDto> findings =
                engine.analyzeAll(new RuleEvaluationContext(sql, wrap(sql, sort, true, true, false), schema));

        assertThat(findings).anySatisfy(f -> {
            assertThat(f.ruleCode()).isEqualTo("PG-R02");
            assertThat(f.suggestedIndex()).isNotNull();
            assertThat(f.suggestedIndex().table()).isEqualTo("invoices");
            assertThat(f.suggestedIndex().keyColumns()).containsExactly("account_id", "issued_at:desc");
        });
        assertThat(findings).anyMatch(f -> f.ruleCode().equals("PG-R06"));
    }

    @Test
    @DisplayName("E3: Detecta trampa de prefijo izquierdo en Bitmap Heap Scan consultando pg_indexes en el esquema")
    void detectsInvertedLeftmostPrefixGenericallyViaSchemaMetadata() {
        String sql = "SELECT id, issued_at FROM public.invoices WHERE account_id = 421 ORDER BY issued_at DESC;";
        ExplainNode childBitmapIdx =
                scanNode("Bitmap Index Scan", null, "idx_invoices_region_account", 5, 0, 0, "(account_id = 421)", null);
        ExplainNode bitmapHeap = new ExplainNode(
                "n_heap",
                "Bitmap Heap Scan",
                "invoices",
                null,
                "invoices",
                1.0,
                120.0,
                25,
                25,
                1,
                5.0,
                4.0,
                90,
                0,
                20,
                0,
                0,
                null,
                null,
                null,
                List.of(),
                null,
                List.of(),
                List.of(childBitmapIdx));

        List<TableSchemaDto> schema = List.of(new TableSchemaDto(
                "public",
                "invoices",
                50000,
                650,
                List.of(
                        new ColumnSchemaDto("id", "bigint", false),
                        new ColumnSchemaDto("region", "varchar", false),
                        new ColumnSchemaDto("account_id", "integer", false),
                        new ColumnSchemaDto("issued_at", "timestamp", false)),
                List.of(new IndexInfoDto(
                        "idx_invoices_region_account",
                        "invoices",
                        "CREATE INDEX idx_invoices_region_account ON public.invoices USING btree (region, account_id)",
                        false))));

        List<DiagnosticFindingDto> findings =
                engine.analyzeAll(new RuleEvaluationContext(sql, wrap(sql, bitmapHeap, false, false, false), schema));

        assertThat(findings).anySatisfy(f -> {
            assertThat(f.ruleCode()).isEqualTo("PG-R03");
            assertThat(f.severity()).isEqualTo("HIGH");
            assertThat(f.title()).contains("idx_invoices_region_account");
            assertThat(f.suggestedIndex()).isNotNull();
            assertThat(f.suggestedIndex().keyColumns()).containsExactly("account_id", "issued_at:desc");
        });
    }

    @Test
    @DisplayName("E4: Propone Covering Index con INCLUDE dinámicamente para evitar saltos al Heap en cualquier tabla")
    void detectsHeapFetchCandidateAndInfersIncludeColumnsFromSchema() {
        String sql = "SELECT account_id, state, amount FROM public.invoices WHERE account_id = 421;";
        ExplainNode scan = scanNode("Index Scan", "invoices", "idx_exp_acct", 26, 0, 0, "(account_id = 421)", null);
        List<TableSchemaDto> schema = List.of(new TableSchemaDto(
                "public",
                "invoices",
                50000,
                650,
                List.of(
                        new ColumnSchemaDto("account_id", "integer", false),
                        new ColumnSchemaDto("state", "varchar", false),
                        new ColumnSchemaDto("amount", "numeric", false)),
                List.of()));

        List<DiagnosticFindingDto> findings =
                engine.analyzeAll(new RuleEvaluationContext(sql, wrap(sql, scan, false, false, false), schema));

        assertThat(findings).anySatisfy(f -> {
            assertThat(f.ruleCode()).isEqualTo("PG-R04");
            assertThat(f.suggestedIndex()).isNotNull();
            assertThat(f.suggestedIndex().keyColumns()).containsExactly("account_id");
            assertThat(f.suggestedIndex().includeColumns()).containsExactly("state", "amount");
        });
    }

    @Test
    @DisplayName("E5: Detecta OFFSET profundo, anti-join COUNT(*)=0 y ROW_NUMBER() sin sugerencias hardcodeadas")
    void detectsDeepOffsetAndAntiJoinUniversally() {
        String offsetSql =
                "SELECT id, created_at FROM public.invoices ORDER BY created_at DESC, id DESC OFFSET 10000 LIMIT 20;";
        ExplainNode limitNode = scanNode("Limit", "invoices", null, 1100, 0, 0, null, null);
        List<DiagnosticFindingDto> offsetFindings = engine.analyzeAll(
                new RuleEvaluationContext(offsetSql, wrap(offsetSql, limitNode, false, false, false), List.of()));

        assertThat(offsetFindings).anySatisfy(f -> {
            assertThat(f.ruleCode()).isEqualTo("PG-R05");
            assertThat(f.title()).contains("10000");
            assertThat(f.suggestedIndex()).isNull();
            assertThat(f.suggestedSql()).isNull();
        });

        String antiJoinSql = """
                SELECT a.id, a.name FROM public.accounts a
                WHERE (SELECT COUNT(*) FROM public.invoices i WHERE i.account_id = a.id) = 0;""";
        List<DiagnosticFindingDto> antiFindings = engine.analyzeAll(
                new RuleEvaluationContext(antiJoinSql, wrap(antiJoinSql, limitNode, true, false, false), List.of()));

        assertThat(antiFindings).anySatisfy(f -> {
            assertThat(f.ruleCode()).isEqualTo("PG-R05");
            assertThat(f.suggestedAction()).contains("NOT EXISTS");
            assertThat(f.suggestedIndex()).isNull();
            assertThat(f.suggestedSql()).isNull();
        });
    }

    @Test
    @DisplayName("E6: Detecta aritmética /10000=YYYY genérica, redundancia PG-R08 acotada y tope de 1 PG-R07")
    void detectsGenericArithmeticPrefixRedundancyAndCapsRowEstimateFindings() {
        String extSql = """
                SELECT f.id, (SELECT COUNT(*) FROM public.detalles_ext d WHERE d.factura_id = f.id)
                FROM public.facturas_ext f
                WHERE f.emitida_int / 10000 = 2025 AND f.estado = 'PENDIENTE'
                ORDER BY f.total DESC
                OFFSET 500 LIMIT 20;""";
        ExplainNode inner = new ExplainNode(
                "n2",
                "Seq Scan",
                "facturas_ext",
                null,
                "facturas_ext",
                0.0,
                200.0,
                10,
                5000,
                1,
                5.0,
                5.0,
                120,
                0,
                120,
                0,
                4000,
                null,
                "(estado = 'PENDIENTE')",
                null,
                List.of(),
                null,
                List.of(),
                List.of());
        ExplainNode sort = sortNode(inner, List.of("total DESC"));

        List<TableSchemaDto> extSchema = List.of(new TableSchemaDto(
                "public",
                "facturas_ext",
                10000,
                120,
                List.of(
                        new ColumnSchemaDto("id", "integer", false),
                        new ColumnSchemaDto("emitida_int", "integer", false),
                        new ColumnSchemaDto("estado", "varchar", false),
                        new ColumnSchemaDto("total", "numeric", false)),
                List.of(
                        new IndexInfoDto(
                                "idx_ext_narrow",
                                "facturas_ext",
                                "CREATE INDEX idx_ext_narrow ON public.facturas_ext USING btree (estado)",
                                false),
                        new IndexInfoDto(
                                "idx_ext_wide",
                                "facturas_ext",
                                "CREATE INDEX idx_ext_wide ON public.facturas_ext USING btree (estado, emitida_int)",
                                false))));

        List<DiagnosticFindingDto> findings =
                engine.analyzeAll(new RuleEvaluationContext(extSql, wrap(extSql, sort, true, true, false), extSchema));

        assertThat(findings).isNotEmpty();
        assertThat(findings.size()).isLessThanOrEqualTo(6);
        assertThat(findings).anySatisfy(f -> {
            assertThat(f.ruleCode()).isEqualTo("PG-R01");
            assertThat(f.suggestedAction()).contains("20250101").contains("20251231");
        });
        assertThat(findings).anySatisfy(f -> {
            assertThat(f.ruleCode()).isEqualTo("PG-R08");
            assertThat(f.evidence()).contains("idx_ext_narrow").contains("idx_ext_wide");
        });
        assertThat(findings.stream().filter(f -> "PG-R07".equals(f.ruleCode())).count())
                .isLessThanOrEqualTo(1);
    }

    @Test
    @DisplayName("E7: No dispara falso positivo PG-R01 cuando COALESCE aparece en SELECT tras una CTE con WHERE")
    void doesNotFireFalsePositivePgR01ForCoalesceInOuterSelectAfterCteWhere() {
        String cteSql = """
                WITH ultima AS (
                    SELECT o.customer_id, o.amount
                    FROM public.invoices o
                    WHERE o.state = 'OPEN'
                )
                SELECT a.id, COALESCE(COUNT(u.customer_id), 0)
                FROM public.accounts a
                LEFT JOIN ultima u ON u.customer_id = a.id
                WHERE a.active = true
                GROUP BY a.id;""";
        ExplainNode seq = scanNode("Seq Scan", "accounts", null, 60, 0, 100, null, "(active = true)");
        List<DiagnosticFindingDto> findings =
                engine.analyzeAll(new RuleEvaluationContext(cteSql, wrap(cteSql, seq, true, false, false), List.of()));

        assertThat(findings).noneMatch(f -> "PG-R01".equals(f.ruleCode()));
    }

    private static ExplainNode sortNode(ExplainNode child, List<String> sortKeys) {
        return new ExplainNode(
                "node-1",
                "Sort",
                null,
                null,
                null,
                900.0,
                950.0,
                25,
                25,
                1,
                15.0,
                2.5,
                655,
                0,
                5,
                0,
                0,
                null,
                null,
                null,
                sortKeys,
                "Memory",
                List.of(),
                List.of(child));
    }

    private static ExplainNode scanNode(
            String nodeType,
            String table,
            String idx,
            long blocks,
            long heapFetches,
            long removed,
            String idxCond,
            String filter) {
        return new ExplainNode(
                "node-2",
                nodeType,
                table,
                idx,
                table,
                0.0,
                500.0,
                25,
                25,
                1,
                12.0,
                12.0,
                blocks,
                0,
                blocks,
                heapFetches,
                removed,
                idxCond,
                filter,
                null,
                List.of(),
                null,
                List.of(),
                List.of());
    }

    private static ExplainAnalysis wrap(String sql, ExplainNode root, boolean seq, boolean sort, boolean indexOnly) {
        return new ExplainAnalysis(
                sql,
                new ExplainSummary(
                        0.2,
                        15.0,
                        root.totalBlocks(),
                        0,
                        root.totalBlocks(),
                        49000,
                        0,
                        root.nodeType(),
                        seq,
                        sort,
                        indexOnly),
                root,
                "[{}]",
                new QueryGrid(List.of(), List.of(), 0, false),
                List.of());
    }
}
