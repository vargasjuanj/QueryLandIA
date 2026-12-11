# Spec — 04 · Asistente IA Local con Ollama y Base PG-R01..R08 (F-04 & F-09/F-11 IA)

**Estado:** archived

## Objetivo

Integrar un coach de tuning SQL privado corriendo sobre Ollama local (`/api/chat` con `format` JSON Schema y `"think": false` adaptativo por familia de modelo, `qwen2.5-coder:3b` por defecto con `timeoutSeconds = 90`), apoyado en 8 guías `PG-R01..R08` en Markdown, validación anti-alucinaciones contra el esquema real (`AiSuggestionValidator`) y degradación limpia HTTP 200 (`degradedMode: true`) si Ollama está apagado.

## Escenarios cubiertos
- **E1:** Respuestas claras en castellano (`🔍 Qué está pasando`, `💡 Por qué pasó`, `🛠️ Qué te conviene hacer`) con esquema dinámico activo y reglas citadas.
- **E2:** Descarte automático de índices sugeridos con tablas o columnas inexistentes (`AiSuggestionValidatorTest`) y suite `AiCoachEvalTest` (`evals/cases.json`).
