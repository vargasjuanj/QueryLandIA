# Spec — 01 · Motor EXPLAIN Seguro y Sandbox 3 Roles (F-01)

**Estado:** archived

## Objetivo

Ejecutar `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` y grilla acotada sobre PostgreSQL 17 con seguridad estricta de 3 roles (`querylandia_owner`, `querylandia_ro`, `querylandia_sandbox`), validación AST JSqlParser (`SELECT`/`WITH` único), ejecución `BEGIN READ ONLY + ROLLBACK`, funciones DDL `SECURITY DEFINER` (`sandbox_admin.*`) y errores RFC 7807 `ProblemDetail`.

## Escenarios cubiertos
- **E1:** Consultas DML/DDL o multi-sentencia son bloqueadas antes de tocar la BD (`400 UNSUPPORTED_SQL`).
- **E2:** `querylandia_ro` ejecuta `SELECT`/`EXPLAIN` en transacción read-only con rollback obligatorio y timeout 5s.
- **E3:** Creación/borrado de índices experimentales (`idx_ql_exp_*`) opera solo vía `SECURITY DEFINER` con tope de 10 índices y falla directa bloqueada (`PostgresExplainIT`).
