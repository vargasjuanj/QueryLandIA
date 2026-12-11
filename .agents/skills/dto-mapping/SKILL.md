---
name: dto-mapping
description: "Usala cuando una tarea crea o cambia un record en shared-contracts, un mapper o un DTO entre Java y Angular TypeScript."
---

# Mapeo de DTOs (`record` ↔ TypeScript)

Reglas de contratos inmutables entre módulos backend y la frontera HTTP con Angular. Si una regla choca con `docs/constitution.md`, gana la constitución.

## Cuándo aplica

- Agregar o modificar records en `backend/modules/shared-contracts/`.
- Actualizar `QueryAnalyzerDtoMapper`, `BackendHttpEngine` o `frontend/src/app/core/models/querylandia.models.ts`.

## Reglas

### Entrada y salida son `record` inmutables en `shared-contracts`

Los modelos internos (`ExplainAnalysis`, `PhysicalBTreeSnapshot`, `KnowledgeRule`) nunca salen del controller; se convierten en `record` inmutables validados con Jakarta Validation.

**Cómo se verifica:** compilación de `shared-contracts` y `HexagonalArchitectureTest`.

### Paridad exacta entre Java `record`, `querylandia.models.ts`, `BackendHttpEngine` y `PGlite`

Cada campo agregado en backend se refleja exactamente en TypeScript, en los adaptadores de `PGlite` y se instala en `~/.m2` con `.\mvnw.cmd install -DskipTests` antes de correr `monolith-local` o microservicios.

**Cómo se verifica:** `frontend/src/app/core/engine/backend-http.engine.spec.ts` (`HttpTestingController`) y `ExplainControllerWebTest`.

## Qué evitar

- No exponer entidades o snapshots de dominio directamente en endpoints REST.
- No propagar diferencias de formato JSON fuera de `BackendHttpEngine` hacia `WorkspaceStore` o componentes visuales.
