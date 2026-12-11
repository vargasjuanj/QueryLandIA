package com.querylandia.monolith.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.querylandia.analyzer.application.usecase.AnalyzeQueryUseCase;
import com.querylandia.analyzer.application.usecase.ComparePlansUseCase;
import com.querylandia.analyzer.application.usecase.GetSchemaAndChallengesUseCase;
import com.querylandia.analyzer.application.usecase.InspectBTreeUseCase;
import com.querylandia.analyzer.application.usecase.ManageConnectionUseCase;
import com.querylandia.analyzer.application.usecase.ManageSandboxIndexUseCase;
import com.querylandia.analyzer.domain.exception.InvalidSqlSafetyException;
import com.querylandia.analyzer.domain.exception.SandboxDdlException;
import com.querylandia.analyzer.domain.model.ExplainAnalysis;
import com.querylandia.analyzer.domain.model.ExplainNode;
import com.querylandia.analyzer.domain.model.ExplainSummary;
import com.querylandia.analyzer.domain.model.QueryGrid;
import com.querylandia.analyzer.domain.service.ChallengeCatalog;
import com.querylandia.analyzer.infrastructure.persistence.QueryAnalyzerDtoMapper;
import com.querylandia.coach.application.port.out.LlmClientPort;
import com.querylandia.contracts.BTreeEdgeDto;
import com.querylandia.contracts.BTreeNodeDto;
import com.querylandia.contracts.BTreeVisualizationDto;
import com.querylandia.contracts.CreateIndexResponseDto;
import com.querylandia.contracts.MaintainTableResponseDto;
import com.querylandia.contracts.PlanComparisonDto;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = ExplainController.class)
@Import({GlobalExceptionHandler.class, QueryAnalyzerDtoMapper.class})
class ExplainControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AnalyzeQueryUseCase analyzeQueryUseCase;

    @MockitoBean
    private ComparePlansUseCase comparePlansUseCase;

    @MockitoBean
    private InspectBTreeUseCase inspectBTreeUseCase;

    @MockitoBean
    private ManageSandboxIndexUseCase manageSandboxIndexUseCase;

    @MockitoBean
    private GetSchemaAndChallengesUseCase getSchemaAndChallengesUseCase;

    @MockitoBean
    private ManageConnectionUseCase manageConnectionUseCase;

    @MockitoBean
    private LlmClientPort llmClientPort;

    @Test
    @DisplayName("E1: /api/v1/explain devuelve planTree, métricas y grilla")
    void explainReturnsPlanTreeAndGridOnValidSql() throws Exception {
        ExplainAnalysis analysis = sampleAnalysis("Seq Scan", 600L);
        given(analyzeQueryUseCase.analyze(any())).willReturn(analysis);

        mockMvc.perform(post("/api/v1/explain")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sql": "SELECT id FROM ql_sandbox.orders LIMIT 1"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalSharedBlocks").value(600))
                .andExpect(jsonPath("$.planTree.nodeType").value("Seq Scan"))
                .andExpect(jsonPath("$.grid.returnedRows").value(1));
    }

    @Test
    @DisplayName("E2: /api/v1/compare calcula delta de bloques compartidos Antes vs Después")
    void compareReturnsCandidateAndDeltaComparison() throws Exception {
        ExplainAnalysis candidate = sampleAnalysis("Index Only Scan", 4L);
        PlanComparisonDto comparison =
                new PlanComparisonDto(-596L, 99.3, -49975L, -12.1, 0L, "Seq Scan -> Index Only Scan", "IMPROVED", "OK");
        given(comparePlansUseCase.compare(any(), any()))
                .willReturn(new ComparePlansUseCase.ComparisonResult(candidate, comparison));

        mockMvc.perform(post("/api/v1/compare")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "baseline": {
                                    "planningTimeMs": 0.2,
                                    "executionTimeMs": 12.5,
                                    "totalSharedHitBlocks": 600,
                                    "totalSharedReadBlocks": 0,
                                    "totalSharedBlocks": 600,
                                    "totalRowsRemovedByFilter": 49975,
                                    "totalHeapFetches": 0,
                                    "rootNodeType": "Seq Scan",
                                    "hasSeqScan": true,
                                    "hasSort": false,
                                    "hasIndexOnlyScan": false
                                  },
                                  "candidateSql": "SELECT id FROM ql_sandbox.orders LIMIT 1"
                                }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.comparison.verdict").value("IMPROVED"))
                .andExpect(jsonPath("$.comparison.sharedBlocksDelta").value(-596));
    }

    @Test
    @DisplayName("E3: SQL inseguro responde 400 ProblemDetail con errorCode UNSUPPORTED_SQL")
    void explainReturnsRfc7807ProblemDetailOnUnsafeSql() throws Exception {
        given(analyzeQueryUseCase.analyze(any()))
                .willThrow(new InvalidSqlSafetyException("Solo se permiten consultas SELECT / WITH."));

        mockMvc.perform(post("/api/v1/explain")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sql": "DROP TABLE ql_sandbox.orders"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_SQL"))
                .andExpect(jsonPath("$.title").value("Consulta SQL no permitida"));
    }

    @Test
    void sandboxCreateAndErrorReturnExpectedStatuses() throws Exception {
        given(manageSandboxIndexUseCase.createIndex(any()))
                .willReturn(new CreateIndexResponseDto("idx_ql_exp_abc123", "orders", "Creado"));

        mockMvc.perform(post("/api/v1/sandbox/indexes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"table":"orders","keyColumns":["customer_id"]}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.indexName").value("idx_ql_exp_abc123"));

        given(manageSandboxIndexUseCase.createIndex(any()))
                .willThrow(new SandboxDdlException("Unknown column orders.fake"));

        mockMvc.perform(post("/api/v1/sandbox/indexes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"table":"orders","keyColumns":["fake"]}"""))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errorCode").value("SANDBOX_DDL_ERROR"));
    }

    @Test
    void challengesEndpointReturnsPreloadedTenChallenges() throws Exception {
        given(getSchemaAndChallengesUseCase.getChallenges()).willReturn(ChallengeCatalog.all());

        mockMvc.perform(get("/api/v1/challenges"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(10))
                .andExpect(jsonPath("$[0].id").value("challenge-1"))
                .andExpect(jsonPath("$[0].hint").isNotEmpty())
                .andExpect(jsonPath("$[9].id").value("challenge-10"));
    }

    @Test
    void sandboxMaintainEndpointExecutesAnalyzeAndCluster() throws Exception {
        given(manageSandboxIndexUseCase.maintainTable(any()))
                .willReturn(new MaintainTableResponseDto("polizas", "ANALYZE", "ANALYZE completado"));

        mockMvc.perform(post("/api/v1/sandbox/maintain")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"table":"polizas","action":"ANALYZE"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.table").value("polizas"))
                .andExpect(jsonPath("$.action").value("ANALYZE"));
    }

    @Test
    @DisplayName("E7: /api/v1/btree/inspect devuelve fuente de inspección y rechaza DDL")
    void btreeInspectEndpointReturnsRepresentativeTreeAndRejectsUnsafeSql() throws Exception {
        BTreeVisualizationDto btree = new BTreeVisualizationDto(
                "orders",
                "idx_orders_created_at",
                List.of("created_at"),
                List.of(),
                null,
                "INDEX_SCAN_RANGE",
                "Recorrido por rango",
                640L,
                50_000L,
                2,
                0.01,
                50_000.0,
                List.of(new BTreeNodeDto("root", 0, List.of("2024-01", "2025-06"), true, "Blk #3 · 137 ptrs")),
                List.of(new BTreeEdgeDto("root", "l1", true, false)),
                List.of("idx_orders_created_at"),
                "PAGEINSPECT",
                3,
                139);
        given(inspectBTreeUseCase.inspect(any(), any(), any())).willReturn(btree);

        mockMvc.perform(post("/api/v1/btree/inspect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sql": "SELECT * FROM ql_sandbox.orders WHERE created_at >= '2025-12-01'"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessMode").value("INDEX_SCAN_RANGE"))
                .andExpect(jsonPath("$.inspectionSource").value("PAGEINSPECT"))
                .andExpect(jsonPath("$.rootBlock").value(3))
                .andExpect(jsonPath("$.indexName").value("idx_orders_created_at"));

        given(inspectBTreeUseCase.inspect(any(), any(), any()))
                .willThrow(new InvalidSqlSafetyException("DDL no permitido"));

        mockMvc.perform(post("/api/v1/btree/inspect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sql": "DELETE FROM ql_sandbox.orders"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_SQL"));
    }

    private static ExplainAnalysis sampleAnalysis(String nodeType, long blocks) {
        ExplainNode root = new ExplainNode(
                "node-1",
                nodeType,
                "orders",
                null,
                "orders",
                0.0,
                900.0,
                50,
                25,
                1,
                12.5,
                12.5,
                blocks,
                0,
                blocks,
                0,
                0,
                null,
                null,
                null,
                List.of(),
                null,
                List.of("Most I/O"),
                List.of());
        ExplainSummary summary = new ExplainSummary(
                0.2,
                12.8,
                blocks,
                0,
                blocks,
                0,
                0,
                nodeType,
                "Seq Scan".equals(nodeType),
                false,
                "Index Only Scan".equals(nodeType));
        QueryGrid grid = new QueryGrid(List.of("id"), List.of(Map.of("id", 1)), 1, false);
        return new ExplainAnalysis("SELECT 1", summary, root, "[{}]", grid, List.of());
    }
}
