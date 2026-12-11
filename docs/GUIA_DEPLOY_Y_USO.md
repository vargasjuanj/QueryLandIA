# Guía de instalación, uso y despliegue

QueryLand.IA tiene dos modos principales: una demo que se ejecuta en el navegador y un laboratorio conectado con backend, PostgreSQL y un asistente local de IA. La demo de GitHub Pages solo publica el primer modo.

## 1. Demo en el navegador

Este modo usa PGlite (PostgreSQL en WebAssembly). No requiere Java, Docker, Ollama ni un servidor PostgreSQL. La IA generativa no está disponible en este modo.

Requisitos: Git y Node.js 24 con npm.

Desde la raíz del repositorio:

```bash
cd frontend
npm ci
npm start
```

Abre `http://localhost:4200`. En Windows PowerShell, los mismos comandos funcionan desde una terminal de PowerShell.

## 2. Laboratorio conectado con PostgreSQL e IA

Este modo ejecuta Angular en el navegador, Spring Boot como backend, PostgreSQL para los datos de práctica y Ollama para el asistente de tuning.

### Requisitos

- Java 21.
- Node.js 24 y npm.
- Docker con Docker Compose.
- Ollama para habilitar el asistente de IA.

### Instalación

1. Desde la raíz del repositorio, inicia PostgreSQL:

   ```bash
   docker compose up -d postgres
   ```

   El contenedor crea el sandbox local y sus datos de práctica al inicializarse. Las credenciales predeterminadas del proyecto son solo para desarrollo local; no las reutilices en una base expuesta a una red.

2. Instala Ollama desde [ollama.com/download](https://ollama.com/download), descarga el modelo y deja Ollama ejecutándose:

   ```bash
   ollama pull qwen2.5-coder:3b
   ollama serve
   ```

   Ollama suele ejecutarse como servicio después de instalarlo. Si ya está activo, solo necesitas descargar el modelo.

3. En una terminal nueva, inicia el backend:

   ```bash
   cd backend
   ./mvnw -pl apps/monolith-local spring-boot:run
   ```

   En Windows PowerShell:

   ```powershell
   cd backend
   .\mvnw.cmd -pl apps/monolith-local spring-boot:run
   ```

   El backend escucha en `http://localhost:8080`.

4. En otra terminal, instala dependencias e inicia el frontend:

   ```bash
   cd frontend
   npm ci
   npm start
   ```

   Abre `http://localhost:4200`. El frontend usa el backend local cuando está disponible. Con el backend y Ollama activos, puedes analizar consultas y pedir recomendaciones al asistente.

Si Ollama no está activo, el backend puede seguir ofreciendo los diagnósticos deterministas; las respuestas generativas del asistente requieren Ollama.

### Conectar una base PostgreSQL externa

Usa el modo conectado y la opción **Conectar PG** de la aplicación. Conecta con una cuenta de base de datos de solo lectura y habilita SSL cuando el servidor lo requiera. No uses credenciales de administrador. Las consultas se ejecutan en modo de solo lectura; el sandbox local es el único que permite experimentar con índices.

## 3. Publicar la demo en GitHub Pages

GitHub Pages sirve archivos estáticos. Publica el modo de navegador, pero no ejecuta Spring Boot, PostgreSQL ni Ollama. El repositorio incluye el workflow [`.github/workflows/pages.yml`](../.github/workflows/pages.yml).

1. En un repositorio público, abre **Settings → Pages** y elige **GitHub Actions** como fuente. En GitHub Free, el repositorio debe ser público para habilitar Pages.
2. Ejecuta el workflow **Deploy Frontend WASM Demo to GitHub Pages** desde la pestaña **Actions**, o espera a que se ejecute al subir cambios a `frontend/` o al workflow en `main`.
3. Cuando la ejecución termine correctamente, abre `https://vargasjuanj.github.io/QueryLandIA/`.

Al hacer público el repositorio, todo el código y el historial de Git quedan visibles; Pages no publica únicamente la carpeta `frontend/`.

## 4. Simulación local de microservicios (opcional)

El perfil `cloud-sim` levanta PostgreSQL 17, el gateway Nginx, los microservicios `query-analyzer` y `ai-coach`, AWS Emulator para eventos SQS y Jaeger. Es una simulación local, no un despliegue productivo.

```bash
docker compose --profile cloud-sim up -d --build
docker compose --profile cloud-sim ps
```

Todos los puertos publicados se limitan a `127.0.0.1`; los contenedores se comunican entre sí por la red privada de Compose.

| Componente | Dirección local | Función |
| --- | --- | --- |
| API Gateway Nginx | `http://localhost:8080` | Entrada para `/api/v1/*` |
| Query Analyzer | `http://localhost:8081` | Análisis SQL y conexión a PostgreSQL |
| AI Coach | `http://localhost:8082` | Recomendaciones; requiere Ollama para generación |
| PostgreSQL 17 | `localhost:5432` | Sandbox local de prácticas |
| AWS Emulator | `https://localhost:9297` | API local de SQS; usa certificado de prueba |
| Jaeger UI | `http://localhost:16686` | Interfaz de observabilidad |
| Jaeger OTLP HTTP | `localhost:4318` | Receptor OTLP habilitado |

Para usar la interfaz contra los microservicios, inicia el frontend con `npm start` en otra terminal; su proxy dirige `/api` al gateway `localhost:8080`. No levantes `monolith-local` al mismo tiempo: también utiliza el puerto `8080`.

Comprueba que el gateway llega a PostgreSQL y que publica el catálogo:

```bash
curl -fsS http://localhost:8080/api/v1/health/deps
curl -fsS http://localhost:8080/api/v1/challenges
```

`postgresAvailable: true` confirma la conexión. Si Ollama no está instalado o activo, `ollamaAvailable: false` es esperado: el análisis SQL sigue disponible y las recomendaciones generativas quedan en modo degradado. Para habilitar Ollama, instálalo en el host, inicia `ollama serve` y descarga el modelo configurado:

```bash
ollama pull qwen2.5-coder:3b
```

Después de ejecutar al menos un análisis, puedes comprobar la cola creada por la telemetría con el endpoint local del emulador:

```bash
curl -k -H 'Host: sqs.us-east-1.amazonaws.com' \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  -d 'Action=ListQueues&Version=2012-11-05' \
  https://127.0.0.1:9297/
```

`-k` solo corresponde a este emulador local con certificado de prueba; no lo uses para conexiones productivas. Jaeger y su receptor OTLP arrancan con Compose, pero los microservicios todavía no tienen configurado un exportador de trazas, por lo que la UI puede no mostrar servicios.

Detén el perfil sin borrar los datos del sandbox:

```bash
docker compose --profile cloud-sim down
```

Consulta [`docs/ARCHITECTURE.md`](ARCHITECTURE.md) para las capas y el `docker-compose.yml` para los valores configurables. Para desplegar el backend en un servidor público se necesita infraestructura adicional; GitHub Pages no lo ejecuta.

## Detener los servicios locales

Desde la raíz del repositorio:

```bash
docker compose down
```

Para borrar también los datos locales de PostgreSQL, elimina el volumen `querylandia_pg_data` de forma explícita con Docker. Esto borra el sandbox de práctica.
