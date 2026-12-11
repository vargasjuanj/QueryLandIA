---
name: solid
description: "Usala cuando una tarea crea o hace crecer un caso de uso, agrega una regla diagnóstica, suma un puerto o adaptador (motor SQL, LLM o navegador) o refactoriza acoplamientos."
---

# Principios SOLID en Arquitectura Hexagonal

Explica cómo se aplican los principios SOLID en QueryLand.IA. Las reglas valen para cualquier proyecto y los ejemplos son de este; si una regla choca con `docs/constitution.md`, gana la constitución.

## Cuándo aplica

- Agregar una nueva regla diagnóstica de PostgreSQL (`PG-Rxx`) o estrategia en `PGlite`.
- Crear o modificar un caso de uso en `application/usecase`.
- Sumar o reemplazar un adaptador de motor SQL, LLM (`OllamaLocalAiAdapter`) o motor frontend (`QueryEnginePort`).

## Reglas

### Responsabilidad única: cada clase o caso de uso tiene un solo motivo para cambiar

Cada caso de uso coordina una sola operación (`AnalyzeQueryUseCase`, `InspectBTreeUseCase`, `AskAiCoachUseCase`, `ManageConnectionUseCase`) y cada regla en `domain/rule/` evalúa una sola categoría de cuello de botella usando únicamente datos del plan y del esquema activo.

**Cómo se verifica:** ninguna clase en `domain/rule/` ni `usecase` mezcla reglas de negocio genéricas con nombres fijos de tablas de ejemplo o retos.

### Abierto/cerrado: sumar una regla o proveedor sin editar las existentes

Una regla diagnóstica nueva implementa `DiagnosticRuleStrategy` y se registra en `DiagnosticRuleEngine.defaultEngine()`. Un proveedor de IA o motor SQL nuevo implementa su puerto (`LlmClientPort`, `DatabaseExplainPort`) sin tocar la lógica de dominio. Ver ejemplo completo en `.agents/skills/solid/examples/strategy.md`.

**Cómo se verifica:** `git diff` muestra la nueva estrategia/adaptador y `DiagnosticRuleEngineTest` pasa sin modificar reglas previas.

### Sustitución de Liskov: todos los adaptadores cumplen el mismo contrato sin sorpresas

Tanto `BackendHttpEngine` como `PGliteBrowserEngine` cumplen el contrato completo de `QueryEnginePort` sin romper tipos ni devolver estructuras incompatibles; si una capacidad no aplica (ej. IA local en WASM), se expresa explícitamente en el contrato de capacidades (`checkHealth` / `connectionStatus`).

**Cómo se verifica:** `npm.cmd test` valida `BackendHttpEngine` y `PGliteBrowserEngine` contra los mismos DTOs de `querylandia.models.ts`.

### Segregación de interfaces: puertos pequeños orientados al rol que los usa

Cada necesidad externa tiene su propio puerto en `application/port/out` (`DatabaseExplainPort`, `SandboxDdlPort`, `IndexMetadataPort`, `SchemaMetadataPort`, `ExternalConnectionPort`, `LlmClientPort`, `TuningKnowledgePort`) en lugar de una interfaz monolítica.

**Cómo se verifica:** ningún adaptador implementa métodos vacíos que no necesita su caso de uso.

### Inversión de dependencias: el núcleo depende solo de abstracciones

`..domain..` es Java 21 puro y `..application..` depende únicamente de puertos en `port/out`; los adaptadores en `..infrastructure..` implementan esos puertos e inyectan dependencias por constructor.

**Cómo se verifica:** `HexagonalArchitectureTest` (`archunit-junit6`) en `cd backend; .\mvnw.cmd test`.

## Qué evitar

- Escribir cadenas `if/else` dentro de una sola clase para agregar reglas `PG-Rxx` o detectar tablas específicas del sandbox (`orders`, `polizas`, `customers`).
- Importar `java.sql`, Spring, Jackson o clientes HTTP dentro de `..domain..` o `..application..`.
- Usar inyección por campo con `@Autowired` en código de producción.
