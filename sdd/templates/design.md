# Design — <NN · Nombre del cambio>

## Módulos y contratos impactados

- `shared-contracts`: <DTOs `record`>
- `query-analyzer` / `ai-coach`: <puertos, reglas `Strategy`, adaptadores PostgreSQL>
- `frontend`: <modelos TS, `QueryEnginePort`, señales y componentes>
- `db / docker`: <migraciones Flyway / roles / `SECURITY DEFINER`>

## Decisiones clave

1. <Decisión técnica y por qué respeta `docs/constitution.md`.>
