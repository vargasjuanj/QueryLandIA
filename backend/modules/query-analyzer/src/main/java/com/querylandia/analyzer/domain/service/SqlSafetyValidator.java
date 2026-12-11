package com.querylandia.analyzer.domain.service;

import com.querylandia.analyzer.domain.exception.InvalidSqlSafetyException;
import java.util.Locale;
import java.util.Set;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SelectVisitor;
import net.sf.jsqlparser.statement.select.WithItem;
import net.sf.jsqlparser.util.TablesNamesFinder;
import net.sf.jsqlparser.util.deparser.ExpressionDeParser;
import net.sf.jsqlparser.util.deparser.SelectDeParser;

/**
 * Pure AST safety guardrail enforcing single-statement SELECT/WITH queries limited to ql_sandbox tables.
 */
public class SqlSafetyValidator {

    private static final int MAX_SQL_LENGTH = 32_768;

    private static final Set<String> ALLOWED_TABLES = Set.of(
            "orders", "ql_sandbox.orders",
            "customers", "ql_sandbox.customers",
            "polizas", "ql_sandbox.polizas",
            "cuotas", "ql_sandbox.cuotas",
            "siniestros", "ql_sandbox.siniestros");

    private static final Set<String> BLOCKED_FUNCTIONS = Set.of(
            "pg_sleep",
            "pg_sleep_for",
            "pg_sleep_until",
            "set_config",
            "current_setting",
            "pg_read_file",
            "pg_read_binary_file",
            "pg_ls_dir",
            "pg_stat_file",
            "pg_terminate_backend",
            "pg_cancel_backend",
            "pg_reload_conf",
            "lo_import",
            "lo_export",
            "lo_get",
            "lo_put",
            "dblink",
            "dblink_exec",
            "dblink_connect",
            "pg_advisory_lock",
            "pg_advisory_xact_lock",
            "query_to_xml",
            "txid_current");

    public String validateAndNormalizeSelect(String rawSql) {
        return validateAndNormalizeSelect(rawSql, ALLOWED_TABLES);
    }

    public String validateAndNormalizeSelect(String rawSql, Set<String> dynamicAllowedTables) {
        if (rawSql == null || rawSql.isBlank()) {
            throw new InvalidSqlSafetyException("La consulta SQL no puede estar vacía.");
        }
        String trimmed = rawSql.trim();
        if (trimmed.length() > MAX_SQL_LENGTH) {
            throw new InvalidSqlSafetyException(
                    "La consulta SQL excede el límite de " + MAX_SQL_LENGTH + " caracteres.");
        }
        while (trimmed.endsWith(";")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty()) {
            throw new InvalidSqlSafetyException("La consulta SQL no puede estar vacía.");
        }

        Statements statements;
        try {
            statements = CCJSqlParserUtil.parseStatements(trimmed);
        } catch (JSQLParserException ex) {
            throw new InvalidSqlSafetyException("Error de sintaxis SQL: " + rootCauseMessage(ex), ex);
        }

        if (statements.getStatements() == null || statements.getStatements().size() != 1) {
            throw new InvalidSqlSafetyException("Solo se permite una única sentencia SELECT o WITH por ejecución.");
        }

        Statement stmt = statements.getStatements().getFirst();
        if (!(stmt instanceof Select select)) {
            throw new InvalidSqlSafetyException("Solo se permiten consultas SELECT / WITH de solo lectura.");
        }

        if (stmt.getFeatures() != null
                && (stmt.getFeatures().modifiesData() || stmt.getFeatures().modifiesSchema())) {
            throw new InvalidSqlSafetyException("Se rechazó una consulta con capacidad de modificación (CTE o DML).");
        }

        if (select.getWithItemsList() != null) {
            for (WithItem<?> withItem : select.getWithItemsList()) {
                if (withItem.getSelect() == null) {
                    throw new InvalidSqlSafetyException("Solo se permiten CTEs SELECT de solo lectura.");
                }
            }
        }

        validateTables(select, dynamicAllowedTables);
        validateFunctions(select);
        return trimmed;
    }

    private void validateTables(Select select, Set<String> dynamicAllowedTables) {
        Set<String> effectiveAllowed = (dynamicAllowedTables == null || dynamicAllowedTables.isEmpty())
                ? ALLOWED_TABLES
                : dynamicAllowedTables;
        Set<String> cteNames = new java.util.HashSet<>();
        if (select.getWithItemsList() != null) {
            for (WithItem<?> wi : select.getWithItemsList()) {
                if (wi.getAlias() != null && wi.getAlias().getName() != null) {
                    cteNames.add(wi.getAlias()
                            .getName()
                            .replace("\"", "")
                            .toLowerCase(Locale.ROOT)
                            .trim());
                }
            }
        }
        TablesNamesFinder<Void> finder = new TablesNamesFinder<>();
        Set<String> tableNames = finder.getTables((Statement) select);
        if (tableNames == null || tableNames.isEmpty()) {
            throw new InvalidSqlSafetyException("La consulta debe referenciar tablas válidas del esquema activo.");
        }
        for (String table : tableNames) {
            String normalized = table.replace("\"", "").toLowerCase(Locale.ROOT).trim();
            if (!effectiveAllowed.contains(normalized) && !cteNames.contains(normalized)) {
                String sampleAllowed = effectiveAllowed.stream()
                        .filter(t -> !t.contains("."))
                        .sorted()
                        .limit(8)
                        .collect(java.util.stream.Collectors.joining(", "));
                throw new InvalidSqlSafetyException(
                        "Tabla no permitida: '" + table + "'. Tablas visibles en este esquema: " + sampleAllowed + ".");
            }
        }
    }

    private void validateFunctions(Select select) {
        ExpressionDeParser exprChecker = new ExpressionDeParser() {
            @Override
            public <S> StringBuilder visit(Function function, S context) {
                String fnName = function.getName() == null
                        ? ""
                        : function.getName()
                                .replace("\"", "")
                                .toLowerCase(Locale.ROOT)
                                .trim();
                if (BLOCKED_FUNCTIONS.contains(fnName) || fnName.startsWith("pg_")) {
                    throw new InvalidSqlSafetyException(
                            "Función bloqueada por política de seguridad del sandbox: " + function.getName());
                }
                return super.visit(function, context);
            }
        };
        SelectDeParser selectDeParser = new SelectDeParser(exprChecker, new StringBuilder());
        exprChecker.setSelectVisitor(selectDeParser);
        select.accept((SelectVisitor<StringBuilder>) selectDeParser, null);
    }

    private static String rootCauseMessage(Throwable ex) {
        Throwable cur = ex;
        while (cur.getCause() != null) {
            cur = cur.getCause();
        }
        return cur.getMessage() != null ? cur.getMessage() : ex.getMessage();
    }
}
