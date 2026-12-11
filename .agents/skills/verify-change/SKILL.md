---
name: verify-change
description: "Usala antes de cerrar cualquier tarea, responder al usuario con un PASS o realizar un commit de entrega."
---

# Protocolo de Verificación Determinista

Comprueba mecánicamente el cumplimiento de todas las barandas del proyecto. Desarrolla la sección El agente de `docs/constitution.md`.

## Cuándo aplica

- Antes de dar por terminada cualquier corrección ODD o cerrar/archivar un cambio SDD.

## Reglas

### Correr el gate unificado tras el último cambio real

Ejecutar `.\scripts\verify.ps1` en Windows (`./scripts/verify.sh` en Linux/CI), validando Spotless, los 7 módulos Maven (`HexagonalArchitectureTest` incluido), Vitest y `ng build`.

**Cómo se verifica:** observar `ALL VERIFY CHECKS PASSED (0 FAILURES)` sin ediciones posteriores.

### Validar integración PostgreSQL 17 cuando se modifica SQL, migraciones o adaptadores

Si el cambio toca `query-analyzer` o migraciones SQL y Docker está activo, ejecutar además `cd backend; .\mvnw.cmd -pl modules/query-analyzer -am verify -Pintegration`.

**Cómo se verifica:** `PostgresExplainIT` reporta 0 fallos ni errores y `git status` muestra solo archivos intencionales.

## Qué evitar

- No afirmar que algo pasa sin haber corrido las pruebas después del último cambio.
- No omitir pruebas de integración ni ocultar fallos de entorno con parches temporales.
