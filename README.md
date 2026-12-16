# QueryLand.IA

Laboratorio visual para entender y optimizar consultas PostgreSQL. Analiza planes `EXPLAIN`, explora índices B-tree y compara consultas antes y después. En el modo conectado incluye un asistente de tuning con IA local mediante Ollama.

**[▶ Probar demo en vivo en el navegador (GitHub Pages · WebAssembly)](https://vargasjuanj.github.io/QueryLandIA/)** · [Guía paso a paso de instalación, uso y despliegue](docs/GUIA_DEPLOY_Y_USO.md)

## Arquitectura e Ingeniería

- **Arquitectura Hexagonal (Ports & Adapters):** núcleo de dominio Java 21 puro aislado de Spring, JDBC y Jackson, validado automáticamente en cada compilación con **ArchUnit** (`HexagonalArchitectureTest`). Todos los proveedores externos viven detrás de interfaces explícitas: podés **cambiar de proveedor de IA** detrás de `LlmClientPort` (hoy implementado con Ollama local privado, intercambiable por otro proveedor sin tocar dominio/aplicación) o **intercambiar motores y runtimes SQL** detrás de `DatabaseExplainPort` y `QueryEnginePort` (`PostgreSQL 17` vs `PGlite WebAssembly`).
- **Harness Engineering + SDD / ODD:** reglas vivas del proyecto en [`docs/constitution.md`](docs/constitution.md), instrucciones operativas en [`AGENTS.md`](AGENTS.md), skills/comandos en `.agents/`, especificaciones y verificaciones archivadas en [`sdd/archive/`](sdd/archive/) y gates automáticos (`verify.ps1` / `verify.sh`, Spotless, JUnit + Testcontainers, Vitest).
- **Seguridad y SQL real:** 3 roles PostgreSQL de mínimos privilegios (`owner`, `ro`, `sandbox` vía `SECURITY DEFINER`), validación AST (`JSqlParser`) y conector externo (local o remoto con SSL) en transacciones `BEGIN READ ONLY` + `ROLLBACK`.

## Recorridos visuales

### Recorrido conectado: de la consulta lenta al índice optimizado (PostgreSQL 17 + IA Ollama + B+Tree)

![Tutorial conectado: del plan lento al índice optimizado](docs/demos/querylandia-demo.gif)

### Dos modos reales: Demo WebAssembly en navegador y Conexión Externa Solo Lectura

![Dos modos reales: Demo navegador PGlite y PostgreSQL externo solo lectura](docs/demos/querylandia-modos-wasm-externa.gif)

### Árbol EXPLAIN y B+Tree físico

![Recorrido animado del árbol EXPLAIN y el inspector B+Tree](docs/demos/querylandia-btree.gif)

![Captura enfocada que resalta el nodo del plan EXPLAIN y la estructura física B+Tree](docs/screenshots/07-explain-tree-btree-highlighted.png)

[Ver captura completa de la consulta optimizada](docs/screenshots/06-explain-tree-optimized.png).

![Asistente de tuning con Ollama](docs/screenshots/02-ia-coach-ollama-real.png)

## Dos modos principales

### 1. Demo en el navegador

La demo usa PGlite, PostgreSQL compilado a WebAssembly. No requiere backend ni base de datos instalada; incluye 10 retos guiados y un editor SQL. Este modo no incluye el asistente generativo de Ollama.

![Demo PostgreSQL en el navegador](docs/screenshots/04-demo-navegador-wasm.png)

### 2. Laboratorio conectado con IA

El frontend se conecta al backend Java/Spring Boot y PostgreSQL. El asistente local con Ollama analiza los planes de ejecución y ofrece recomendaciones de optimización. También se puede conectar a una base PostgreSQL externa en modo de solo lectura.

## Iniciar el laboratorio conectado

Requiere Java 21, Node.js 24, Docker y Ollama.

1. Inicia PostgreSQL:

   ```bash
   docker compose up -d postgres
   ```

2. Descarga y ejecuta el modelo local en una terminal:

   ```bash
   ollama pull qwen2.5-coder:3b
   ollama serve
   ```

3. Inicia el backend en otra terminal:

   ```bash
   cd backend
   ./mvnw -pl apps/monolith-local spring-boot:run
   ```

4. Inicia el frontend en otra terminal:

   ```bash
   cd frontend
   npm ci
   npm start
   ```

Abre `http://localhost:4200`. Para más detalles sobre PostgreSQL externo y el perfil opcional de microservicios, consulta la documentación técnica.

## Publicar la demo en GitHub Pages

Pages publica **solo el modo de navegador**; no ejecuta el backend Java, PostgreSQL ni Ollama. El workflow [`.github/workflows/pages.yml`](.github/workflows/pages.yml) compila y publica el frontend al cambiar `frontend/` o el workflow, y también se puede iniciar manualmente desde **Actions → Deploy Frontend WASM Demo to GitHub Pages → Run workflow**.

Para habilitarlo, selecciona **GitHub Actions** en **Settings → Pages**. Con GitHub Free, el repositorio debe ser público. Hacer público el repositorio expone todo el código fuente, no solo el frontend.

Cuando termine el workflow, la demo estará en `https://vargasjuanj.github.io/QueryLandIA/`.

## Cloud-Sim opcional

El perfil avanzado de Docker Compose levanta el gateway Nginx, los servicios `query-analyzer` y `ai-coach`, PostgreSQL 17, AWS Emulator para telemetría SQS y Jaeger con el receptor OTLP habilitado. Es una simulación local, no un despliegue productivo. La [guía](docs/GUIA_DEPLOY_Y_USO.md#4-simulación-local-de-microservicios-opcional) incluye puertos, comprobaciones y límites conocidos; la [arquitectura](docs/ARCHITECTURE.md) detalla las capas.

## Verificación

En Linux o CI:

```bash
./scripts/verify.sh
```

En Windows PowerShell, usa `.\scripts\verify.ps1`.

## Documentación

- [Constitución del proyecto (Harness)](docs/constitution.md)
- [Guía operativa de agentes (AGENTS.md)](AGENTS.md)
- [Especificaciones SDD archivadas](sdd/archive/)
- [Guía de instalación y despliegue](docs/GUIA_DEPLOY_Y_USO.md)
- [Arquitectura](docs/ARCHITECTURE.md)
- [Requisitos](docs/REQUIREMENTS.md)
- [Decisiones de arquitectura](docs/adr/)
