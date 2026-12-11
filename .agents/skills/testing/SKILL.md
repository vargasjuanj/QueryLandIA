---
name: testing
description: "Usala cuando una tarea crea o cambia un test unitario, slice @WebMvcTest, ArchUnit, Testcontainers *IT o Vitest, o vincula escenarios E1..En."
---

# Estrategia y Convenciones de Testing

Desarrolla la sección Tests de `docs/constitution.md` adaptada a Spring Boot 4, JUnit 6, Testcontainers 2.0 y Angular 21 Zoneless.

## Cuándo aplica

- Crear o actualizar tests de reglas diagnósticas, constructor B+Tree, AST validator o sanitización IA.
- Probar endpoints REST con `@WebMvcTest` y clientes HTTP con `MockRestServiceServer`.
- Probar integración real con PostgreSQL 17 (`PostgresExplainIT`) o componentes/engines Angular con Vitest.

## Reglas

### Dominio puro sin Spring y con escenarios trazables en `@DisplayName("E<n>: ...")`

Los tests unitarios de `domain` corren en milisegundos con JUnit 6 sin levantar Spring ni simular el propio dominio, usando `@DisplayName("E<n>: <título>")` cuando comprueban un escenario de `sdd/*/spec.md`.

```java
@Test
@DisplayName("E1: Detecta Seq Scan y propone índice genérico sin filtrar tablas del catálogo")
void detectsSeqScanAndInfersGenericIndex() {
    // Arrange / Act / Assert
}
```

**Cómo se verifica:** `cd backend; .\mvnw.cmd test` muestra los `@DisplayName` en verde.

### Web slices con `@WebMvcTest` + `@MockitoBean` y RestClient con `MockRestServiceServer`

En Spring Boot 4, `@WebMvcTest` vive en `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest` y reemplaza `@MockBean` por `@MockitoBean` (`org.springframework.test.context.bean.override.mockito.MockitoBean`), verificando códigos HTTP, `jsonPath` y `ProblemDetail`.

**Cómo se verifica:** `ExplainControllerWebTest`, `AiCoachControllerWebTest` y `AiCoachServiceControllerWebTest` en `.\mvnw.cmd test`.

### Integración real contra PostgreSQL 17 en `*IT.java` con Testcontainers

Los tests que requieren motor real terminan en `*IT.java` y usan `@Testcontainers(disabledWithoutDocker = true)` con `new PostgreSQLContainer("postgres:17-alpine")`, validando roles, `EXPLAIN`, `SECURITY DEFINER` y `pageinspect`.

**Cómo se verifica:** `cd backend; .\mvnw.cmd -pl modules/query-analyzer -am verify -Pintegration`.

### Frontend Angular 21 Zoneless con Vitest (`async/await`) y `HttpTestingController`

Todo spec Angular usa `TestBed`, `async/await`, `await fixture.whenStable()`, `vi.fn()` y `vi.spyOn()` sobre señales y adaptadores.

**Cómo se verifica:** `cd frontend; npm.cmd test`.

## Qué evitar

- No usar `@MockBean` ni `@SpyBean` (inexistentes en Spring Boot 4) ni `fakeAsync`/`tick`/`jasmine.*` en Angular Zoneless.
- No nombrar tests pesados de Docker como `*Test.java`; reservarlos siempre a `*IT.java` bajo `-Pintegration`.
- No silenciar ni relajar aserciones cuando cambia una regla de negocio; actualizar o corregir el origen.
