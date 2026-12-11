# Spec — 08 · Harness SDD Completo, Puertos Agnósticos, Reglas Puras y B+Tree Físico (`pageinspect`)

**Estado:** approved

## Objetivo

Alinear el código y la metodología de ingeniería de QueryLand.IA eliminando todo acoplamiento a tablas fijas dentro de las reglas diagnósticas, renombrando puertos Hexagonales a nombres agnósticos del motor (`DatabaseExplainPort`, `SandboxDdlPort`), incorporando lectura física real del B+Tree en disco mediante `pageinspect` en PostgreSQL 17 (con fallback transparente a `pg_stats`), y adoptando el ciclo SDD completo (`docs/constitution.md`, `AGENTS.md` conciso, `sdd/in-progress/` y `sdd/archive/`) junto con historial Git limpio paso a paso.

## Escenarios

### E1: Puertos Hexagonales agnósticos y límites cerrados por ArchUnit
- **Dado:** El módulo `query-analyzer` define interfaces de salida en `application/port/out`.
- **Cuando:** Se compila y corre `HexagonalArchitectureTest`.
- **Entonces:** Los puertos se denominan `DatabaseExplainPort` y `SandboxDdlPort`, y `..domain..` mantiene 0 dependencias de Spring, JDBC o Jackson.

### E2: Reglas diagnósticas 100% genéricas sin tablas ni retos hardcodeados
- **Dado:** Se analiza cualquier consulta `SQL` (sobre tablas del sandbox o tablas externas nunca vistas) en backend Java o en `PGlite`.
- **Cuando:** `DiagnosticRuleEngine` / `evaluateDiagnostics` evalúa `PG-R01..PG-R08`.
- **Entonces:** No existe ninguna referencia fija a `orders`, `customers`, `polizas`, `cuotas`, `siniestros`, `ql_sandbox`, `fecha_emision` ni `region_customer`; los índices sugeridos y trampas de prefijo se infieren dinámicamente del plan `EXPLAIN`, `WHERE`, `ORDER BY` y `TableSchemaDto`.

### E3: Inspección física real del B+Tree mediante `pageinspect` en PostgreSQL 17
- **Dado:** El sandbox local corre sobre PostgreSQL 17 con extensión `pageinspect` y función `btree_inspect.read_btree_pages(p_schema, p_index)` `SECURITY DEFINER` otorgada a `querylandia_ro`.
- **Cuando:** Se inspecciona un índice B-Tree en `PostgreSQL Local` (`POST /api/v1/btree/inspect`).
- **Entonces:** La respuesta devuelve `inspectionSource = "PAGEINSPECT"`, `rootBlock`, `totalIndexPages`, páginas hoja físicas reales (`blockNumber`, `liveItems`, `sampleTid`, claves reales leídas del heap por `ctid`) y la UI muestra `🔬 Páginas reales (pageinspect)`.

### E4: Fallback transparente y honesto a `PG_STATS` en BD externa sin `pageinspect` o `Demo Navegador` (WASM)
- **Dado:** Se inspecciona un índice en una BD externa sin permisos/función `btree_inspect` o en modo `Demo Navegador` (`PGlite` WASM).
- **Cuando:** Falla o no aplica `btree_inspect.read_btree_pages`.
- **Entonces:** El inspector degrada sin error a `inspectionSource = "PG_STATS"` (`rootBlock = null`) y la UI muestra `📊 Estimado (pg_stats)`.

### E5: Harness SDD completo e historial Git limpio por etapas
- **Dado:** El repositorio contiene Constitución, `AGENTS.md` índice, plantilla + skills en `.agents/skills/`, plantillas `sdd/templates/` e histórico archivado en `sdd/archive/`.
- **Cuando:** Se cierra el cambio en `sdd/archive/` y se ordena la historia en `main`.
- **Entonces:** `.\scripts\verify.ps1` y `PostgresExplainIT` (`-Pintegration`) pasan con 0 fallos, el árbol final es idéntico byte a byte al estado verificado (`git diff` vacío contra backup) y la historia refleja el paso a paso metodológico.

## Fuera de alcance

- Requerir privilegios de superuser al rol `querylandia_ro` (siempre encapsulado en `SECURITY DEFINER`).
- Instalar `pageinspect` automáticamente en bases externas remotas de solo lectura.
