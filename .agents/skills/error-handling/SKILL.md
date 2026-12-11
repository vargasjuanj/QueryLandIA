---
name: error-handling
description: "Usala cuando una tarea crea o cambia una excepción de dominio, GlobalExceptionHandler, ProblemDetail RFC 7807, o el fallback degradado del IA Coach."
---

# Manejo de Errores (RFC 7807 y Degradación Controlada)

Explica cómo se crean excepciones de dominio y cómo se mapean a HTTP sin filtrar detalles internos. Desarrolla la sección Errores de `docs/constitution.md`.

## Cuándo aplica

- Crear o modificar excepciones dentro de `domain/exception/`.
- Cambiar mapeos en `GlobalExceptionHandler` (`@RestControllerAdvice`) o `ApiErrorCodes`.
- Manejar caídas de Ollama (`AskAiCoachUseCase`) o errores HTTP en `BackendHttpEngine`.

## Reglas

### Cada error de negocio hereda de `QueryLandiaDomainException` con mensaje en castellano

Las excepciones del dominio expresan el motivo legible para la UI (`InvalidSqlSafetyException`, `SandboxDdlException`, `SqlExecutionException`) sin importar tipos HTTP ni JDBC.

**Cómo se verifica:** `ExplainControllerWebTest` valida status HTTP y campo `$.detail`.

### `GlobalExceptionHandler` mapea a `ProblemDetail` RFC 7807 con `errorCode` tipado

Todo error sale estandarizado desde el único `@RestControllerAdvice` (`VALIDATION_ERROR` / `UNSUPPORTED_SQL` → 400, `SANDBOX_DDL_ERROR` / `SQL_EXECUTION_ERROR` → 422, `RESOURCE_NOT_FOUND` → 404, `DEPENDENCY_UNAVAILABLE` → 503, `INTERNAL_ERROR` → 500 genérico).

**Cómo se verifica:** `ExplainControllerWebTest` comprueba `$.errorCode` y ausencia de stack traces.

### Si Ollama falla o tarda más del límite, `AskAiCoachUseCase` responde HTTP 200 degradado

Ante error de conexión o timeout contra Ollama local, `AskAiCoachUseCase` entrega `degradedMode: true` con diagnóstico determinista basado en el plan real y nunca rompe la UI con 500.

**Cómo se verifica:** `AiCoachControllerWebTest` y `AiSuggestionValidatorTest`.

## Qué evitar

- No capturar excepciones silenciosamente devolviendo `null` en endpoints de análisis o DDL.
- No devolver stack traces, credenciales ni consultas internas del catálogo en `ProblemDetail.detail`.
- No importar clases web o de Spring dentro de `domain/exception/`.
