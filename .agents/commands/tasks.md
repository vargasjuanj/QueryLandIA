# Comando SDD: `/tasks`

1. Leé `spec.md` y `design.md` aprobados dentro de `sdd/in-progress/<cambio>/`.
2. Creá `sdd/in-progress/<cambio>/tasks.md` y `progress.md` desde `sdd/templates/`.
3. Desglosá tareas atómicas (`T1..Tn`) ordenadas desde el dominio hacia la infraestructura y la UI, incluyendo tareas explícitas de tests `@DisplayName("E<n>: ...")` y verificación E2E.
4. ✋ **Checkpoint:** esperá aprobación del orden antes de ejecutar `/apply`.
