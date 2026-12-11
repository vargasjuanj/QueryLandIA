# Spec — 02 · Diagnóstico Determinista y Comparador Antes vs Después (F-02)

**Estado:** archived

## Objetivo

Analizar planes JSON de `EXPLAIN` mediante estrategias independientes (`PG-R01..PG-R08` implementando `DiagnosticRuleStrategy`) y comparar el plan guardado ("Antes") contra un plan candidato midiendo reducción porcentual de bloques compartidos, tiempo de ejecución y eliminación de `Sort` / `Seq Scan`.

## Escenarios cubiertos
- **E1:** Detección de predicados no-SARGables (`PG-R01`), `Seq Scan` (`PG-R02`), descarte tras índice / prefijo invertido (`PG-R03`), saltos al Heap (`PG-R04`), paginación `OFFSET` / anti-join (`PG-R05`), `Sort` explícito (`PG-R06`), desvíos de estimación (`PG-R07`) y redundancia/sobre-indexación (`PG-R08`).
- **E2:** `PlanDiffEngine` (`POST /api/v1/compare`) calcula delta exacto de bloques (`SHARED_BLOCKS`) y veredicto (`IMPROVED` / `UNCHANGED` / `REGRESSED`).
