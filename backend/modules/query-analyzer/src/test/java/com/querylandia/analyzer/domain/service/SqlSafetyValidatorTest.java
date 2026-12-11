package com.querylandia.analyzer.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.querylandia.analyzer.domain.exception.InvalidSqlSafetyException;
import com.querylandia.contracts.ChallengeDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SqlSafetyValidatorTest {

    private final SqlSafetyValidator validator = new SqlSafetyValidator();

    @Test
    @DisplayName("E1: Acepta los 10 retos integrados y normaliza punto y coma final")
    void acceptsAllTenBuiltInChallenges() {
        assertThat(ChallengeCatalog.all()).hasSize(10);
        for (ChallengeDto challenge : ChallengeCatalog.all()) {
            String normalized = validator.validateAndNormalizeSelect(challenge.initialSql());
            assertThat(normalized).isNotBlank();
            assertThat(normalized).doesNotEndWith(";");
        }
    }

    @Test
    @DisplayName("E2: Permite CTEs WITH, JOIN y funciones ventana de solo lectura")
    void acceptsReadOnlyCteAndJoinInsideSandbox() {
        String sql = """
                WITH recent_orders AS (
                    SELECT o.id, o.customer_id, o.total_amount
                    FROM ql_sandbox.orders o
                    WHERE o.created_at >= '2025-11-01'
                )
                SELECT r.id, c.full_name, r.total_amount
                FROM recent_orders r
                JOIN ql_sandbox.customers c ON c.id = r.customer_id
                LIMIT 20;""";

        assertThat(validator.validateAndNormalizeSelect(sql)).contains("recent_orders");
        assertThat(validator.validateAndNormalizeSelect(
                        "SELECT COUNT(*), ROW_NUMBER() OVER (ORDER BY id DESC) FROM ql_sandbox.orders LIMIT 5;"))
                .contains("COUNT(*)");
    }

    @Test
    @DisplayName("E3: Bloquea sentencias DML/DDL destructivas (DELETE, UPDATE, DROP, TRUNCATE, INSERT)")
    void rejectsMutatingDmlAndDdlStatements() {
        for (String malicious : new String[] {
            "DELETE FROM ql_sandbox.orders WHERE id = 1",
            "UPDATE ql_sandbox.orders SET status = 'PAID'",
            "DROP TABLE ql_sandbox.orders",
            "TRUNCATE TABLE ql_sandbox.orders",
            "INSERT INTO ql_sandbox.orders (customer_id, status, region, created_at, total_amount, notes) VALUES (1, 'PAID', 'AR', now(), 10, 'x')"
        }) {
            assertThatThrownBy(() -> validator.validateAndNormalizeSelect(malicious))
                    .isInstanceOf(InvalidSqlSafetyException.class);
        }
    }

    @Test
    @DisplayName("E4: Bloquea CTEs modificadores y múltiples sentencias encadenadas")
    void rejectsModifyingCteAndMultipleStatements() {
        assertThatThrownBy(() -> validator.validateAndNormalizeSelect(
                        "WITH deleted AS (DELETE FROM ql_sandbox.orders RETURNING id) SELECT * FROM deleted"))
                .isInstanceOf(InvalidSqlSafetyException.class);

        assertThatThrownBy(() -> validator.validateAndNormalizeSelect(
                        "SELECT id FROM ql_sandbox.orders LIMIT 1; DROP TABLE ql_sandbox.orders"))
                .isInstanceOf(InvalidSqlSafetyException.class);
    }

    @Test
    @DisplayName("E5: Bloquea funciones peligrosas (pg_sleep), pg_catalog y SQL excesivo")
    void rejectsDangerousFunctionsAndUnauthorizedTables() {
        assertThatThrownBy(() ->
                        validator.validateAndNormalizeSelect("SELECT pg_sleep(10), id FROM ql_sandbox.orders LIMIT 1"))
                .isInstanceOf(InvalidSqlSafetyException.class);

        assertThatThrownBy(() -> validator.validateAndNormalizeSelect("SELECT rolname FROM pg_catalog.pg_roles"))
                .isInstanceOf(InvalidSqlSafetyException.class);

        assertThatThrownBy(() -> validator.validateAndNormalizeSelect("SELECT " + "a".repeat(33_000)))
                .isInstanceOf(InvalidSqlSafetyException.class);
    }

    @Test
    @DisplayName("E6: Permite tablas dinámicas de esquemas externos manteniendo bloqueo DDL y pg_sleep")
    void acceptsExternalDynamicSchemaTablesAndStillBlocksDdlOrFunctions() {
        java.util.Set<String> extTables = java.util.Set.of("productos_ext", "public.productos_ext");
        String sql = "SELECT id, nombre FROM public.productos_ext WHERE categoria = 'A' LIMIT 10;";
        assertThat(validator.validateAndNormalizeSelect(sql, extTables)).contains("productos_ext");

        assertThatThrownBy(() -> validator.validateAndNormalizeSelect("DROP TABLE public.productos_ext", extTables))
                .isInstanceOf(InvalidSqlSafetyException.class);
        assertThatThrownBy(
                        () -> validator.validateAndNormalizeSelect("SELECT pg_sleep(5) FROM productos_ext", extTables))
                .isInstanceOf(InvalidSqlSafetyException.class);
        assertThatThrownBy(() -> validator.validateAndNormalizeSelect("SELECT * FROM otra_tabla", extTables))
                .isInstanceOf(InvalidSqlSafetyException.class);
    }
}
