# Arquitectura Técnica — QueryLandIA

## 1. Visión de Alto Nivel: 3 Modos, $0.00 Garantizado

1. **Modo 1 — Demo Pública Web (`Cloudflare Pages + PGlite WASM`):** Angular 21 corriendo PostgreSQL real en WebAssembly dentro del navegador del visitante (`$0.00`, 0 cold start, 0 riesgo de DoS en BD compartida).
2. **Modo 2 — App Local Privada (`monolith-local` + Postgres 17 + Ollama):** 1 sola JVM liviana empaquetando `query-analyzer` + `ai-coach` con comunicación *in-process*.
3. **Modo 3 — Showcase Microservicios + AWS Emulator (`cloud-sim`):** 2 servicios independientes (`query-analyzer-service` Fast Path 20–300ms + `ai-coach-service` Slow Path 5–60s) con Resilience4j Circuit Breaker, **AWS Emulator oficial** (`github.com/aws/aws-emulator`, puerto `9297`, SQS vía AWS SDK v2) y OpenTelemetry/Jaeger.

## 2. Arquitectura Frontend Angular 21 (`core / shared / features / layout`)
- **`core/`:** modelos de contratos HTTP/engine (`models/`), puertos y adaptadores (`BackendHttpEngine` vs. `PGliteBrowserEngine` modularizado en `pglite/`), y estado reactivo 100% Signals (`WorkspaceStore`).
- **`shared/`:** componentes genéricos reutilizables y dinámicos (`DataTableComponent`, `StatusBadgeComponent`, `MetricChipComponent`, `PanelHeaderComponent`, `EmptyStateComponent`) + pipes (`IndexSignaturePipe`), con archivos separados `.component.ts` / `.component.html` / `.component.scss`.
- **`layout/` & `features/`:** componentes de negocio desacoplados en `.ts` / `.html` / `.scss` comunicándose vía `WorkspaceStore`.

## 3. Arquitectura Interna Hexagonal + Multi-Módulo Maven

```mermaid
flowchart LR
    UI["Angular 21 Material 3 IDE (CodeMirror 6 + SVG Explain + SVG B+Tree + Drawer IA)"]
    PORT_FE{"QueryEnginePort (TS)"}
    PGLITE["Demo Navegador (PGlite WASM)"]
    API["apps/monolith-local OR API Gateway (:8080)"]

    QA["modules/query-analyzer (Hexagonal: Domain + Strategy Rules + JSqlParser + BTreeBuilder)"]
    AC["modules/ai-coach (Hexagonal: 3-Layer Pipeline + PG-R01..R08 + Ollama Adapter)"]
    SC["modules/shared-contracts (DTOs Records)"]

    PG_RO[("PG 17: querylandia_ro (READ ONLY + ROLLBACK)")]
    PG_SB[("PG 17: querylandia_sandbox (SECURITY DEFINER)")]
    OLLAMA["Ollama Local (:11434 qwen2.5-coder:3b / qwen3:8b)"]

    UI --> PORT_FE
    PORT_FE -.-> PGLITE
    PORT_FE -.-> API
    API --> QA
    API --> AC
    QA --> SC
    AC --> SC
    QA --> PG_RO
    QA --> PG_SB
    AC --> OLLAMA
```

### Reglas de Dependencia Verificadas por `HexagonalArchitectureTest` (ArchUnit JUnit 6)
- `..domain..` NO puede depender de `org.springframework..`, `java.sql..`, `javax.sql..`, `tools.jackson..`, `com.fasterxml.jackson..`, ni `..infrastructure..`.
- `..application..` NO puede depender de `..infrastructure..`.
- `com.querylandia.analyzer..` NO puede acceder a `..coach.infrastructure..` ni `..coach.domain..` (y viceversa): solo interactúan vía `shared-contracts` y puertos explícitos.
- Prohibido field injection (`@Autowired` en campos).

## 3. Seguridad Sandbox PostgreSQL 17 (3 Roles)
- **`querylandia_owner`:** único dueño de `ql_sandbox` y `sandbox_admin` (solo Flyway al inicio).
- **`querylandia_ro`:** `default_transaction_read_only=on`, `statement_timeout=5s`, `transaction_timeout=8s`, `lock_timeout=1s`, `temp_file_limit=64MB`, `REVOKE TEMP ON DATABASE`. Toda query pasa antes por `SqlSafetyValidator` (JSqlParser AST).
- **`querylandia_sandbox`:** sin privilegios DDL/DML directos sobre tablas; solo `EXECUTE` en `sandbox_admin.create_experiment_index`, `drop_experiment_index`, `list_experiment_indexes` y `reset_experiment_indexes` (`SECURITY DEFINER`, `SET search_path = pg_catalog, ql_sandbox`, prefijo forzado `idx_ql_exp_`, tope de 10 índices).

## 4. Pipeline Anti-Alucinación de IA Local (`ai-coach`)
1. **Capa 1 — Evidencia Empírica:** SQL + índices actuales + JSON de `EXPLAIN (ANALYZE, BUFFERS)` + `Shared Blocks` + `Rows Removed`.
2. **Capa 2 — Diagnósticos Deterministas (Java):** Hallazgos ya medidos (`PG-R01..PG-R08`) que no dependen del LLM.
3. **Capa 3 — Conocimiento Curado (*Use The Index, Luke*):** Reglas `PG-R01..PG-R08` en `knowledge/postgres/`.
4. **Post-validación obligatoria:** Cualquier índice sugerido por Ollama se contrasta contra columnas existentes de `ql_sandbox` y se aplica mediante el DTO estructurado (`SECURITY DEFINER`), nunca como DDL arbitrario.
