# ADR-0001 — Monolito Modular Hexagonal con Empaquetado Dual hacia 2 Microservicios

- **Estado:** Aceptada (2026-12-09)

## Contexto
QueryLandIA necesita ser liviano y simple para desarrolladores que lo corren en su PC (`1 JVM`), pero también tiene un caso arquitectónico real donde el análisis SQL es **Fast Path** (`20–300 ms`, crítico, siempre disponible) y la inferencia IA local con Ollama es **Slow Path** (`5–60 s`, intensiva en CPU/RAM y propensa a timeouts).

## Decisión
Estructurar el backend en **módulos Maven hexagonales estrictamente aislados** (`shared-contracts`, `query-analyzer`, `ai-coach`) verificados con `archunit-junit6`:
- `apps/monolith-local`: empaqueta ambos módulos *in-process* para uso local simple (`-Xmx256m`).
- `apps/query-analyzer-service` + `apps/ai-coach-service`: dos launchers finos para el perfil `cloud-sim` (Resilience4j Circuit Breaker + Fallback, SQS en AWS Emulator oficial / Local, OpenTelemetry).

## Consecuencias
- Evita sobreingeniería temprana (N microservicios en Día 0) sin reescribir dominio al extraer el segundo servicio.
- Cualquier violación de fronteras entre módulos o entrada de Spring/JDBC en `domain` rompe `.\mvnw.cmd test` automáticamente.
