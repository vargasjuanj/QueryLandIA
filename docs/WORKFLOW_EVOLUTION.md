# Guía de Inicio de Cero y Evolución con Requerimientos Nuevos

Este documento explica **cómo se construyó QueryLandIA v2 desde el Commit #1** y **el flujo estándar del equipo para evolucionarlo** cuando llegan requerimientos nuevos sin romper arquitectura ni pruebas.

---

## 1. Cómo levantar el proyecto desde cero (Local)

### Requisitos previos
- **Java 21 LTS** + **Node 24** (con `npm`) + **Docker Desktop** (para PostgreSQL 17 / AWS Emulator oficial).
- *(Opcional)* **Ollama** con `qwen2.5-coder:3b` o `qwen3:8b` (`ollama pull qwen2.5-coder:3b`). Si está apagado, la app igual funciona al 100% en `degradedMode`.

### Pasos de arranque
1. **Levantar PostgreSQL 17:**
   ```powershell
   docker compose up -d postgres
   ```
2. **Compilar y verificar todo el backend (incluyendo ArchUnit):**
   ```powershell
   cd backend
   .\mvnw.cmd test
   ```
3. **Levantar el backend local (`monolith-local`):**
   ```powershell
   cd backend
   .\mvnw.cmd -pl apps/monolith-local spring-boot:run
   ```
   Flyway ejecuta automáticamente `V1` (tabla `ql_sandbox.orders` de 50.000 filas + `VACUUM ANALYZE`) y `V2` (esquema `sandbox_admin` `SECURITY DEFINER`). Swagger queda en `http://localhost:8080/swagger-ui.html`.
4. **Levantar el frontend Angular 21:**
   ```powershell
   cd frontend
   npm.cmd install
   npm.cmd start
   ```
   Abrir `http://localhost:4200`. *(Si querés probarlo sin levantar Docker ni Java, el frontend también funciona en modo **Web WASM (`PGlite`)** directo en el navegador).*

---

## 2. Cómo evolucionar el proyecto con requerimientos nuevos (Workflow Agéntico AAIF)

Combinamos **Harness Engineering** (reglas y sensores automáticos) con **rigor proporcional (ODD + SDD)**:

### Carril A — Cambios chicos / Bugfixes / Ajustes UI (*ODD Fast Track*)
1. Explorar los archivos relevantes en solo lectura (sin crear specs burocráticas).
2. Implementar el cambio mínimo respetando `AGENTS.md` y `.agents/skills/spring4-pg-guardrails/SKILL.md`.
3. Ejecutar el sensor único:
   ```powershell
   .\scripts\verify.ps1
   ```
4. Commit descriptivo (`fix(ui): ...`).

### Carril B — Requerimiento nuevo / Cambio de API, BD, Regla o Arquitectura (*Spec-Anchored / SDD*)
1. **Crear/actualizar `sdd/in-progress/<cambio>/{spec,design,tasks}.md`** siguiendo [`.agents/commands/`](../.agents/commands/) y `.agents/skills/feature-spec/SKILL.md` (Problema, No-Objetivos, Contratos, Criterios de Aceptación).
2. **Evaluar si impacta una decisión arquitectónica:** si cambia seguridad, stack, comunicación o costos, crear un **ADR nuevo** en `docs/adr/000X-<titulo>.md`.
3. **Implementar de adentro hacia afuera (Hexagonal):**
   - `shared-contracts` (si cambia el contrato HTTP/evento)
   - `domain` (modelo + regla pura + unit test)
   - `application` (puerto + caso de uso)
   - `infrastructure` / `apps/*` (controller RFC 7807 / adapter Postgres o Ollama + slice/IT test)
   - `frontend` (Signal store + componente standalone + Vitest)
4. **Correr el Gate determinista completo:**
   ```powershell
   .\scripts\verify.ps1
   ```
   *(Y si Docker Desktop está activo y tocamos SQL/Testcontainers/AWS Emulator: `cd backend; .\mvnw.cmd verify -Pintegration`).*
5. **Cerrar trazabilidad:** marcar `tasks.md` `[x]`, completar `verification.md`, mover el cambio a `sdd/archive/`, actualizar `docs/BACKLOG.md` y `CHANGELOG.md`, y hacer commit limpio.

---

## 3. Caso Real de Evolución Aplicado en este Repositorio (`ADR-0003 -> ADR-0005`)

Para demostrar que el flujo de evolución no es teoría, este proyecto aplicó exactamente el circuito **ADR + Spec + Verificación** al evolucionar de su versión `2.0.0` a `2.1.0`:

1. **Decisión inicial (`ADR-0003`):** el Modo 3 (`cloud-sim`) usaba LocalStack + scripts Terraform (`infra/terraform/`), y los componentes Angular del MVP tenían HTML/SCSS inline dentro de los `.component.ts`.
2. **Nueva necesidad / crítica técnica:** LocalStack pasó a requerir token/login y Terraform agregaba una herramienta que el autor no quería mantener ni defender innecesariamente, mientras que AWS lanzó su emulador oficial open-source (`aws/aws-emulator`, CC0, sin cuenta, puerto `9297`). Además el frontend necesitaba estructura explícita `core / shared / features / layout` con componentes genéricos reutilizables y separación `.ts / .html / .scss`.
3. **Cómo se ejecutó sin romper nada:**
   - Se conservó `ADR-0003` marcado como *Superada parcialmente* y se redactó **[ADR-0005](adr/0005-aws-emulator-oficial-y-arquitectura-frontend-shared.md)** registrando el *porqué* del cambio.
   - Se eliminó `infra/terraform/` y se migró `docker-compose.yml` + `SqsAnalysisEventPublisher` a `aws/aws-emulator` (puerto `9297`, creación idempotente de cola desde AWS SDK v2 Java).
   - Se modularizó `pglite/` y se extrajo `shared/` (`DataTableComponent`, `StatusBadgeComponent`, `MetricChipComponent`, `PanelHeaderComponent`, `EmptyStateComponent`, `IndexSignaturePipe`) con tests Vitest dedicados.
   - Se corrió el Gate completo (`.\scripts\verify.ps1`) + integración real contra PostgreSQL 17 en Docker (`.\mvnw.cmd verify -Pintegration`) + verificación visual en navegador.

---

## 4. Trazabilidad Agéntica de `F-08` (Harness + SDD en commits atómicos)

Al evolucionar de `2.1.0` a `2.2.0` (`F-08 — Gimnasio SQL Autosuficiente`), el propio repositorio demostró el flujo completo guiado por su Harness:

1. **Commit 1 — Harness & Constitución (`chore(harness)`):** se formalizó [`docs/constitution.md`](constitution.md) y se completaron las 8 skills en `.agents/skills/` con sección obligatoria *"Cómo se verifica"*, dejando [`AGENTS.md`](../AGENTS.md) liviano y agnóstico de herramienta.
2. **Commit 2 — Spec antes de código (`docs(spec)`):** se redactó la especificación inicial (hoy consolidada en [`sdd/archive/07-sql-gym-cbo-and-external-pg/spec.md`](../sdd/archive/07-sql-gym-cbo-and-external-pg/spec.md)) y se registraron `RF-10..RF-12` y su seguimiento en [`docs/BACKLOG.md`](BACKLOG.md).
3. **Commit 3 — Implementación Backend Hexagonal (`feat(analyzer)`):** de adentro hacia afuera (`shared-contracts` -> `PaginationAndAntiJoinRule` / `ChallengeCatalog` -> tests unitarios y slice WebMvc + Spotless), corrigiendo además en `SqlSafetyValidator` el falso positivo de `JSqlParser 5.4` sobre `COUNT(*)` y `ROW_NUMBER()`.
4. **Commit 4 — Implementación Frontend Zoneless (`feat(frontend)`):** paridad en `PGlite`, constructor manual `➕ Índice`, Modo Sin Spoilers (`💡 Ver pista` + `✅ Reto superado`) y `📖 Guía EXPLAIN & DB2`, validado con Vitest (`13/13`) y `ng build`.
5. **Commit 5 — Verificación E2E + Cierre SDD (`docs(sdd)`):** verificación en vivo en navegador (`Backend Local` 50k filas y `Web WASM` 20k filas), gate `.\scripts\verify.ps1`, `PostgresExplainIT` contra PostgreSQL 17 en Testcontainers y cierre de la spec a `completada`.

---

## 5. Trazabilidad Agéntica de `F-09` (Material 3, Ollama Real y Consolidación `1.0.0`)

Para consolidar el producto único **`QueryLandIA` (`1.0.0`)** se ejecutó nuevamente el flujo completo **ADR + Spec + Verificación en vivo + Cierre**:

1. **Decisión & Spec (`e8b8263`):** se registró [ADR-0006](adr/0006-angular-material-3-ollama-adaptativo-y-v1.md) y la spec [`F-09`](features/F-09-material3-ollama-real-y-consolidacion-v1.md) antes de tocar el código.
2. **Backend & Ollama Adaptativo (`a58f8e2`):** se corrigió en `OllamaLocalAiAdapter` el envío incondicional de `"think": false` (que provocaba HTTP 400 silencioso en `qwen2.5-coder:3b`), se cubrió con `OllamaLocalAiAdapterTest`, se limpiaron referencias externas del prompt y se unificaron los 7 POMs Maven a `1.0.0`.
3. **Frontend Material 3 & Limpieza (`8ba6e55`):** se incorporó `@angular/material` (`mat.$cyan-palette` + `mat.$orange-palette`, toggle Claro/Oscuro), se eliminaron archivos boilerplate (`app.routes.ts`, `frontend/.vscode/`, `frontend/README.md`) y se clarificaron los modos (`Demo Navegador` vs `PostgreSQL Local`), sin menciones visibles a libros externos ni `v2`.
4. **Verificación Empírica Real:** prueba en vivo con Ollama local (`qwen2.5-coder:3b` con `degradedMode: false`) sobre Reto 2 y sobre consultas SQL personalizadas en `50.000` filas, `.\scripts\verify.ps1`, `PostgresExplainIT` y consolidación en la carpeta única `QueryLandIA`.

---

## 6. Trazabilidad Agéntica de `F-10` (Laboratorio SQL Real, Seguros, CBO y `QueryLand.IA`)

Para cerrar la versión `1.0.0` como un banco de pruebas SQL completo y sin menciones a empresas externas, se aplicó nuevamente el carril completo SDD + verificación empírica 10/10:

1. **Spec + Modelo Rápido Ollama (`75a327e`, `9014dd6`, `b984ac3`):** se especificó [`F-10`](features/F-10-laboratorio-sql-real-seguros-y-cbo.md) antes del código y se configuró `qwen2.5-coder:1.5b` (`keep_alive: "15m"`, `num_ctx: 2048`, `num_predict: 512`) duplicando el throughput respecto a `3b` sin truncar el JSON.
2. **Backend Seguros + Mantenimiento CBO (`af9cbe1`, `d6b39c6`):** Flyway `V3` (10.000 `polizas` en 17 sucursales, 60.000 `cuotas`, ~3.333 `siniestros`), `V4` (`analyze_sandbox_table` / `cluster_sandbox_table` vía `SECURITY DEFINER`), tamaños reales en disco (`pg_relation_size`), `PG-R01` aritmético, `PG-R08` redundancia por prefijo izquierdo, prompt de IA acotado a tablas de la consulta (`Rule 7`) y calibración de Retos 5, 7, 9 y 10.
3. **Frontend `QueryLand.IA`, `⚡ SQL Libre`, Flujo B+Tree y Progreso M3 (`a811663`, `57d3ca1`, `f7dd204`):** modo `⚡ SQL Libre` sin banner, constructor B-Tree dinámico sin `HASH`, botones `📊 ANALYZE`/`🧲 CLUSTER`, jerarquía visual orgánica del B+Tree (raíz oscura, ramas marrones, hojas verdes y flechas esmeralda activas), callout de autonomía del CBO en `📖 Guía EXPLAIN & DB2`, barras de progreso Material 3 y cero menciones a empresas reales (`0` coincidencias en todo el repo).
4. **Verificación Empírica Completa:** **10/10 retos superados** contra PostgreSQL 17 real, casos de decisión del CBO (`orders(status)` ignorado al 88% de selectividad y `CLUSTER` reduciendo `84 -> 4` bloques), Ollama local en vivo (`degradedMode: false`), E2E visual en navegador (`0` errores / `0` alertas), `.\scripts\verify.ps1` y `PostgresExplainIT` (`-Pintegration`).

---

## 7. Trazabilidad Agéntica de `F-11` (Conector PostgreSQL Externo, Reglas Desacopladas y Auditoría UX)

Tras la auditoría integral de uso diario sobre pantallas, botones, mensajes de IA y comportamiento en `Demo Navegador`, se ejecutó otro ciclo completo **Spec -> Backend Hexagonal -> Frontend Zoneless -> Ajuste IA -> E2E en vivo -> Cierre SDD**:

1. **Spec antes de código (`f7a4f2e`):** se formalizó [`F-11`](features/F-11-conexion-postgres-externa-y-ux-sin-friccion.md) junto a `RF-15` en [`docs/REQUIREMENTS.md`](REQUIREMENTS.md) y su seguimiento en [`docs/BACKLOG.md`](BACKLOG.md).
2. **Backend Read-Only Dinámico y Reglas Limpias (`57931bc`, `68565ec`):**
   - `ExternalConnectionPort`, `ManageConnectionUseCase` y `ActiveReadOnlyConnectionRegistry` (swap atómico de `HikariDataSource` con SSL opcional, `BEGIN READ ONLY` + `statement_timeout` + `search_path`, y rechazo HTTP `422` ante cualquier intento de escritura en BD externa).
   - Validación AST dinámica (`SqlSafetyValidator.validateAndNormalizeSelect(sql, dynamicAllowedTables)`) y desacople total de las 8 reglas (`PG-R01..R08`) para eliminar menciones acopladas a `orders`/`ql_sandbox`, limitar `PG-R07` al peor desvío y acotar `PG-R08` a las tablas consultadas (máx. 6 hallazgos únicos).
   - Paso de Ollama por defecto a `qwen2.5-coder:3b` (`num_ctx: 2048`, `num_predict: 480`, timeout `90s`) con prompt orientado a explicaciones llanas, etiqueta dinámica de esquema y reescrituras SARGables limpias.
3. **Frontend Sin Fricción y Honestidad de Modos (`ab0ce70`):**
   - Pestañas visibles `🎯 Retos (10)` | `⚡ SQL Libre` | `🔌 Conectar PG`, modal de conexión read-only (`ConnectionModalComponent`), corrección de desborde en `panel-header` (`▶ Ejecutar` + sello vivo `✓ HH:MM:SS · X.XX ms`), comparación clara `📊 Guardar "Antes"` / `Comparando vs Antes`, chat IA arriba del drawer con 3 chips rápidos y DDL copiable en BD externa, y adaptación honesta en `Demo Navegador` (PGlite WASM sin chat IA falso ni Ollama).
4. **Verificación Empírica Integral y Limpieza:** prueba en vivo contra una base PostgreSQL externa nueva (`tienda_externa` con `ventas_ext` / `productos_ext` / `clientes_ext`) vía API y navegador (`1440x900`), validando **0** solapamientos visuales (`getBoundingClientRect`), respuesta real de `qwen2.5-coder:3b` (`degradedMode: false`, 0 filtraciones de tablas locales), desconexión limpia al sandbox, drop de la base temporal de prueba, **0** menciones a empresas reales en 267 archivos, `.\scripts\verify.ps1` con `0` fallos y `PostgresExplainIT` (`-Pintegration`) pasando 1/1.


---

## 8. Trazabilidad Agéntica de SDD `08` (Harness Completo, Puertos Agnósticos, Reglas Puras y `pageinspect` Físico)

Para alinear el repositorio 100% con la metodología de trabajo de *Harness + SDD* sin perder la arquitectura Hexagonal ni la honestidad del motor PostgreSQL 17:

1. **Harness completo y ciclo SDD (`docs/constitution.md`, `.agents/commands/`, `sdd/`):**
   - Consolidación de [`AGENTS.md`](../AGENTS.md) como índice mínimo (`19` líneas) delegando reglas técnicas y ciclo de trabajo a [`docs/constitution.md`](constitution.md).
   - Estandarización de [`docs/templates/skill.md`](templates/skill.md) y actualización de las 8 skills en `.agents/skills/` (más `.agents/skills/solid/examples/strategy.md`), incorporación de los 6 playbooks SDD en `.agents/commands/` y migración formal de todas las especificaciones al ciclo `sdd/templates/` → `sdd/in-progress/` → `sdd/archive/01..08`.
2. **Puertos Agnósticos y Reglas Diagnósticas Puras (`0` hardcoding):**
   - Renombre de puertos hexagonales (`DatabaseExplainPort`, `SandboxDdlPort`) + regla ArchUnit `controllersMustNotAccessPersistenceAdapters` + `@DisplayName("E<n>: ...")` en tests.
   - Refactoring completo de `PG-R01..R08` (`domain/rule/` + `SchemaPredicateHelper` y espejo `pglite/diagnostic-rules.ts`) para analizar cualquier consulta SQL y cualquier esquema sin acoplarse a tablas de ejemplo, corrigiendo además el alcance de `WHERE` en CTEs con agregación externa.
3. **B+Tree Físico con PostgreSQL 17 `pageinspect` y Evidencia Visual Real:**
   - Función `btree_inspect.read_btree_pages` `SECURITY DEFINER` invocada por `querylandia_ro` para leer raíz real, altura y páginas físicas del índice B+Tree (`PG-PAGEINSPECT`), degradando honestamente a `pg_stats` en BDs externas sin extensión y en `Demo Navegador` WASM.
   - Verificación integral (`.\scripts\verify.ps1`, `PostgresExplainIT -Pintegration`, pruebas con consultas complejas, E2E en navegador con Ollama `qwen2.5-coder:3b`, BD externa y WASM), captura de [`docs/screenshots/`](screenshots/) y reescritura limpia del historial de `main` en commits cronológicos de metodología.
