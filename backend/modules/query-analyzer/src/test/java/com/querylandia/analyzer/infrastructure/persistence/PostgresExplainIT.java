package com.querylandia.analyzer.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.CreateIndexResponseDto;
import com.querylandia.contracts.IndexMethod;
import com.querylandia.contracts.MaintainTableRequest;
import com.querylandia.contracts.MaintainTableResponseDto;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

@Testcontainers(disabledWithoutDocker = true)
class PostgresExplainIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("querylandia")
            .withUsername("postgres")
            .withPassword("postgres_dev")
            .withCopyFileToContainer(
                    MountableFile.forHostPath("../../../docker/init-roles.sql"),
                    "/docker-entrypoint-initdb.d/01-init-roles.sql")
            .withCopyFileToContainer(
                    MountableFile.forHostPath(
                            "../../apps/monolith-local/src/main/resources/db/migration/V1__sandbox_schema_and_50k_seed.sql"),
                    "/docker-entrypoint-initdb.d/02-v1.sql")
            .withCopyFileToContainer(
                    MountableFile.forHostPath(
                            "../../apps/monolith-local/src/main/resources/db/migration/V2__sandbox_admin_security_definer.sql"),
                    "/docker-entrypoint-initdb.d/03-v2.sql")
            .withCopyFileToContainer(
                    MountableFile.forHostPath(
                            "../../apps/monolith-local/src/main/resources/db/migration/V3__seguros_polizas_cuotas_siniestros.sql"),
                    "/docker-entrypoint-initdb.d/04-v3.sql")
            .withCopyFileToContainer(
                    MountableFile.forHostPath(
                            "../../apps/monolith-local/src/main/resources/db/migration/V4__sandbox_cbo_maintenance.sql"),
                    "/docker-entrypoint-initdb.d/05-v4.sql");

    @Test
    @DisplayName("E1: Verifica aislamiento 3-roles, EXPLAIN real, ANALYZE/CLUSTER y lectura física pageinspect")
    void enforcesThreeRoleIsolationAndMeasuresRealBeforeAfterExplain() throws Exception {
        try (HikariDataSource roDs = pool(POSTGRES.getJdbcUrl(), "querylandia_ro", "ql_ro_dev", true);
                HikariDataSource sbDs = pool(POSTGRES.getJdbcUrl(), "querylandia_sandbox", "ql_sandbox_dev", false)) {

            PostgresExplainAdapter explainAdapter = new PostgresExplainAdapter(
                    roDs, new ExplainJsonParser(JsonMapper.builder().build()));
            PostgresSandboxIndexAdapter sandboxAdapter = new PostgresSandboxIndexAdapter(sbDs);

            String extractSql =
                    "SELECT id, customer_id, created_at, total_amount FROM ql_sandbox.orders WHERE EXTRACT(YEAR FROM created_at) = 2025 AND EXTRACT(MONTH FROM created_at) = 12";
            var extractBefore = explainAdapter.executeExplainAndSample(extractSql);
            assertThat(extractBefore.summary().hasSeqScan()).isTrue();
            assertThat(extractBefore.summary().totalSharedBlocks()).isGreaterThan(300L);

            String partialSql =
                    "SELECT id, customer_id, created_at, total_amount FROM ql_sandbox.orders WHERE status = 'PENDING' ORDER BY created_at DESC LIMIT 20";
            var before = explainAdapter.executeExplainAndSample(partialSql);
            assertThat(before.summary().totalSharedBlocks()).isGreaterThan(50L);

            CreateIndexResponseDto created = sandboxAdapter.createIndex(new CreateIndexRequest(
                    "orders", List.of("created_at:desc"), List.of(), "status", "PENDING", IndexMethod.BTREE));
            assertThat(created.indexName()).startsWith("idx_ql_exp_");

            var after = explainAdapter.executeExplainAndSample(partialSql);
            assertThat(after.summary().totalSharedBlocks())
                    .isLessThan(before.summary().totalSharedBlocks());
            assertThat(after.summary().totalSharedBlocks()).isLessThan(30L);

            // Non-owner querylandia_sandbox MUST NOT be able to drop tables directly
            try (Connection c = sbDs.getConnection();
                    Statement st = c.createStatement()) {
                assertThatThrownBy(() -> st.execute("DROP TABLE ql_sandbox.orders"))
                        .isInstanceOf(Exception.class);
            }

            sandboxAdapter.dropIndex(created.indexName());

            // Verify real pageinspect B+Tree inspection as read-only role
            PostgresIndexMetadataAdapter indexMetaAdapter = new PostgresIndexMetadataAdapter(roDs);
            var ordersIdxStats = indexMetaAdapter.loadIndexStats("orders", "idx_orders_created_at");
            assertThat(ordersIdxStats.physicalSnapshot()).isNotNull();
            assertThat(ordersIdxStats.physicalSnapshot().source()).isEqualTo("PAGEINSPECT");
            assertThat(ordersIdxStats.physicalSnapshot().rootBlock()).isGreaterThan(0);
            assertThat(ordersIdxStats.physicalSnapshot().totalIndexPages()).isGreaterThan(0);
            assertThat(ordersIdxStats.physicalSnapshot().leaves()).isNotEmpty();
            assertThat(ordersIdxStats.physicalSnapshot().leaves().getFirst().sampleTid())
                    .isNotBlank();
            assertThat(ordersIdxStats
                            .physicalSnapshot()
                            .leaves()
                            .getFirst()
                            .keys()
                            .getFirst())
                    .doesNotStartWith("(");

            // Verify Seguros V3 tables + V4 ANALYZE / CLUSTER (REORG)
            var segBefore = explainAdapter.executeExplainAndSample(
                    "SELECT poliza_id, cliente_dni FROM ql_sandbox.polizas WHERE ramo = 'AUTO' AND sucursal = 'MENDOZA' AND estado = 'VIGENTE' AND fecha_emision >= 20260101");
            assertThat(segBefore.summary().hasSeqScan()).isTrue();

            CreateIndexResponseDto segIdx = sandboxAdapter.createIndex(new CreateIndexRequest(
                    "polizas",
                    List.of("ramo", "sucursal", "estado", "fecha_emision"),
                    List.of(),
                    null,
                    null,
                    IndexMethod.BTREE));
            MaintainTableResponseDto analyzed =
                    sandboxAdapter.maintainTable(new MaintainTableRequest("polizas", "ANALYZE", null));
            assertThat(analyzed.message()).contains("ANALYZE");
            MaintainTableResponseDto clustered =
                    sandboxAdapter.maintainTable(new MaintainTableRequest("polizas", "CLUSTER", segIdx.indexName()));
            assertThat(clustered.message()).contains("CLUSTER");

            sandboxAdapter.resetExperimentIndexes();
        }
    }

    private static HikariDataSource pool(String url, String user, String pass, boolean readOnly) {
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(url);
        cfg.setUsername(user);
        cfg.setPassword(pass);
        cfg.setReadOnly(readOnly);
        cfg.setAutoCommit(!readOnly);
        return new HikariDataSource(cfg);
    }
}
