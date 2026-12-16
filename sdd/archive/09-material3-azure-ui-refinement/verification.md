# Verification 09 — Refinamiento Material 3 (`Azure + Blue`), Extended FAB y Pruebas Vivas End-to-End

## 1. Suite automatizada (`.\scripts\verify.ps1`)
- Spotless check: verde tras aplicar formato sobre los archivos modificados.
- Backend Maven (`JUnit 6 + ArchUnit + @WebMvcTest + MockRestServiceServer`): verde (`0` fallos).
- Frontend Vitest Zoneless (`ng test --watch=false`): **7 archivos, 15/15 tests en verde** tras los cambios finales (`top-bar`, `ai-coach-drawer` Extended FAB y `app.spec.ts`).
- Frontend Production Build (`ng build`): generado sin errores en `frontend/dist/frontend`.

## 2. Verificación en navegador (`1440x900`, `http://127.0.0.1:4300/`)

### 2.1 Demo Navegador (PostgreSQL WebAssembly / PGlite)
- Barra superior en una sola fila: `42.8 px` (`<= 60 px`), sin wrapping ni mezcla de botones píldora/rectangulares.
- Modos **Oscuro** y **Claro (`html.light-theme`)**: contraste legible, sin fondo punteado en canvas ni gradientes multicolor en botones o encabezados.
- Reto 3 (`Covering Index`): Guardar `"Antes"` (`31` blks) -> aplicar `INCLUDE (status, total_amount)` -> `IMPROVED` (`31 -> 3` bloques, `-90.3%`), `Index Only Scan` y `Heap Table: OMITIDO`.
- Modal **Guía SQL**: equivalencias `PostgreSQL ↔ IBM DB2 ↔ SQL Server` y reglas CBO verificadas visualmente.
- Errores de consola: `0`.

### 2.2 PostgreSQL 17 Local + `pageinspect` + Ollama (`qwen2.5-coder:3b`) + Microservicios (`cloud-sim`)
- Stack levantado vía `docker compose --profile cloud-sim up -d`: `postgres:17`, `querylandia-analyzer-service`, `querylandia-ai-coach-service`, `api-gateway`, official `aws-emulator` (SQS HTTPS), `jaeger`.
- Health check real: `{"postgresAvailable":true,"ollamaAvailable":true,"ollamaModel":"qwen2.5-coder:3b"}`.
- Barra superior con `Conectar PG`, `PG` y `Ollama` visibles: `42.8 px` en una sola fila.
- B+Tree Inspector: insignia `Páginas reales (pageinspect)` con bloques físicos reales (`Root Blk #3`, `139 págs físicas`).
- Respuesta viva de Ollama en Reto 2: `Ollama Local (qwen2.5-coder:3b)` (`degradedMode: false`, reglas `PG-R04, PG-R03`), explicación estructurada y acción aplicable sin recortes.
- Extended FAB (`✦ IA Coach`): `138x44 px` en `(1282, 836)`, `365.5 px` debajo de `.svg-wrap` (cero superposición) en modo Oscuro y Claro.

### 2.3 Base Externa Nueva en Solo Lectura (`tienda_externa.public`)
- Base creada desde cero (`clientes_ext`: 2.000 filas, `productos_ext`: 200 filas, `ventas_ext`: 30.000 filas + `idx_ventas_fecha` + `ANALYZE`).
- Conexión desde modal `Conectar PG` (`host: postgres`, `port: 5432`, `database: tienda_externa`, `schema: public`): banner `SOLO LECTURA · tienda_externa.public (3 tablas)` activo, controles `+ Índice` y `↺ Reset` ocultos.
- Consulta compleja nunca vista (`JOIN` de 3 tablas + `EXTRACT(YEAR FROM v.fecha_venta) = 2025` + `GROUP BY` + `HAVING` + `ORDER BY` + `LIMIT 10`): devolvió `8` filas, árbol `EXPLAIN` real, `B+Tree Inspector` en fallback transparente `Estimado (pg_stats)` (`INDEX_BYPASSED` sobre `idx_ventas_fecha`) y detección `PG-R01` + `PG-R06`.
- Pregunta viva a Ollama sobre `tienda_externa.public`: `Ollama Local (qwen2.5-coder:3b)` respondió explicando por qué `EXTRACT` invalida `idx_ventas_fecha` y propuso la reescritura SARGable `fecha_venta >= '2025-01-01' AND fecha_venta < '2026-01-01'`.
- Desconexión limpia (`Volver al Sandbox`, pool `ql-ext-ro` cerrado limpiamente en logs del servicio), `0` errores de consola y `0` requests HTTP con status `>= 400` sobre 50 trazados.
