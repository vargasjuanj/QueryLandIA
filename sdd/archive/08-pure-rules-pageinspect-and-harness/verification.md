# Verification — 08 · Harness SDD Completo, Puertos Agnósticos, Reglas Puras y B+Tree Físico

| Escenario | Evidencia | Resultado |
| :---: | :--- | :--- |
| E1 | `HexagonalArchitectureTest` (ArchUnit JUnit 6, 6 reglas incluyendo bloqueo de adaptadores en controllers) + `DatabaseExplainPort` / `SandboxDdlPort` | pasó |
| E2 | `DiagnosticRuleEngineTest` (7/7), `pglite-diagnostics.spec.ts` (5/5), fix CTE sin falsos positivos y grep 0 hardcodes en Java/TS | pasó |
| E3 | `PostgresExplainIT` (1/1 `postgres:17-alpine`) + `pageinspect` vivo (`Root Blk #3 · 139 págs físicas` como `querylandia_ro`) + captura `01-postgresql-local-pageinspect.png` | pasó |
| E4 | `BTreeSampleBuilderTest` (5/5) + capturas `03-conectar-pg-externo-ro.png` y `04-demo-navegador-wasm.png` mostrando fallback honesto `pg_stats` | pasó |
| E5 | `.\scripts\verify.ps1` (`ALL VERIFY CHECKS PASSED (0 FAILURES)`), `02-ia-coach-ollama-real.png` (`qwen2.5-coder:3b`) y reescritura `main` con 0 diff vs `backup/pre-rewrite` | pasó |
