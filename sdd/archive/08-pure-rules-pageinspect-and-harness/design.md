# Design — 08 · Harness SDD Completo, Puertos Agnósticos, Reglas Puras y B+Tree Físico

## Módulos y contratos impactados

- **`docs/` y `AGENTS.md`:** `docs/constitution.md` (en minúsculas, reglas por viñetas), `AGENTS.md` reducido a índice, `docs/templates/skill.md`, actualización de `.agents/skills/*/SKILL.md` + `.agents/skills/solid/examples/strategy.md`, creación de `sdd/{templates,in-progress,archive}/` y retiro de `docs/CONSTITUTION.md` y `docs/features/`.
- **`shared-contracts`:** `BTreeVisualizationDto` suma `String inspectionSource`, `@Nullable Integer rootBlock` y `@Nullable Integer totalIndexPages`.
- **`query-analyzer` (`application` + `domain` + `infrastructure`):**
  - Renombre `PostgresExplainPort` → `DatabaseExplainPort` y `SandboxIndexPort` → `SandboxDdlPort`.
  - Purga total de ramas por tabla fija en `NonSargablePredicateRule`, `SeqScanLargeTableRule`, `FilterAfterIndexRule`, `HeapFetchCoveringRule`, `HighSortCostRule` y `PaginationAndAntiJoinRule`.
  - Nuevo `PhysicalBTreeSnapshot` + actualización de `IndexStatsSnapshot`, `PostgresIndexMetadataAdapter` (`btree_inspect.read_btree_pages`) y `BTreeSampleBuilder` (manejo real de 1, 2 o 3 niveles físicos y fallback `PG_STATS`).
- **`docker/init-roles.sql`:** extensión `pageinspect`, esquema `btree_inspect` y función read-only `btree_inspect.read_btree_pages(text, text)` `SECURITY DEFINER` con `GRANT EXECUTE` a `querylandia_ro`.
- **`frontend`:** paridad en `querylandia.models.ts`, limpieza de `pglite/diagnostic-rules.ts` (0 menciones a `orders`/`customers`/`ql_sandbox`), `btree-builder.ts` (`PG_STATS`), y `BTreeVisualizerComponent` con badge dinámico (`🔬 Páginas reales (pageinspect)` vs `📊 Estimado (pg_stats)`) + layout dinámico de nodos y badges de bloque físico.
