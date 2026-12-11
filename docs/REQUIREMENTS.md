# Requerimientos del Producto — QueryLandIA

> **Propuesta de valor:** IDE visual interactivo **100% local y privado** para entender, medir y optimizar consultas SQL e índices sobre PostgreSQL, uniendo en una sola pantalla: Editor SQL + Grilla (`dbfiddle`), Árbol Visual `EXPLAIN`, Recorrido B+Tree sincronizado con `pg_stats` y Asistente IA privado (`Ollama` + reglas B-Tree PostgreSQL), con **Demo Navegador a $0.00 en WebAssembly**.

---

## 1. Requerimientos Funcionales (MVP)

| ID | Módulo | Descripción | Criterio de Aceptación |
| :--- | :--- | :--- | :--- |
| **RF-01** | **Playground & 4 Retos** | Selector de **4 retos precargados** sobre `ql_sandbox` (~50.000 filas en PostgreSQL local / 20.000 en Demo WASM) + botón **Reiniciar reto**. | Al elegir un reto carga SQL, objetivo del reto e índices activos de la tabla. |
| **RF-02** | **Ejecución SQL & Grilla** | Ejecutar `SELECT`/`WITH` (`Ctrl+Enter` o botón `▶ Analizar`) obteniendo hasta `100` filas de muestra + JSON completo de `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)`. | Corre en `SET TRANSACTION READ ONLY` + `ROLLBACK` forzado; errores de sintaxis muestran mensaje nativo sin romper la UI. |
| **RF-03** | **Sandbox Seguro de Índices** | Crear/eliminar índices experimentales (incluyendo `INCLUDE` y filtro parcial `WHERE col = literal`) y ejecutar `ANALYZE`. | En backend usa DTO validado + funciones `SECURITY DEFINER` (`idx_ql_exp_*`); rechaza cualquier `DELETE`/`UPDATE`/`DROP TABLE` con `400 RFC 7807`. |
| **RF-04** | **Árbol Visual `EXPLAIN`** | Renderizar el JSON con vistas **Plan (Árbol)**, **Grid (Tabla)** y **Raw JSON**. Cada nodo muestra tiempo exclusivo/inclusivo, **Shared Hit+Read Blocks**, `Plan Rows` vs `Actual Rows`, `Heap Fetches`, **`Index Cond` verde** y **`Filter` + `Rows Removed` rojo**. | Badges estilo PEV2: `Most I/O`, `Slowest`, `Filter Waste` (>=50%), `Bad Estimate` (>=10x), `Disk Spill`, `Index-Only Clean`. |
| **RF-05** | **Comparador Antes vs. Después** | Guarda Baseline inicial automático (o manual `📌 Fijar Baseline`) y calcula deltas de **Shared Blocks (%)**, `Rows Removed`, `Execution Time`, `Heap Fetches` y transición de operador. | Muestra tarjeta verde ante mejora de bloques y alerta amarilla/roja si hay regresión o índice sin efecto. |
| **RF-06** | **Motor Determinista Java** | Evalúa 6+1 reglas (`PG-R01..PG-R08`) en Java puro sobre SQL + plan JSON + catálogo (`SeqScanLargeTable`, `FilterAfterIndex`, `NonSargablePredicate`, `HighSortCost`, `BadRowEstimate`, `HeapFetchCovering`, `OverIndexingDml`). | Cada hallazgo incluye `ruleCode`, `severity`, evidencia numérica real del plan y `suggestedAction`. |
| **RF-07** | **Visualizador B+Tree** | Consulta `pg_indexes`, `pg_class` y `pg_stats` (`histogram_bounds`, `most_common_vals`, `correlation`) para dibujar un B+Tree representativo `Root → Branch → Leaf (↔) → Heap`. | Estados explícitos: `INDEX_ONLY_SCAN` (sin salto al Heap), `INDEX_SCAN_EQ` / `RANGE`, `INDEX_BYPASSED` (causa en rojo) y `NO_INDEX`. |
| **RF-08** | **Botón ✨ IA Local + 1-Clic** | Drawer lateral enviando evidencia empírica + reglas deterministas + fichas Luke a Ollama local (`think: false`, JSON Schema). Si propone un índice válido, habilita **`⚡ Aplicar índice y medir`** y **`↩ Revertir`**. | Nunca inventa mejoras: al aplicar, crea el índice, corre `ANALYZE` + `EXPLAIN` real y actualiza Árbol, B+Tree y Comparador. |
| **RF-09** | **Modo Degradado (`degradedMode`)** | Indicadores PG/Ollama en header. Si Ollama está apagado o hace timeout, devuelve `HTTP 200` con `degradedMode: true` usando el motor determinista Java. | Apagar Ollama nunca rompe el análisis, B+Tree ni el botón `⚡ Aplicar índice y medir`. |
| **RF-10** | **Constructor Manual de Índices (F-08)** | Modal para crear índices experimentales eligiendo tabla, columnas clave reordenables (`ASC`/`DESC`), `INCLUDE` y `WHERE` parcial con preview DDL. | Ejecuta siempre por `SECURITY DEFINER` (`Backend Local`) o `sql-guard` (`PGlite`), permitiendo experimentar índices buenos y subóptimos. |
| **RF-11** | **8 Retos Completos & Sin Spoilers (F-08)** | Amplía de 4 a 8 retos (`JOIN`, Anti-Join `NOT EXISTS`, `ROW_NUMBER()`, `Keyset` vs `OFFSET`) con meta medible, pista opcional (`💡 Ver pista`) y badge `✅ Reto superado`. | La query inicial nunca marca superado; el badge enciende solo al cumplir bloques/operadores reales en `EXPLAIN`. |
| **RF-12** | **Guía EXPLAIN ↔ DB2 ↔ SQL Server (F-08)** | Modal integrado (`📖 Guía EXPLAIN & DB2`) con equivalencias de operadores (`TBSCAN`, `IXSCAN`, `START/STOP`, `SARG`, `FETCH`, `SORT`) y acceso directo a los 8 retos. | Disponible sin salir de la IDE tanto en Demo Web `$0.00` como en Backend Local. |
| **RF-13** | **Tema Material 3, Ollama Real y Branding v1 (F-09)** | Tema `@angular/material` M3 (Claro/Oscuro), envío adaptativo de `"think": false` según capacidad del modelo Ollama, limpieza de menciones externas y unificación v1 (`1.0.0`). | `qwen2.5-coder:3b` responde sin HTTP 400 (`degradedMode: false`), UI sin `"v2"` ni `"Luke"` y tema Material 3 activo. |
| **RF-14** | **Laboratorio SQL Real & Seguros (F-10)** | Modo `⚡ SQL Libre`, dataset Seguros (`polizas`, `cuotas`, `siniestros`) + Retos 9 y 10, tamaños en disco (`pg_relation_size`), mantenimiento CBO (`ANALYZE`/`CLUSTER`) vía `SECURITY DEFINER`, detección aritmética `PG-R01` y redundancia de prefijo `PG-R08`. | `PostgresExplainIT`, `verify.ps1` y flujo E2E en vivo de Seguros Q1/Q2 + `ANALYZE`/`CLUSTER` pasan sin fallos. |
| **RF-15** | **Conector PG Externo & UX Sin Fricción (F-11)** | Conexión en vivo desde UI (`🔌 Conectar PG`) a cualquier PostgreSQL local o remoto SSL (`BEGIN READ ONLY` + `statement_timeout = 5000ms` + whitelist AST dinámica), reglas `PG-R01..R08` desacopladas y deduplicadas, Ollama `qwen2.5-coder:3b` llano con chat arriba + chips y modo `Demo Navegador` honesto sin chat IA falso. | Conecta a una BD externa nueva, analiza JOINs no vistos con reglas/B+Tree/IA sin hardcodeos de `orders` y rechaza escrituras DDL/DML con HTTP 422. |

---

## 2. Requerimientos No Funcionales (RNF)

- **RNF-01 Privacidad 100% Local:** 0 bytes enviados a internet en runtime (ni CDNs ni LLMs externos).
- **RNF-02 Seguridad SQL:** 3 roles PostgreSQL (`owner`, `ro`, `sandbox`), JSqlParser single-`SELECT` AST guard, `statement_timeout`, `transaction_timeout`, `work_mem`, `temp_file_limit` y payload `<= 32 KB`.
- **RNF-03 Performance:** `< 300 ms` p95 en `EXPLAIN` + B+Tree sobre 50k filas; UI Angular 21 **Zoneless + Signals** a 60 fps (`< 500 KB` gzipped sin Monaco ni D3 completo).
- **RNF-04 Resiliencia IA:** timeout configurable en Ollama, validación de DDL contra catálogo real de `ql_sandbox` y fallback garantizado a reglas deterministas.
- **RNF-05 Mantenibilidad:** Arquitectura Hexagonal + módulos Maven aislados verificada con **ArchUnit (`archunit-junit6`)**, Spotless y RFC 7807 `ProblemDetail`.
- **RNF-06 Arranque y Demo estática:** Docker Compose para el entorno local o **GitHub Pages + `PGlite` WASM** para ejecutar la demo en el navegador sin un servidor de base de datos compartido.

---

## 3. Alcance Explícitamente FUERA del MVP (Antifuga)
- Autenticación/RBAC/sesiones multi-usuario (fase post-MVP).
- RAG vectorial con `pgvector` (MVP usa selector determinista sobre fichas curadas Markdown).
- Multi-motor (IBM DB2 / SQL Server — se mantiene puerto extensible, MVP es 100% PostgreSQL).
- Edición inline en grilla o animaciones de balanceo `INSERT/SPLIT` del B+Tree.
