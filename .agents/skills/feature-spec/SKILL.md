---
name: feature-spec
description: "Usala cuando el pedido agrega una funcionalidad nueva, cambia contratos o esquemas SDD/SQL, o sigue el ciclo spec, design, tasks, apply, verify y archive en sdd/."
---

# Flujo SDD y ODD Proporcional

Ordena cómo se planifica, construye, verifica y archiva cada cambio en QueryLand.IA. Desarrolla la sección El agente de `docs/constitution.md`.

## Cuándo aplica

- Corrección acotada de un bug o ajuste visual en un solo módulo (Nivel 1 ODD).
- Nueva funcionalidad, regla diagnóstica, puerto/adaptador, cambio de contrato en `shared-contracts` o migración SQL (Nivel 2 SDD).

## Reglas

### En cambios chicos (ODD), corregir y verificar directo

Si el cambio toca un solo concepto sin alterar contratos ni esquema SQL, leer los archivos afectados, aplicar la mejora, agregar/ajustar el test y validar con el gate unificado.

**Cómo se verifica:** salida en verde de `.\scripts\verify.ps1`.

### En features o cambios arquitectónicos (SDD), trabajar dentro de `sdd/in-progress/<cambio>/` antes de codificar

Crear la carpeta del cambio usando las plantillas de `sdd/templates/` (`spec.md`, `design.md`, `tasks.md`, `progress.md`, `verification.md`). Definir primero qué pasa visto desde afuera (`spec.md` con escenarios `E1`, `E2`...), luego cómo se implementa (`design.md`) y el orden de tareas (`tasks.md`).

**Cómo se verifica:** existencia de `spec.md`, `design.md` y `tasks.md` en `sdd/in-progress/<cambio>/` antes de los commits de implementación.

### Cada escenario de `spec.md` se comprueba con evidencia real y se registra en `verification.md`

Al terminar las tareas en `progress.md`, comprobar cada escenario `E1..En` con tests (`@DisplayName("E<n>: ...")`), comandos (`.\scripts\verify.ps1`, `-Pintegration`) o verificación en navegador, anotando la evidencia observada en `verification.md`.

**Cómo se verifica:** `verification.md` completo sin ítems pendientes y con resultados de la corrida posterior al último cambio.

### Al aprobarse el cambio, actualizar `docs/BACKLOG.md` y mover la carpeta a `sdd/archive/`

Una feature cerrada no queda en progreso: mover `sdd/in-progress/<cambio>/` a `sdd/archive/<cambio>/` y registrar el cierre en `docs/BACKLOG.md`, `CHANGELOG.md` y `docs/WORKFLOW_EVOLUTION.md`.

**Cómo se verifica:** `sdd/in-progress/` sin la carpeta cerrada, carpeta movida en `sdd/archive/` y `git status` limpio.

## Qué evitar

- Empezar a escribir clases, migraciones o pantallas de una feature nueva sin haber redactado su `spec.md` y `design.md`.
- Dejar documentación plana duplicada fuera de `sdd/in-progress/` o `sdd/archive/` con estado ambiguo.
- Marcar un criterio como cubierto en `verification.md` sin haber ejecutado el comando o test después de la última edición.
