# ADR-0004 — Harness Agéntico Estándar AAIF + Flujo Proporcional SDD/ODD

- **Estado:** Aceptada (2026-12-09)

## Contexto
Mantener reglas extensas en un único archivo rígido induce *Context Rot*, mientras que la prosa sola no impide que un LLM rompa capas o mezcle versiones (Spring Boot 4 / Jackson 3 / JUnit 6).

## Decisión
Adoptar el estándar abierto **AAIF**:
- Un único **`AGENTS.md`** conciso en raíz con punteros a [`docs/constitution.md`](../constitution.md), skills, comandos y especificaciones.
- Playbooks de flujo SDD bajo **`.agents/commands/`** (`spec` → `design` → `tasks` → `apply` → `verify` → `archive`) y plantilla estándar de skills en [`docs/templates/skill.md`](../templates/skill.md).
- Ciclo SDD con carpeta viva **`sdd/`** (`templates/`, `in-progress/`, `archive/`) y flujo proporcional **Tier 1 (ODD)** para fixes locales sin ceremonia.
- Sensores automáticos obligatorios en `scripts/verify.ps1/.sh` y CI: Spotless, `archunit-junit6`, JUnit 6 con `@DisplayName("E<n>: ...")` + MockRestServiceServer + Testcontainers, Vitest `--watch=false` y Angular `ng build`.

## Consecuencias
- Si el agente falla en un patrón repetido, se agrega un guardrail verificable (test/ArchUnit) o una línea puntual en el skill correspondiente, no un muro de texto.
