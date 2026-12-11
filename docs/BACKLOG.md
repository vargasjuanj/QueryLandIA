# Backlog & Seguimiento de Fases — QueryLand.IA

| Fase / Feature | Descripción | Spec / ADR | Estado |
| :--- | :--- | :--- | :--- |
| **Fase 0** | Harness AAIF, Docs, ADRs, Docker 3-roles + Flyway 50k seed, Boot 4 multi-módulo + ArchUnit, Angular 21 + CI | `ADR-0001..0004` | `done` |
| **F-01** | Motor `EXPLAIN` seguro (`READ ONLY + ROLLBACK` + JSqlParser), Grilla y Sandbox `SECURITY DEFINER` + RFC 7807 | `sdd/archive/01-explain-and-sandbox/spec.md` | `done` |
| **F-02** | 6+1 Estrategias puras sin acoplamiento de esquema (`Strategy`) + Comparador Antes vs. Después (`POST /api/v1/compare`) | `sdd/archive/02-diagnostics-and-comparator/spec.md` | `done` |
| **F-03** | Visualizador B+Tree físico (`pageinspect` `SECURITY DEFINER` + fallback honesto `pg_stats`) | `sdd/archive/03-btree-physical-inspector/spec.md` | `done` |
| **F-04** | Asistente IA Local (`Ollama` adaptativo + guías `PG-R01..R08` + `degradedMode` + `evals/`) | `sdd/archive/04-local-ai-coach/spec.md` | `done` |
| **F-05** | Frontend Angular 21 Zoneless Material 3 Dark/Light 4 Paneles (CodeMirror 6 + Árbol EXPLAIN + SVG B+Tree + `🔍 Diagnóstico`) | `sdd/archive/05-frontend-ide-and-wasm/spec.md` | `done` |
| **F-06** | Demo Pública Web `$0.00` (`PGliteBrowserEngine` WASM) lista para Cloudflare Pages | `sdd/archive/05-frontend-ide-and-wasm/spec.md` | `done` |
| **F-07** | Showcase Microservicios (`query-analyzer-service` + `ai-coach-service`) + AWS Emulator oficial + README pro | `sdd/archive/06-microservices-cloud-sim/spec.md` | `done` |
| **F-08** | Gimnasio SQL Autosuficiente (Constructor Manual de Índices, Retos B-Tree, Modo Sin Spoilers y Guía SQL) | `sdd/archive/07-sql-gym-cbo-and-external-pg/spec.md` | `done` |
| **F-09** | Tema Angular Material 3, Ollama Real Adaptativo, Limpieza de Boilerplate y Consolidación v1 (`QueryLand.IA`) | `sdd/archive/07-sql-gym-cbo-and-external-pg/spec.md` | `done` |
| **F-10** | Laboratorio SQL Real: Dataset Seguros (`polizas/cuotas/siniestros`), Modo SQL Libre, CBO `ANALYZE`/`CLUSTER`, Flujo B+Tree e Índices Redundantes | `sdd/archive/07-sql-gym-cbo-and-external-pg/spec.md` | `done` |
| **F-11** | Conector PostgreSQL Externo (Solo Lectura Local/SSL), Reglas Desacopladas, IA `3b` Clara y UX Sin Fricción | `sdd/archive/07-sql-gym-cbo-and-external-pg/spec.md` | `done` |
| **08 / F-12** | Harness SDD Completo (`docs/constitution.md`, `.agents/commands/`, `sdd/`), Puertos Agnósticos, Reglas Puras 0-Hardcode y B+Tree Físico (`pageinspect`) | `sdd/archive/08-pure-rules-pageinspect-and-harness/spec.md` | `done` |
