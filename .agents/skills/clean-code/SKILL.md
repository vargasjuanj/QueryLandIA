---
name: clean-code
description: "Usala cuando una tarea crea o modifica una clase Java, un método, un componente Angular o una regla de diagnóstico."
---

# Clean Code en QueryLand.IA

Reglas de legibilidad, funciones cortas y componentes Angular desacoplados para todo el repositorio; si una regla choca con `docs/constitution.md`, gana la constitución.

## Cuándo aplica

- Crear o refactorizar servicios/reglas Java, utilidades TypeScript o plantillas Angular.

## Reglas

### Nombres claros en inglés y textos de usuario en castellano sin abreviaturas crípticas

Clases, variables y métodos llevan nombres descriptivos del dominio en inglés; mensajes UI, diagnósticos y comentarios "por qué" van en castellano claro sin nombres de empresas ni jerga opaca.

**Cómo se verifica:** revisión de diff y búsqueda de términos prohibidos/jerga en `README.md` y componentes UI.

### Métodos cortos con guard clauses y máximo 3 niveles de anidamiento

Validar entradas nulas o casos de salida al principio del método (*early return*) y extraer helpers privados cohesivos cuando un cálculo crece.

**Cómo se verifica:** lectura directa y formateo automático con `cd backend; .\mvnw.cmd spotless:check`.

### Componentes Angular 21 separados en `.component.ts`, `.component.html` y `.component.scss`

Usar `ChangeDetectionStrategy.OnPush`, Signals puros (`signal`, `computed`) y lógica pura fuera de las plantillas (`core/engine/*`, `shared/pipes/*`).

**Cómo se verifica:** `cd frontend; npm.cmd test; npm.cmd run build`.

## Qué evitar

- No mezclar HTML o CSS inline dentro de archivos `.ts` de componentes Angular.
- No dejar código muerto, clases marcador vacías ni bloques comentados por las dudas.
- No duplicar helpers similares entre reglas backend o entre `BackendHttpEngine` y `PGliteBrowserEngine` sin justificación arquitectónica.
