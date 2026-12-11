# ADR-0005 — AWS Emulator Oficial (`aws/aws-emulator`) y Arquitectura Frontend `core/shared/features`

- **Estado:** Aceptada (2026-12-10) — Evoluciona parcialmente [ADR-0003](0003-zero-cost-three-mode-deploy-finops.md)

## Contexto
1. En el Modo 3 (`cloud-sim`), LocalStack migró a imagen unificada con token/cuenta obligatorios y se habían incluido scripts de Terraform (`infra/terraform/`) que agregan fricción operativa y herramientas ajenas al stack principal del desarrollador (Java + Spring Boot + AWS SDK + Angular).
2. En noviembre de 2026 AWS lanzó el emulador oficial **AWS Emulator (`github.com/aws/aws-emulator`)** bajo licencia abierta (`CC0`), liviano, ejecutable en Docker sin login ni auth tokens en puerto `9297`.
3. En el Frontend Angular 21 hacía falta explicitar la estructura modular `core / shared / features / layout`, separar plantillas/estilos en `.component.ts` / `.component.html` / `.component.scss`, y extraer componentes reutilizables genéricos (`data-table`, `status-badge`, `metric-chip`, `panel-header`, `empty-state`, `index-signature` pipe).

## Decisión
1. **Eliminar `infra/terraform/` y `LocalStack`**, reemplazándolos en `docker-compose.yml` (`--profile cloud-sim`) por el **AWS Emulator oficial (`aws/aws-emulator`)** construido desde `docker/aws-emulator.Dockerfile` en puerto `9297`. El microservicio `query-analyzer-service` consume SQS directamente vía **AWS SDK v2** (`SqsAnalysisEventPublisher`, creándola de forma idempotente en arranque sin requerir aprovisionamiento Terraform).
2. **Consolidar la arquitectura Angular 21 (`frontend/src/app/`):**
   - `core/`: `models/`, `engine/` (con `pglite/` modularizado por responsabilidad: `sql-guard`, `explain-parser`, `diagnostic-rules`, `plan-diff`, `btree-builder`, `deterministic-coach`), `state/`.
   - `shared/`: componentes reutilizables dinámicos (`DataTableComponent`, `StatusBadgeComponent`, `MetricChipComponent`, `PanelHeaderComponent`, `EmptyStateComponent`) y pipes (`IndexSignaturePipe`), con separación obligatoria `.component.ts` / `.component.html` / `.component.scss`.
   - `layout/` y `features/`: componentes inteligentes separados en `.ts / .html / .scss`.

## Consecuencias
- **Positivas:** cero tokens/cuentas de terceros en Modo 3, stack 100% defendible en entrevistas Java/Angular/AWS, y componentes front limpios y testables en aislamiento con Vitest.
- **Negativas / Trade-offs:** quienes quieran provisionar infraestructura productiva real en AWS usarán los diagramas arquitectónicos de `docs/ARCHITECTURE.md` como punto de partida en vez de scripts `.tf` mantenidos en este repo.
