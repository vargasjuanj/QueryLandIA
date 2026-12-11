# Changelog — QueryLand.IA

Formato basado en *Keep a Changelog*.

## [1.0.0] - 2026-12-10

### Añadido en la consolidación final (SDD 08 — Harness Completo, Puertos Agnósticos, Reglas Puras & `pageinspect`)
- **Harness SDD completo (`docs/constitution.md` + `.agents/commands/` + `sdd/`):** `AGENTS.md` reducido a índice maestro, constitución técnica en minúscula (`docs/constitution.md`), plantilla estándar [`docs/templates/skill.md`](docs/templates/skill.md) aplicada a las 8 skills (incluyendo ejemplos `solid/examples/strategy.md`), 6 comandos SDD (`.agents/commands/{spec,design,tasks,apply,verify,archive}.md`) y ciclo archivado en [`sdd/archive/`](sdd/archive/).
- **Puertos Hexagonales agnósticos y reglas puras sin hardcoding:** renombres `DatabaseExplainPort` y `SandboxDdlPort`, nueva regla ArchUnit contra acceso adapter desde controllers (`HexagonalArchitectureTest`), eliminación total de referencias hardcodeadas a tablas/retos en `PG-R01..R08` (Java y `pglite/diagnostic-rules.ts`), corrección de falsos positivos `PG-R01` sobre CTEs (`extractScopedWherePredicates`) y validación 400 RFC 7807 enriquecida con mapa `errors` por campo en `GlobalExceptionHandler`.
- **Inspección física B+Tree con PostgreSQL 17 `pageinspect`:** nueva función `btree_inspect.read_btree_pages` `SECURITY DEFINER` (`docker/init-roles.sql`), soporte físico de árboles de 1/2/3 niveles (`PhysicalBTreeSnapshot`, `Root Blk #... · N págs físicas`) con fallback honesto automático a `pg_stats` en BDs externas sin extensión y en `Demo Navegador` WASM.
- **Pulido visual y evidencias reales:** ajuste de wrapping en botones largos `.apply-btn` dentro del drawer `🔍 Diagnóstico`, 4 capturas de viewport limpio y GIF animado en [`docs/screenshots/`](docs/screenshots/).

### Agregado (F-11 & Consolidación Product-Ready)
### Conector PG Externo, Reglas Desacopladas y UX Sin Fricción (`F-11`)
- **Conector PostgreSQL Externo en Modo Solo Lectura (`🔌 Conectar PG`):** modal dedicada (`host`, `port`, `database`, `schema`, `username`, `password`, SSL opcional para Neon/Supabase/RDS) respaldada por `ActiveReadOnlyConnectionRegistry` (swap atómico de `HikariDataSource` con credenciales solo en memoria, `BEGIN READ ONLY` + `SET LOCAL statement_timeout` + `SET LOCAL search_path` + `ROLLBACK`), validación AST dinámica de tablas reales del esquema conectado y bloqueo estricto HTTP `422` ante cualquier intento de modificar índices o ejecutar `ANALYZE`/`CLUSTER` en bases externas.
- **Reglas de Plan Sin Hardcodeos ni Ruido (`PG-R01..R08`):** eliminación total de sugerencias acopladas a `orders` o `ql_sandbox` cuando se analizan tablas externas desconocidas; `BadRowEstimateRule` (`PG-R07`) acotada al peor desvío (`>= 10x` y `>= 50` filas), `OverIndexingDmlRule` (`PG-R08`) limitada a las tablas consultadas y motor deduplicado con tope de 6 hallazgos priorizados.
- **Asistente IA Claro (`qwen2.5-coder:3b` por defecto):** secciones llanas (`🔍 Qué está pasando`, `💡 Por qué pasó`, `🛠️ Qué te conviene hacer`), chat IA movido arriba del drawer con 3 chips de pregunta rápida, DDL copiable (`📋 Copiar CREATE INDEX`) en modo Solo Lectura, eliminación de re-disparos automáticos tras crear índices y timeout de `90s` con `num_ctx: 2048`.
- **Honestidad Total de Modos & UX Limpia:** barra superior explícita `🎯 Retos (10)` | `⚡ SQL Libre` | `🔌 Conectar PG`; en `Demo Navegador` (PGlite WASM) se oculta Ollama, `Conectar PG` y el chat falso para mostrar un aviso claro del motor en RAM y botón `🔍 Diagnóstico`; corrección de desborde de `▶ Ejecutar` sobre `Árbol EXPLAIN`, sello de corrida vivo (`✓ HH:MM:SS · X.XX ms`), comparación clara `📊 Guardar "Antes"` / `Comparando vs Antes (X blks) ✕` y remoción de jerga críptica (`Deterministas`, `PEV2`).

### Laboratorio SQL Real, CBO y Branding `QueryLand.IA` (`F-10`)
- **Dataset Realista de Seguros (`V3`: 10k / 60k / ~3.3k):** nuevas tablas `polizas`, `cuotas` y `siniestros` en 17 sucursales (`g % 17`, ~25% cuotas impagas) junto con **Retos 9 y 10** (`Seguros Q1` con CTE + JOIN + aritmética no-SARGable `fecha_emision / 10000 = 2026`, y `Seguros Q2` Anti-Join `NOT EXISTS` + `FETCH FIRST 10 ROWS ONLY`) y calibración de **Retos 5 y 7** con índices `INCLUDE` cubrientes (**10/10 retos superados empíricamente** contra PostgreSQL 17).
- **Modo `⚡ SQL Libre` y Constructor B-Tree Dinámico (`➕ Índice`):** permite ejecutar consultas SQL arbitrarias sobre las 5 tablas sin banner de reto y construir índices B-Tree (`ASC`/`DESC`, `INCLUDE`, `WHERE` parcial) sobre todas las tablas del sandbox, eliminando `HASH`.
- **Mantenimiento CBO en Vivo (`V4`) y Pesos Reales:** tamaño real en disco (`pg_relation_size`, KB/MB) por tabla e índice + botones `📊 ANALYZE` (`RUNSTATS`) y `🧲 CLUSTER` (`REORG`) ejecutados vía `SECURITY DEFINER`, y callout de autonomía del CBO + 10 patrones en `📖 Guía EXPLAIN & DB2`.
- **Reglas Refinadas (`PG-R01` aritmético y `PG-R08` redundancia por prefijo):** detección de operaciones aritméticas sobre columnas en `WHERE` e índices B-Tree cubiertos por otro índice con el mismo prefijo izquierdo.
- **IA Local Rápida (`qwen2.5-coder:1.5b`) y Progreso M3:** prompt acotado a las tablas referenciadas en la consulta (`Rule 7`), indicador de progreso Material 3 + aviso de espera en `✨ IA Coach` y barra superior, y jerarquía visual orgánica en el B+Tree (raíz oscura, ramas marrones, hojas verdes y flechas esmeralda del flujo activo) bajo el branding **`QueryLand.IA`**.

### Consolidación v1 (`F-09` & `ADR-0006`)
- **Tema Angular Material 3 (`Cyan` + `Orange`, Claro/Oscuro):** migración completa de variables CSS ad-hoc a `@angular/material` M3 (`--mat-sys-*`, `MatButtonModule`, `MatTooltipModule`) con toggle `☀️/🌙` desde la barra superior.
- **Ollama Local Real Adaptativo:** `OllamaLocalAiAdapter` detecta si el modelo soporta razonamiento (`qwen3`, `deepseek-r1`, etc.) antes de enviar `"think": false`, corrigiendo el HTTP 400 silencioso en `qwen2.5-coder:3b` y sumando `OllamaLocalAiAdapterTest`.
- **Branding v1 y Limpieza de Boilerplate:** unificación de artefactos Maven a `1.0.0`, eliminación de `"v2"` y referencias visibles a libros externos en la UI/prompts, etiquetas claras (`Demo Navegador` vs `PostgreSQL Local`) y borrado de archivos plantilla (`app.routes.ts`, `frontend/.vscode/`, `frontend/README.md`).

## [2.2.0] - 2026-12-10
### Agregado y Mejorado
- **Harness Agéntico AAIF Completo (`docs/constitution.md` + 8 Skills):** separación explícita entre `AGENTS.md` conciso (mapa del repositorio), `docs/constitution.md` (reglas de arquitectura Hexagonal, capas, persistencia, errores RFC 7807 y tests) y 8 skills estandarizadas con `Cuándo aplica`, `Reglas`, `Qué evitar` y `Cómo se verifica` (`feature-spec`, `spring4-pg-guardrails`, `error-handling`, `solid`, `clean-code`, `dto-mapping`, `testing`, `verify-change`).
- **Gimnasio SQL Autosuficiente (`F-08`):**
  - **Constructor Manual de Índices (`➕ Índice`):** modal Zoneless para crear índices B-Tree/Hash con orden `ASC`/`DESC`, columnas `INCLUDE` y predicados `WHERE` parciales directamente sobre `SECURITY DEFINER` (`Backend Local`) o `sql-guard` (`PGlite`), incluso permitiendo probar índices subóptimos.
  - **Catálogo de 8 Retos (Luke + Drill SQL):** suma `JOIN` VIP + pendientes parcial (`Reto 5`), Anti-Join `COUNT(*)=0` vs `NOT EXISTS` (`Reto 6`), Top-1 por grupo con `ROW_NUMBER()` (`Reto 7`) y paginación `OFFSET` vs `Keyset` (`Reto 8`), con regla determinista `PG-R05` en backend Java y `PGlite`.
  - **Modo Práctica Sin Spoilers & `📖 Guía EXPLAIN & DB2`:** botón ocultable `💡 Ver pista`, badge empírico `✅ Reto superado` contra `targetMaxBlocks`, tabla de equivalencias PostgreSQL ↔ IBM DB2 (`AS/400`/`LUW`) ↔ SQL Server y accesos directos a los 8 retos.
- **Fix AST JSqlParser 5.4 (`SqlSafetyValidator`):** reemplazo de `mayModifyData()` (que bloqueaba funciones SQL estándar como `COUNT(*)` y `ROW_NUMBER()`) por `modifiesData() || modifiesSchema()` junto con verificación explícita de CTEs `WithItem` sin pérdida de seguridad DDL/DML.

## [2.1.0] - 2026-12-10
### Cambios y Mejoras
- **AWS Emulator Oficial (`ADR-0005`):** reemplazo de LocalStack + Terraform por `github.com/aws/aws-emulator` (`docker/aws-emulator.Dockerfile`, puerto `9297`, licencia abierta CC0, sin tokens) con inicialización idempotente de colas SQS vía AWS SDK v2.
- **Refactor Frontend `core / shared / features / layout`:** separación estricta `.component.ts` / `.component.html` / `.component.scss`, capa reutilizable `shared/` (`DataTableComponent`, `StatusBadgeComponent`, `MetricChipComponent`, `PanelHeaderComponent`, `EmptyStateComponent`, `IndexSignaturePipe`) y modularización del motor `core/engine/pglite/`.
- **Limpieza y Documentación en Español:** eliminación de clases vacías `*Anchor.java` de Fase 0, traducción al español de `AGENTS.md`, skills y specs, actualización de `ADR-0003` -> `ADR-0005` y verificación real de `PostgresExplainIT` contra PostgreSQL 17 en Docker.

## [2.0.0] - 2026-12-10
### Agregado
- **Harness AAIF (`AGENTS.md` + `.agents/skills/`):** ADRs (`0001..0004`), requerimientos (`REQUIREMENTS.md`), arquitectura (`ARCHITECTURE.md`), guía evolutiva (`WORKFLOW_EVOLUTION.md`), specs por feature (`F-01..F-07`) y CI en GitHub Actions.
- **Motor PostgreSQL 17 seguro (`F-01`):** separación de 3 roles (`owner`, `ro`, `sandbox`), funciones PL/pgSQL `SECURITY DEFINER`, validación AST vía **JSqlParser 5.4**, ejecución `BEGIN READ ONLY + ROLLBACK`, semilla determinista de 50.000 pedidos (`Flyway`) y errores RFC 7807 `ProblemDetail`.
- **Diagnóstico Determinista y Comparador (`F-02`):** 7 estrategias (`PG-R01..R08`, `Strategy`), `PlanDiffEngine` y endpoint `POST /api/v1/compare`.
- **Visualizador B+Tree Representativo (`F-03`):** `BTreeSampleBuilder` + `PostgresIndexMetadataAdapter` (`pg_indexes` + `pg_stats` + `POST /api/v1/btree/inspect`).
- **Asistente IA Local (`F-04`):** integración con Ollama (`/api/chat` con `"think": false` y JSON Schema), 8 reglas de *Use The Index, Luke* en Markdown, `AiSuggestionValidator` anti-alucinaciones, fallback determinista `degradedMode: true` y suite de 15 casos dorados en `evals/cases.json`.
- **Frontend Angular 21 Zoneless Dark-IDE y Demo Web `$0.00` (`F-05`, `F-06`):** CodeMirror 6 SQL, árbol PEV2 con tarjetas HTML y aristas Bézier SVG logarítmicas, B+Tree SVG interactivo, drawer `✨ IA` con `⚡ Aplicar índice y medir`, y motor `@electric-sql/pglite` WASM en navegador listo para Cloudflare Pages.
- **Showcase Microservicios + Cloud-Sim AWS (`F-07`):** `query-analyzer-service` (`:8081`, Resilience4j CircuitBreaker/TimeLimiter + AWS SDK v2 SQS opcional) y `ai-coach-service` (`:8082`), perfil Docker `cloud-sim` (Nginx + AWS Emulator + Jaeger).
