---
name: spring4-pg-guardrails
description: "Usala cuando tocás Spring Boot 4, Jackson 3, ArchUnit, PostgreSQL 17 (3 roles, SECURITY DEFINER, pageinspect, READ ONLY), Angular 21 Zoneless u Ollama local."
---

# Guardrails del Stack — Spring Boot 4 + PostgreSQL 17 + Angular 21 + Ollama

Desarrolla las secciones Stack, Persistencia y Tests de `docs/constitution.md`.

## Cuándo aplica

- Configurar dependencias o adaptadores en Spring Boot 4.0.10, PostgreSQL 17, Ollama local o Angular 21 Material 3.

## Reglas

### Respetar APIs exactas de Spring Boot 4 y Jackson 3

Usar `spring-boot-starter-webmvc`, `spring-boot-starter-restclient`, `tools.jackson.databind.*` (`.asString()`, nunca `.asText()`), `@MockitoBean` y `archunit-junit6`.

**Cómo se verifica:** `cd backend; .\mvnw.cmd test`.

### Blindar PostgreSQL 17 con 3 roles, `BEGIN READ ONLY` y `SECURITY DEFINER`

Toda consulta SQL de usuario pasa por `SqlSafetyValidator` (AST JSqlParser 5.4) y `BEGIN READ ONLY + ROLLBACK`; el sandbox y la lectura física `btree_inspect.read_btree_pages` corren únicamente mediante funciones `SECURITY DEFINER` delimitadas. Bases externas se operan exclusivamente en `Solo Lectura`.

**Cómo se verifica:** `SqlSafetyValidatorTest`, `PostgresExplainIT` (`-Pintegration`) y pruebas `RO` sobre conexiones externas.

### Configurar Ollama local sin `think` en modelos no-reasoning

Enviar `"think": false` únicamente a familias *thinking* (`qwen3`, `deepseek-r1`), JSON Schema estricto, modelo por defecto `qwen2.5-coder:3b` (`num_ctx: 2048`, timeout `90s`) y sanitizar índices sugeridos contra el esquema activo.

**Cómo se verifica:** `OllamaLocalAiAdapterTest` y `AiSuggestionValidatorTest`.

## Qué evitar

- No usar `@MockBean`, `RestTemplate`, `zone.js`, `fakeAsync` ni `docker build` innecesario.
- No permitir DDL directo fuera de `sandbox_admin.*` ni ejecutar escrituras sobre bases externas conectadas por el usuario.
