# QueryLand.IA — Visual PostgreSQL EXPLAIN, B+Tree Inspector & Local AI Coach

> Plataforma interactiva para **entender, diagnosticar y demostrar empíricamente** cómo PostgreSQL ejecuta SQL, navega sus árboles **B+Tree**, reduce bloques de I/O (`Shared Hit/Read`) y elimina `Sort` / `Heap Fetches`, con **Angular Material 3**, **10 retos guiados + modo `⚡ SQL Libre`**, mantenimiento CBO (`ANALYZE`/`CLUSTER`) y un **Asistente IA Local (`Ollama`)** con arquitectura **100% reproducible a $0.00**.

---

## Arquitectura "3 Modos, $0.00 Garantizado"

| Modo | Motor SQL & IA | Dónde corre | Caso de uso | Costo |
| :--- | :--- | :--- | :--- | :---: |
| **1. Demo Navegador** *(default si no hay backend local)* | `@electric-sql/pglite` (**PostgreSQL real compilado a WASM**) + Diagnóstico del plan `PG-R01..R08` (sin IA generativa) | 100% en tu navegador (Cloudflare Pages / estático) | Probar retos, consultas libres, árbol `EXPLAIN` y B+Tree en 1 click sin instalar nada | **$0.00** |
| **2. PostgreSQL Local / Externo (RO)** *(desarrollo diario)* | `monolith-local` (Spring Boot `4.0.10`, Java 21) + **PostgreSQL 17** (`ql_sandbox` 3 roles + `🔌 Conectar PG` a cualquier PG local o remoto SSL en `BEGIN READ ONLY`) + **Ollama local** (`qwen2.5-coder:3b` por defecto) | Tu máquina (`docker compose up -d postgres` + `./mvnw spring-boot:run`) | Consultas libres (`⚡ SQL Libre`) sobre >125.000 filas o sobre tu propia BD externa, `ANALYZE`/`CLUSTER` en sandbox, índices B-Tree manuales y coaching claro con Ollama | **$0.00** |
| **3. Cloud-Sim Microservicios + AWS Emulator** | `api-gateway` (Nginx `:8080`) + `query-analyzer-service` (`:8081`, Fast Path + Resilience4j) + `ai-coach-service` (`:8082`, Slow Path) + **AWS Emulator oficial** (`aws/aws-emulator`, SQS `:9297`) + `Jaeger` | `docker compose --profile cloud-sim up -d` | Demostrar resiliencia (Circuit Breaker / TimeLimiter), AWS SDK v2 + SQS sin cuenta ni tokens | **$0.00** |

---

## Arquitectura Hexagonal, Seguridad y Patrones

```mermaid
flowchart LR
    UI["Angular 21 Material 3 Dark/Light IDE<br/>CodeMirror 6 + Árbol EXPLAIN + B+Tree Físico"] -->|QueryEnginePort| Mode{Auto-detecta}
    Mode -->|Browser Offline / Web Demo| WASM["Demo Navegador (PGlite WASM)<br/>ql_sandbox in-browser"]
    Mode -->|Local HTTP :8080| GW["monolith-local o Nginx Gateway"]
    GW -->|"Fast Path (Hexagonal)"| QA["modules/query-analyzer<br/>JSqlParser 5.4 + 8 Strategy Rules + BTreeSampleBuilder"]
    QA -->|"READ ONLY + ROLLBACK"| PGRO["PostgreSQL 17 (role: querylandia_ro)"]
    QA -->|"SECURITY DEFINER whitelist"| PGSB["sandbox_admin (role: querylandia_sandbox)"]
    GW -->|"Slow Path (Resilience4j CB + TimeLimiter)"| AI["modules/ai-coach<br/>3-Layer Prompt + PG-R01..R08 + AiSuggestionValidator"]
    AI -->|"think adaptativo + JSON Schema"| OL["Ollama Local / Degraded Fallback"]
```

### Garantías de Ingeniería Verificadas Automáticamente
1. **Separación de privilegios PostgreSQL (3 roles + AST Guard):**
   - Toda consulta de usuario pasa primero por **JSqlParser 5.4** (`SqlSafetyValidator`: únicamente un `SELECT`/`WITH` permitido, cero DDL/DML/COPY) y se ejecuta dentro de `BEGIN READ ONLY`, `SET LOCAL statement_timeout`, `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` + `ROLLBACK`.
   - Crear, borrar o mantener índices y estadísticas solo existe vía funciones **`SECURITY DEFINER`** (`sandbox_admin.create_experiment_index`, `analyze_sandbox_table`, `cluster_sandbox_table`, whitelist sobre `orders`/`customers`/`polizas`/`cuotas`/`siniestros`, prefijo obligatorio `idx_ql_exp_*`) ejecutadas por el rol restringido `querylandia_sandbox`.
2. **Fronteras Hexagonales verificadas por ArchUnit (`HexagonalArchitectureTest` vía `archunit-junit6`):**
   - `..domain..` es Java 21 puro (prohibido importar Spring, JDBC o Jackson).
   - `modules/query-analyzer` y `modules/ai-coach` están 100% aislados entre sí (solo comparten contratos inmutables `record` en `modules/shared-contracts`).
3. **Motor de Diagnóstico Agnóstico al Esquema (8 Estrategias `PG-R01..R08`):**
   - Funciona con y sin IA (`degradedMode: true` resiliente): `PG-R01` (Sargabilidad / `EXTRACT` / aritmética sobre columnas), `PG-R02` (`Seq Scan`), `PG-R03` (`Filter` / prefijo invertido en `Bitmap Heap Scan`), `PG-R04` (`Covering Index` / `Heap Fetches`), `PG-R05` (Paginación `OFFSET` profundo / Anti-Join `COUNT(*)=0`), `PG-R06` (`Sort` explícito), `PG-R07` (estimación errónea de filas), `PG-R08` (sobre-indexación DML y redundancia por prefijo izquierdo).
4. **Laboratorio SQL Real (`⚡ SQL Libre`), Conector PG Externo (`🔌 Conectar PG`), Mantenimiento CBO y Constructor (`F-08`..`F-11`):**
   - Navegá directamente entre `🎯 Retos (10)`, `⚡ SQL Libre` y `🔌 Conectar PG` (local o remoto con SSL en modo `Solo Lectura`, comparando mejoras con `📊 Guardar "Antes"` y copiando DDL sugerido); en el sandbox local ejecutá `📊 ANALYZE` (`RUNSTATS`) y `🧲 CLUSTER` (`REORG`) observando tamaños reales en KB/MB, el flujo orgánico del B+Tree y la regla de autonomía del CBO en `📖 Guía SQL`.

---

## Los 10 Retos Guiados (`ql_sandbox`) + Modo `⚡ SQL Libre`

| # | Reto | Problema sembrado | Optimización esperada |
| :---: | :--- | :--- | :--- |
| **1** | **Función en `WHERE` rompe B-Tree** | `WHERE EXTRACT(YEAR/MONTH FROM created_at)` ignora `idx_orders_created_at` (`PG-R01`) | Reescritura SARGable por rango (`>=` y `<`) -> eliminación de `Seq Scan` |
| **2** | **Prefijo izquierdo y `ORDER BY`** | Índice trampa `(region, customer_id)` obliga a `Bitmap Scan` + `Sort` (`PG-R03`, `PG-R06`) | Índice compuesto `(customer_id, created_at DESC)` -> `Index Scan` sin `Sort` |
| **3** | **Covering Index y adiós al Heap** | Scan sobre `customer_id` salta al Heap por `status` y `total_amount` (`PG-R04`) | `(customer_id) INCLUDE (status, total_amount)` -> **`Index Only Scan`** |
| **4** | **Selectividad extrema e Índice Parcial** | `status = 'PENDING'` (~1% de filas) + `ORDER BY created_at DESC LIMIT 20` (`PG-R02`) | Índice parcial `(created_at DESC) WHERE status = 'PENDING'` -> Top-N inmediato |
| **5** | **`JOIN` VIP + Pedidos Pendientes** | `JOIN customers + orders` sobre ~1% `'PENDING'` (`PG-R02`/`PG-R04`) | 2 parciales cubrientes: `customers(id) INCLUDE (full_name) WHERE tier = 'VIP'` y `orders(customer_id) INCLUDE (created_at, total_amount) WHERE status = 'PENDING'` |
| **6** | **Anti-Join: `COUNT(*)=0` vs `NOT EXISTS`** | Subconsulta correlacionada `COUNT(*) = 0` escanea todos los pedidos (`PG-R05`) | Reescritura a `NOT EXISTS` + índice parcial `orders(customer_id) WHERE status = 'PENDING'` |
| **7** | **Top-1 por grupo con `ROW_NUMBER()`** | Ranking por `customer_id` particionado (`CTE` + `ROW_NUMBER()`) con `Sort` masivo | Índice cubriente `(customer_id, created_at DESC, id DESC) INCLUDE (total_amount)` -> `Index Only Scan` sin `Sort` |
| **8** | **Paginación `OFFSET 10000` vs `Keyset`** | `OFFSET 10000` obliga a leer y descartar miles de filas (`PG-R05`) | Paginación *Keyset* por tupla `(created_at, id) < (...)` + índice `(created_at DESC, id DESC)` |
| **9** | **Seguros Q1: Pólizas AUTO + Deuda + Siniestros** | `CTE` + 2 joins + `fecha_emision / 10000 = 2026` (`PG-R01` aritmético) | Rango SARGable + `polizas(ramo, sucursal, estado, fecha_emision) INCLUDE (poliza_id, cliente_dni)`, `cuotas(poliza_id) INCLUDE (cuota_id, importe) WHERE pagada = 'N'` y `siniestros(estado, poliza_id)` |
| **10** | **Seguros Q2: Cuotas Impagas sin Siniestros** | `NOT EXISTS` sobre `siniestros` + `ORDER BY c.fecha_vencimiento FETCH FIRST 10` | `cuotas(pagada, fecha_vencimiento) INCLUDE (poliza_id, nro_cuota, importe)` + `siniestros(poliza_id)` |

---

## Ingeniería Agéntica (AAIF Harness + SDD / ODD)

El repositorio incluye su propio **Harness portable** compatible con **Antigravity, OpenCode y Claude Code**:
- [`AGENTS.md`](AGENTS.md): índice mínimo de trabajo que delega las reglas al harness y al flujo SDD.
- [`docs/constitution.md`](docs/constitution.md): constitución técnica del proyecto (Hexagonal estricta, puertos agnósticos `DatabaseExplainPort` / `SandboxDdlPort`, capas, contratos `record`, persistencia, `pageinspect` + `pg_stats`, errores RFC 7807 y testing trazable con `@DisplayName("E<n>: ...")`).
- [`.agents/commands/`](.agents/commands/): playbooks SDD paso a paso (`spec` → `design` → `tasks` → `apply` → `verify` → `archive`), junto a las 8 skills en [`.agents/skills/`](.agents/skills/) alineadas con [`docs/templates/skill.md`](docs/templates/skill.md).
- [`docs/REQUIREMENTS.md`](docs/REQUIREMENTS.md), [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md), [`docs/WORKFLOW_EVOLUTION.md`](docs/WORKFLOW_EVOLUTION.md), [`docs/adr/`](docs/adr/) (`0001..0006`), [`sdd/`](sdd/) (`templates/`, `in-progress/`, `archive/01..08`) y [`evals/cases.json`](evals/cases.json) (15 casos dorados anti-alucinación).
- Validación automática completa: **Spotless** (Palantir Java Format), **ArchUnit JUnit 6**, **Vitest 4**, **CI GitHub Actions** y script unificado [`scripts/verify.ps1`](scripts/verify.ps1) / [`scripts/verify.sh`](scripts/verify.sh).

---

## Cómo Ejecutarlo

### Opción A — Solo Demo Web `$0.00` (WASM in-browser, sin Docker ni Java)
```bash
cd frontend
npm install
npm start
# Abrir http://localhost:4200 (PGlite arranca PostgreSQL real en tu navegador)
```
Para publicar gratis en **GitHub Pages** (`$0.00`):
- Incluido workflow automático [`.github/workflows/pages.yml`](.github/workflows/pages.yml) (`Settings → Pages → Source: GitHub Actions`).
- Construcción local equivalente: `cd frontend && npm run build:gh-pages`.

*(Guía completa paso a paso de **GitHub Pages**, **conexión a otra base PostgreSQL externa solo lectura** y **ejecución de los 3 modos** en [`docs/GUIA_DEPLOY_Y_USO.md`](docs/GUIA_DEPLOY_Y_USO.md).)*

### Opción B — Full-Stack Local (Spring Boot 4 + PostgreSQL 17 + Ollama)
```powershell
# 1. Copiar variables de entorno (opcional)
copy .env.example .env

# 2. Levantar PostgreSQL 17 con 3 roles mínimos privilegios
docker compose up -d postgres

# 3. (Opcional) Levantar Ollama local con modelo por defecto
ollama pull qwen2.5-coder:3b
ollama serve

# 4. Iniciar Monolito Spring Boot 4 (aplica Flyway V1 50k filas + V2 SECURITY DEFINER)
cd backend
.\mvnw.cmd -pl apps/monolith-local spring-boot:run

# 5. Iniciar Frontend (detectará automáticamente :8080 en modo "PostgreSQL Local")
cd ..\frontend
npm start
```

### Opción C — Simulación Cloud: 2 Microservicios + Nginx + AWS Emulator Oficial + Jaeger
```powershell
# Opcional si Ollama corre en el host para alcanzarlo desde Docker:
# $env:OLLAMA_HOST = '0.0.0.0:11934'; ollama serve
$env:OLLAMA_BASE_URL = 'http://host.docker.internal:11934'
docker compose --profile cloud-sim up -d --build
# Gateway HTTP:  http://localhost:8080/api/v1/health/deps  (header X-Gateway-Mode: querylandia-cloud-sim)
# Jaeger UI:     http://localhost:16686
# AWS Emulator:  https://127.0.0.1:9297/__admin/health (SQS eventos reales sin cuenta AWS)
```

> ¿Querés analizar **tu propia base PostgreSQL** local o en la nube (Neon / Supabase / RDS con SSL)? Revisá la sección de rol mínimo de solo lectura en [`docs/GUIA_DEPLOY_Y_USO.md`](docs/GUIA_DEPLOY_Y_USO.md).

---

## Verificación Completa del Repositorio

```powershell
# Gate unificado (Spotless check + Tests unitarios/slice/ArchUnit de los 6 módulos + Vitest + ng build):
.\scripts\verify.ps1

# Opcional: Tests de integración reales contra PostgreSQL 17 con Testcontainers (requiere Docker Desktop encendido):
cd backend
.\mvnw.cmd -Pintegration verify
```

## Demo Visual y Capturas Reales

Recorrido cronológico completo de 6 pasos (**Query lenta → Guardar "Antes" → IA Coach Ollama → Índice creado + Antes vs. Después real (`-95.8%` I/O) → BD externa RO → Demo WASM para GitHub Pages**):

![Demo QueryLand.IA](docs/screenshots/querylandia-demo.gif)

- **B+Tree físico en PostgreSQL 17 (`pageinspect`):** [`01-postgresql-local-pageinspect.png`](docs/screenshots/01-postgresql-local-pageinspect.png)
- **IA Coach con Ollama local real (`qwen2.5-coder:3b`) vía microservicios:** [`02-ia-coach-ollama-real.png`](docs/screenshots/02-ia-coach-ollama-real.png)
- **Conexión PostgreSQL externa solo lectura (`pg_stats` fallback honesto):** [`03-conectar-pg-externo-ro.png`](docs/screenshots/03-conectar-pg-externo-ro.png)
- **Modo autónomo en navegador WebAssembly (`PGlite` listo para GitHub Pages):** [`04-demo-navegador-wasm.png`](docs/screenshots/04-demo-navegador-wasm.png)
- **Resultado medido Antes vs. Después (`239 → 10` bloques + camino iluminado en B+Tree):** [`05-antes-vs-despues-cloud-sim.png`](docs/screenshots/05-antes-vs-despues-cloud-sim.png)
