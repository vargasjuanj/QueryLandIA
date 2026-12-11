# ADR-0002 — Seguridad PostgreSQL 17 mediante 3 Roles y Funciones `SECURITY DEFINER`

- **Estado:** Aceptada (2026-12-09)

## Contexto
QueryLandIA ejecuta `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` (que **sí ejecuta** la consulta) y además permite experimentar creando y eliminando índices para comparar el antes y el después. En PostgreSQL no existe `GRANT CREATE INDEX`: solo el `OWNER` de una tabla puede crear/borrar índices, y un `OWNER` también puede ejecutar `DROP TABLE`, `TRUNCATE` o `DELETE`.

## Decisión
Separar estrictamente **3 roles y 2 DataSources**:
1. `querylandia_owner`: único propietario de `ql_sandbox` y `sandbox_admin` (exclusivo para migraciones Flyway).
2. `querylandia_ro` (Pool #1): `SELECT` únicamente, `default_transaction_read_only=on`, `statement_timeout=5s`, `transaction_timeout=8s`, `lock_timeout=1s`, `temp_file_limit=64MB`, `REVOKE TEMP ON DATABASE`. Toda consulta pasa antes por validación AST (**JSqlParser**, single-`SELECT`) y termina con `ROLLBACK` forzado en `finally`.
3. `querylandia_sandbox` (Pool #2): cero privilegios DDL/DML sobre tablas; solo `EXECUTE` en funciones `SECURITY DEFINER` dentro de `sandbox_admin` (`SET search_path = pg_catalog, ql_sandbox`) que validan tabla/columnas en `pg_catalog`, fuerzan prefijo `idx_ql_exp_`, limitan cantidad de índices y corren `ANALYZE`.

## Consecuencias
- Ni un prompt malicioso al LLM ni un usuario del playground pueden borrar datos o ejecutar `Expression Index` arbitrarios (`pg_sleep()`).
