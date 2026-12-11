# QueryLand.IA

Laboratorio interactivo para aprender a analizar y optimizar consultas PostgreSQL. Incluye una demo que se ejecuta en el navegador y, opcionalmente, un backend local con PostgreSQL y Ollama.

![Demo en el navegador](docs/screenshots/04-demo-navegador-wasm.png)

## Demo web

El modo navegador usa PGlite, una versión de PostgreSQL que corre en WebAssembly. No necesita instalar ni conectar un servidor. Incluye 10 retos guiados y un editor para probar consultas SQL.

GitHub Pages publica **solo el frontend**; no ejecuta el backend Java, PostgreSQL ni Ollama.

### Publicar en GitHub Pages

El workflow [`.github/workflows/pages.yml`](.github/workflows/pages.yml) compila y publica el frontend al hacer cambios en `frontend/` o en el propio workflow. También se puede iniciar manualmente desde **Actions → Deploy Frontend WASM Demo to GitHub Pages → Run workflow**.

Para habilitarlo:

1. En **Settings → Pages**, selecciona **GitHub Actions** como fuente.
2. Espera a que termine el workflow de Pages.
3. La demo estará en `https://vargasjuanj.github.io/QueryLandIA/`.

Con GitHub Free, el repositorio debe ser público para usar Pages. Hacer público el repositorio también hace visible **todo el código fuente**, no solo el frontend.

### Ejecutar la demo localmente

Requiere Node.js 24 o compatible con la versión indicada en el workflow:

```bash
cd frontend
npm ci
npm start
```

Abre `http://localhost:4200`.

## Funciones

- Explorar planes `EXPLAIN` y retos de optimización SQL.
- Inspeccionar índices B-tree y comparar resultados antes y después.
- Usar el editor SQL en el navegador o conectar el frontend a un backend local.
- Probar, de forma opcional, un asistente local con Ollama.

## Backend local opcional

El backend permite usar PostgreSQL local, el asistente Ollama y la simulación de microservicios. Para instrucciones completas, consulta [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) y [`docs/REQUIREMENTS.md`](docs/REQUIREMENTS.md).

Inicio rápido de PostgreSQL y el backend monolítico:

```bash
docker compose up -d postgres
cd backend
./mvnw -pl apps/monolith-local spring-boot:run
```

En otra terminal, inicia el frontend con los comandos anteriores. Para Ollama y la simulación de microservicios, revisa la configuración de Docker Compose y la documentación técnica.

## Verificación

En Linux o CI:

```bash
./scripts/verify.sh
```

En Windows PowerShell, usa `.\scripts\verify.ps1`.

## Más documentación

- [Arquitectura](docs/ARCHITECTURE.md)
- [Requisitos](docs/REQUIREMENTS.md)
- [Decisiones de arquitectura](docs/adr/)
