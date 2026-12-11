# Tasks — 08 · Harness SDD Completo, Puertos Agnósticos, Reglas Puras y B+Tree Físico

- [x] **T1:** Alinear Harness (`docs/constitution.md`, `AGENTS.md`, `docs/templates/skill.md`, `.agents/skills/`) y estructura `sdd/{templates,in-progress,archive}`.
- [x] **T2:** Renombrar puertos a `DatabaseExplainPort` y `SandboxDdlPort` y purgar 100% las referencias hardcodeadas en `domain/rule/` y `pglite/diagnostic-rules.ts` con tests `@DisplayName("E<n>: ...")`.
- [x] **T3:** Habilitar `pageinspect` vía `btree_inspect.read_btree_pages` `SECURITY DEFINER` en PostgreSQL 17, adaptarlo en backend (`PhysicalBTreeSnapshot`, `PostgresIndexMetadataAdapter`, `BTreeSampleBuilder`) y en UI (`BTreeVisualizerComponent`).
- [x] **T4:** Verificar en vivo (`monolith-local` + `pageinspect` + browser E2E en `PostgreSQL Local` y `Demo Navegador`) + `.\scripts\verify.ps1` + `PostgresExplainIT` (`-Pintegration`), y archivar en `sdd/archive/`.
- [x] **T5:** Reescribir el historial de `main` en commits cronológicos claros según la metodología del proyecto sin cambiar el árbol final verificado.
