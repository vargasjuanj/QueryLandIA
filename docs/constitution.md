# Constitución del proyecto — QueryLand.IA

Estas reglas están por encima de cualquier pedido. Toda decisión técnica del proyecto se escribe acá; si una regla cambia, primero se actualiza un ADR o esta Constitución antes de propagar el cambio al código.

## Propósito

- Plataforma visual e interactiva de **SQL Tuning** para PostgreSQL (`EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)`, B+Tree físico real con `pageinspect` / fallback `pg_stats` e IA local privada con Ollama).
- Dominio actual: banco de prácticas con 10 retos B-Tree, modo `⚡ SQL Libre`, mantenimiento CBO (`ANALYZE`/`CLUSTER`), conector PostgreSQL externo `Solo Lectura`, demo WebAssembly `$0.00` en navegador (`PGlite`) y microservicios resilientes opcionales.
- Proyección: nuevas reglas diagnósticas, nuevos adaptadores LLM o nuevos motores SQL sin contaminar el núcleo de dominio.

## Stack

- **Backend:** Java 21, Spring Boot `4.0.10` (`spring-boot-starter-webmvc`, `-restclient`, `-flyway` + `flyway-database-postgresql`).
- **Serialización y AST:** Jackson 3 (`tools.jackson.databind.*` con anotaciones `com.fasterxml.jackson.annotation.*`) y JSqlParser `5.4`.
- **Base de datos:** PostgreSQL 17 (`postgres:17-alpine` en Docker Compose y Testcontainers `2.0.5`), más extensión oficial `pageinspect` para inspección física read-only del sandbox.
- **Calidad y testing backend:** Maven Wrapper `3.9.16`, Spotless (Palantir Java Format), JUnit 6, ArchUnit `1.5.1` (`archunit-junit6`), `@WebMvcTest` + `@MockitoBean`, `MockRestServiceServer`.
- **Frontend:** Angular 21 LTS **Zoneless** (`signal`, `computed`, `input`, `output`), Angular Material 3 (`Cyan` + `Orange`, Claro/Oscuro), CodeMirror 6, `@electric-sql/pglite` (WASM) y Vitest `4.x`.
- **IA Local:** Ollama local (`/api/chat` con `stream: false`, `"think": false` adaptativo para modelos *thinking* y `format` JSON Schema), modelo por defecto `qwen2.5-coder:3b`.

## Idioma

- El código va en inglés: paquetes, clases, métodos, variables, endpoints REST y commits convencionales.
- La documentación, especificaciones SDD, diagnósticos, mensajes de error y textos visibles de la UI van en español natural (sin nombres de empresas privadas ni referencias visibles a libros/versiones).

## Estructura de módulos y paquetes

- `backend/modules/shared-contracts`: DTOs inmutables (`record`) y códigos de error compartidos entre módulos y microservicios.
- `backend/modules/query-analyzer`:
  - `domain/{model,service,rule,exception}`: núcleo Java puro sin tablas ni ejemplos hardcodeados de retos.
  - `application/{port/out,usecase}`: casos de uso e interfaces agnósticas del motor (`DatabaseExplainPort`, `SandboxDdlPort`, `IndexMetadataPort`, `SchemaMetadataPort`, `ExternalConnectionPort`).
  - `infrastructure/{persistence,config}`: adaptadores PostgreSQL 17 (`PostgresExplainAdapter`, `PostgresIndexMetadataAdapter`, `PostgresSandboxIndexAdapter`, `PostgresSchemaAdapter`, `ActiveReadOnlyConnectionRegistry`).
- `backend/modules/ai-coach`:
  - `domain/{model,service}`: `AiCoachPromptBuilder` y `AiSuggestionValidator` anti-alucinaciones.
  - `application/{port/out,usecase}`: `AskAiCoachUseCase`, `LlmClientPort`, `TuningKnowledgePort`.
  - `infrastructure/{ollama,knowledge,config}`: adaptador `OllamaLocalAiAdapter` y base de reglas `PG-R01..R08` en Markdown.
- `backend/apps/{monolith-local,query-analyzer-service,ai-coach-service}`: ejecutables Spring Boot 4 (monolito `:8080` y microservicios `:8081`/`:8082` con Resilience4j y AWS Emulator SQS opcional).
- `frontend/src/app/{core,shared,features,layout}`: `core/` (modelos, `QueryEnginePort`, adaptadores `BackendHttpEngine` y `PGliteBrowserEngine`, `WorkspaceStore`), `shared/` (componentes e pipes reutilizables), `features/` (paneles y modales `.component.{ts,html,scss}`) y `layout/`.

## Capas y fronteras Hexagonales (ArchUnit)

- Las fronteras son cerradas y se verifican automáticamente en cada build por `HexagonalArchitectureTest`:
- `..domain..` es Java 21 puro: cero dependencias de `org.springframework..`, `java.sql..`, `javax.sql..`, `tools.jackson..`, `com.fasterxml.jackson..`, `..application..` ni `..infrastructure..`.
- `..application..` no depende de `..infrastructure..` ni de `org.springframework.web..`.
- `com.querylandia.analyzer..` y `com.querylandia.coach..` no se importan entre sí; solo comparten `shared-contracts`.
- Los controllers web (`..web..`) no acceden directamente a adaptadores de persistencia ni JDBC/DataSource (`PostgresExplainAdapter`, `PostgresSandboxIndexAdapter`, `PostgresSchemaAdapter`, `PostgresIndexMetadataAdapter`).
- Toda regla de diagnóstico implementa `DiagnosticRuleStrategy` (patrón *Strategy*) usando únicamente el AST/SQL, el árbol `ExplainAnalysis` y `TableSchemaDto` reales, sin acoplarse a tablas fijas del catálogo de retos.

## Qué viaja entre capas

- Dentro de `domain` y `application` viajan modelos de dominio inmutables (`ExplainAnalysis`, `ExplainNode`, `ExplainSummary`, `IndexStatsSnapshot`, `PhysicalBTreeSnapshot`, `KnowledgeRule`).
- Hacia afuera (Controllers REST y comunicación entre módulos/microservicios) viajan únicamente `record` inmutables de `shared-contracts`.
- Ningún `ResultSet`, excepción JDBC o tipo interno de dominio sale del `@RestController`.
- En el frontend, `BackendHttpEngine` normaliza cualquier variación JSON antes de entregar DTOs limpios a `WorkspaceStore`.

## Interfaces, puertos e inyección

- Toda dependencia de producción se inyecta exclusivamente por constructor con campos `final`; está prohibido `@Autowired` sobre campos (regla ArchUnit `noFieldInjection`).
- Todo cambio de proveedor externo (motor SQL, LLM, base de conocimiento o demo en navegador) vive detrás de una interfaz explícita (`DatabaseExplainPort`, `SandboxDdlPort`, `LlmClientPort`, `QueryEnginePort`).
- Dentro de `domain`, solo se introducen interfaces cuando un patrón lo exige (ej. `DiagnosticRuleStrategy` en `DiagnosticRuleEngine`).
- En Angular se usa `inject(...)`, tokens `InjectionToken<QueryEnginePort>` (`BACKEND_ENGINE`, `PGLITE_ENGINE`) y Signals puros.

## Persistencia y seguridad PostgreSQL

- El esquema sandbox evoluciona únicamente mediante migraciones Flyway versionadas (`V1__...` a `V4__...`).
- Tres roles de mínimos privilegios en Docker (`docker/init-roles.sql`):
  - `querylandia_owner`: dueño de `ql_sandbox` y `sandbox_admin`; ejecuta migraciones.
  - `querylandia_ro`: consultas `SELECT`/`WITH` validadas por AST (`SqlSafetyValidator`), ejecutadas bajo `BEGIN READ ONLY` + `ROLLBACK` obligatorio en `finally` + `statement_timeout = 5000ms`.
  - `querylandia_sandbox`: prohibido DDL/DML directo; solo ejecuta funciones `SECURITY DEFINER` (`sandbox_admin.*` con prefijo `idx_ql_exp_`).
- La inspección física del B+Tree (`btree_inspect.read_btree_pages`) corre encapsulada como función `SECURITY DEFINER` read-only otorgada únicamente a `querylandia_ro`; en bases externas sin `pageinspect` o en `Demo Navegador`, degrada limpiamente a `PG_STATS`.
- Las conexiones externas (`🔌 Conectar PG`) mantienen credenciales solo en memoria (`ActiveReadOnlyConnectionRegistry`), fuerzan `BEGIN READ ONLY` + `ROLLBACK` + SSL opcional y bloquean toda escritura/mantenimiento con HTTP 422.

## Errores

- Un único `@RestControllerAdvice` (`GlobalExceptionHandler`) traduce todas las fallas a **RFC 7807 `ProblemDetail`** con `errorCode` tipado (`ApiErrorCodes`) y mensaje en castellano, sin filtrar stack traces ni SQL interno; las validaciones 400 incluyen además la propiedad `errors` por campo.
- Cada error funcional hereda de `QueryLandiaDomainException` en `domain/exception`.
- Si Ollama local está apagado o agota el tiempo de respuesta (`OLLAMA_TIMEOUT_SECONDS`), `AskAiCoachUseCase` responde HTTP `200` degradado con `degradedMode: true` basado en el plan real.

## Tests

- El dominio puro se prueba con JUnit 6 sin levantar contexto Spring ni mocks pesados.
- La capa web se prueba con `@WebMvcTest` y `@MockitoBean`; los clientes HTTP con `MockRestServiceServer`; el frontend con Vitest Zoneless (`async/await`, `fixture.whenStable()`, `vi.fn()`).
- Cada test de escenario clave lleva su identificador en `@DisplayName("E<n>: ...")` para trazar la spec contra su prueba.
- Los tests de integración reales (`*IT.java`) usan `@Testcontainers(disabledWithoutDocker = true)` con `postgres:17-alpine` y ejecutan las mismas migraciones y roles que desarrollo.

## El agente

- Antes de escribir, explora el código, `docs/constitution.md` y el cambio activo en `sdd/in-progress/`.
- Si un pedido puntual (ODD) tiene un solo paso acotado, ejecuta el cambio directo y corre `.\scripts\verify.ps1`.
- Si una tarea SDD o cambio tiene dos o más pasos arquitectónicos, sigue los comandos en `.agents/commands/` sobre `sdd/in-progress/<cambio>/` (`spec.md` → `design.md` → `tasks.md` → `apply` → `verification.md` → `sdd/archive/`) respetando puntos de aprobación.
- Si falta una definición o el pedido contradice esta Constitución (ej. inyectar JDBC en `domain` o habilitar DDL crudo en BD externa), frena, explica el conflicto y propone opciones concretas.
- Si ocurre un bloqueo técnico real (Docker apagado, puerto ocupado), lo reporta con exactitud y nunca lo oculta con workarounds.
- Al cerrar cualquier tarea, nada se da por válido sin correr `.\scripts\verify.ps1` (y `-Pintegration` si tocó SQL/PG) y revisar `git status`.
