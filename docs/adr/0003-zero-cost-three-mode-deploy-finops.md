# ADR-0003 — Estrategia FinOps y Despliegue en 3 Modos a $0.00 Garantizado

- **Estado:** Superada parcialmente por [ADR-0005](0005-aws-emulator-oficial-y-arquitectura-frontend-shared.md) (2026-12-10) — *Mantiene el principio `$0.00` en 3 modos; el Modo 3 migró de LocalStack+Terraform a AWS Emulator oficial (`aws/aws-emulator`) sin Terraform.*

## Contexto
Una arquitectura AWS SAA clásica 24/7 (VPC + NAT Gateway + ALB + 2×ECS Fargate + RDS) cuesta `$85–$130/mes` estando ociosa, y el Free Tier clásico de 12 meses de AWS fue reemplazado en 2025 por créditos temporales de 6 meses. Además, en PaaS gratuitos (Render/Koyeb) la JVM sufre cold starts de 40–90s y ejecutar `EXPLAIN ANALYZE` público contra una DB compartida expone a DoS.

## Decisión
Adoptar **3 modos a costo $0.00**:
1. **Demo Web Pública:** **Cloudflare Pages** (Angular 21) + **`@electric-sql/pglite`** (PostgreSQL real en WASM en el navegador del visitante, 0 cold start, aislamiento total por pestaña, `$0` eterno).
2. **App Local:** Docker Compose + `monolith-local` + Postgres 17 + Ollama local (0 datos en la nube).
3. **Showcase AWS SAA + Microservicios:** `docker compose --profile cloud-sim` con **LocalStack** + **Terraform** (`envs/localstack` ejecutable y `envs/aws-prod-reference` Well-Architected auditado con `tflint`/`checkov`).

## Consecuencias
- Factura mensual garantizada en `$0.00` sin perder arquitectura distribuida real, microservicios ni pruebas con SDK oficial de AWS.
