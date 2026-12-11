# Spec — 06 · Showcase Microservicios Resilientes y AWS Emulator Oficial (F-07)

**Estado:** archived

## Objetivo

Exponer la misma lógica modular hexagonal en dos microservicios independientes (`query-analyzer-service :8081` Fast Path con Resilience4j `CircuitBreaker` + `TimeLimiter` y `ai-coach-service :8082` Slow Path) detrás de Nginx Gateway y con integración opcional a colas SQS vía `aws/aws-emulator` (`:9297`, CC0, sin cuenta ni tokens AWS) y Jaeger tracing (`cloud-sim`).
